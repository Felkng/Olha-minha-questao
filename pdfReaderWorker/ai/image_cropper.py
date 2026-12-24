import base64
import io
import logging
import re
import threading
from typing import Any, Dict, List, Optional, Tuple

import pypdfium2 as pdfium
from PIL import Image, ImageOps

logger = logging.getLogger("pdf-worker.ai.cropper")

# libpdfium is not thread-safe; serialize all pdfium document/render calls
_pdfium_lock = threading.Lock()


def get_pdf_page_count(pdf_bytes: bytes) -> int:
    with _pdfium_lock:
        pdf = pdfium.PdfDocument(pdf_bytes)
        try:
            return len(pdf)
        finally:
            pdf.close()


def render_pdf_pages_for_ai(
    pdf_bytes: bytes,
    scale: float = 2.0,
    start_page: int = 1,
    end_page: Optional[int] = None,
) -> List[Tuple[int, bytes]]:
    """
    Renders pages in [start_page, end_page] (1-indexed inclusive) of a PDF to compact
    JPEG bytes suitable for multimodal VLM input.
    """
    pil_pages: List[Tuple[int, Image.Image]] = []
    with _pdfium_lock:
        pdf = pdfium.PdfDocument(pdf_bytes)
        try:
            total = len(pdf)
            if total == 0:
                return []
            s_idx = max(0, start_page - 1)
            e_idx = min(total, end_page) if end_page is not None else total
            for idx in range(s_idx, e_idx):
                page = pdf[idx]
                pil_img = page.render(scale=scale).to_pil()
                pil_pages.append((idx + 1, pil_img))
        finally:
            pdf.close()

    rendered: List[Tuple[int, bytes]] = []
    for page_num, pil_img in pil_pages:
        if pil_img.mode != "RGB":
            pil_img = pil_img.convert("RGB")
        buf = io.BytesIO()
        pil_img.save(buf, format="JPEG", quality=90, optimize=True)
        rendered.append((page_num, buf.getvalue()))
    return rendered


def crop_visual_region_from_image(
    page_img: Image.Image,
    box_2d: List[int],
    pad_ratio: float = 0.01,
    min_size_px: int = 30,
) -> Optional[str]:
    """
    Crops a normalized [ymin, xmin, ymax, xmax] (0..1000) bounding box from a rendered
    page image, trims excess white margins, and returns a PNG base64 data URL.
    """
    if not box_2d or len(box_2d) != 4:
        return None

    try:
        ymin, xmin, ymax, xmax = [int(v) for v in box_2d]
    except (TypeError, ValueError):
        return None

    ymin = max(0, min(1000, ymin))
    xmin = max(0, min(1000, xmin))
    ymax = max(0, min(1000, ymax))
    xmax = max(0, min(1000, xmax))

    if ymax <= ymin or xmax <= xmin:
        return None

    width, height = page_img.size
    pad_x = int(width * pad_ratio)
    pad_y = int(height * pad_ratio)

    x0 = max(0, int((xmin / 1000.0) * width) - pad_x)
    y0 = max(0, int((ymin / 1000.0) * height) - pad_y)
    x1 = min(width, int((xmax / 1000.0) * width) + pad_x)
    y1 = min(height, int((ymax / 1000.0) * height) + pad_y)

    if (x1 - x0) < min_size_px or (y1 - y0) < min_size_px:
        return None

    region = page_img.crop((x0, y0, x1, y1))

    # Auto-trim excess white borders while preserving a comfortable margin
    gray = region.convert("L")
    inv = ImageOps.invert(gray)
    thresh = inv.point(lambda p: 255 if p > 25 else 0)
    content_bbox = thresh.getbbox()
    if content_bbox:
        trim_pad = 10
        tx0 = max(0, content_bbox[0] - trim_pad)
        ty0 = max(0, content_bbox[1] - trim_pad)
        tx1 = min(region.width, content_bbox[2] + trim_pad)
        ty1 = min(region.height, content_bbox[3] + trim_pad)
        if (tx1 - tx0) >= min_size_px and (ty1 - ty0) >= min_size_px:
            region = region.crop((tx0, ty0, tx1, ty1))

    if region.width < min_size_px or region.height < min_size_px:
        return None

    buf = io.BytesIO()
    region.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    return f"data:image/png;base64,{b64}"


def materialize_question_images(
    questions: List[Dict[str, Any]],
    pdf_bytes: bytes,
    crop_scale: float = 3.5,
) -> None:
    """
    Renders only the pages needed for visual regions at high resolution, crops each
    bounding box into a base64 PNG data URL, populates question['images'], and replaces
    any [[IMG_N]] placeholder in question['enunciado'] with inline Markdown images.
    """
    needed_pages = set()
    for q in questions:
        for vr in q.get("_visual_regions", []):
            p_num = vr.get("page_number")
            if isinstance(p_num, int) and p_num >= 1:
                needed_pages.add(p_num)

    page_cache: Dict[int, Image.Image] = {}
    if needed_pages:
        with _pdfium_lock:
            pdf = pdfium.PdfDocument(pdf_bytes)
            try:
                total_pages = len(pdf)
                for p_num in sorted(needed_pages):
                    if 1 <= p_num <= total_pages:
                        img = pdf[p_num - 1].render(scale=crop_scale).to_pil()
                        if img.mode != "RGB":
                            img = img.convert("RGB")
                        page_cache[p_num] = img
            finally:
                pdf.close()

    for q in questions:
        visual_regions = q.pop("_visual_regions", [])
        images = q.setdefault("images", [])
        enunciado = q.get("enunciado") or ""

        for vr in visual_regions:
            p_num = vr.get("page_number")
            box_2d = vr.get("box_2d")
            placeholder_id = (vr.get("placeholder_id") or "").strip()
            caption = (vr.get("caption") or "").strip() or "Figura"

            page_img = page_cache.get(p_num)
            if page_img is None:
                logger.warning("Visual region references out-of-range page %s", p_num)
                continue

            data_url = crop_visual_region_from_image(page_img, box_2d)
            if not data_url:
                continue

            if data_url not in images:
                images.append(data_url)

            if placeholder_id:
                token = f"[[{placeholder_id}]]"
                if token in enunciado:
                    enunciado = enunciado.replace(token, f"\n\n![{caption}]({data_url})\n\n", 1)

        # Clean up any leftover unreplaced placeholders
        enunciado = re.sub(r"\[\[IMG_\d+\]\]", "", enunciado)
        enunciado = re.sub(r"\n{3,}", "\n\n", enunciado).strip()
        q["enunciado"] = enunciado


def materialize_reference_images(
    textual_references: List[Dict[str, Any]],
    pdf_bytes: bytes,
    crop_scale: float = 3.5,
) -> None:
    """
    Crops visual_regions attached to textual references (e.g. cartoons, photos, charts
    used as supporting texts), replaces [[IMG_N]] placeholders inside ref['content'],
    and sets ref['mediaUrl'] if not already set.
    """
    needed_pages = set()
    for ref in textual_references:
        for vr in ref.get("_visual_regions", []):
            p_num = vr.get("page_number")
            if isinstance(p_num, int) and p_num >= 1:
                needed_pages.add(p_num)

    page_cache: Dict[int, Image.Image] = {}
    if needed_pages:
        with _pdfium_lock:
            pdf = pdfium.PdfDocument(pdf_bytes)
            try:
                total_pages = len(pdf)
                for p_num in sorted(needed_pages):
                    if 1 <= p_num <= total_pages:
                        img = pdf[p_num - 1].render(scale=crop_scale).to_pil()
                        if img.mode != "RGB":
                            img = img.convert("RGB")
                        page_cache[p_num] = img
            finally:
                pdf.close()

    for ref in textual_references:
        visual_regions = ref.pop("_visual_regions", [])
        content = ref.get("content") or ""
        first_url: Optional[str] = None

        for vr in visual_regions:
            p_num = vr.get("page_number")
            box_2d = vr.get("box_2d")
            placeholder_id = (vr.get("placeholder_id") or "").strip()
            caption = (vr.get("caption") or "").strip() or (ref.get("title") or "Imagem")

            page_img = page_cache.get(p_num)
            if page_img is None:
                logger.warning("Reference visual region references out-of-range page %s", p_num)
                continue

            data_url = crop_visual_region_from_image(page_img, box_2d)
            if not data_url:
                continue

            if first_url is None:
                first_url = data_url

            md_img = f"![{caption}]({data_url})"
            if placeholder_id and f"[[{placeholder_id}]]" in content:
                content = content.replace(f"[[{placeholder_id}]]", f"\n\n{md_img}\n\n", 1)
            elif "[[IMG_" in content:
                content = re.sub(r"\[\[IMG_\d+\]\]", f"\n\n{md_img}\n\n", content, count=1)
            else:
                content = f"{content}\n\n{md_img}".strip() if content else md_img

        content = re.sub(r"\[\[IMG_\d+\]\]", "", content)
        content = re.sub(r"\n{3,}", "\n\n", content).strip()
        ref["content"] = content or None
        if first_url and not ref.get("mediaUrl"):
            ref["mediaUrl"] = first_url
