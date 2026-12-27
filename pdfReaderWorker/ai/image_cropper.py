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
    bounding box into a base64 PNG data URL, populates question['images'] (and
    alternative['images'] when present), and cleans up any [[IMG_N]] placeholder
    without injecting base64 strings into question['enunciado'] or alternative['text'].
    """
    needed_pages = set()
    for q in questions:
        for vr in q.get("_visual_regions", []):
            p_num = vr.get("page_number")
            if isinstance(p_num, int) and p_num >= 1:
                needed_pages.add(p_num)
        for alt in q.get("alternatives", []):
            for vr in alt.get("_visual_regions", []):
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

            page_img = page_cache.get(p_num)
            if page_img is None:
                logger.warning("Visual region references out-of-range page %s", p_num)
                continue

            data_url = crop_visual_region_from_image(page_img, box_2d)
            if not data_url:
                continue

            if data_url not in images:
                images.append(data_url)

        # Clean up any leftover placeholders without injecting base64 into enunciado
        enunciado = re.sub(r"\[\[IMG_\d+\]\]", "", enunciado)
        enunciado = re.sub(r"\n{3,}", "\n\n", enunciado).strip()
        q["enunciado"] = enunciado

        for alt in q.get("alternatives", []):
            alt_vrs = alt.pop("_visual_regions", [])
            alt_images = alt.setdefault("images", [])
            alt_text = alt.get("text") or ""

            for vr in alt_vrs:
                p_num = vr.get("page_number")
                box_2d = vr.get("box_2d")
                page_img = page_cache.get(p_num)
                if page_img is None:
                    logger.warning("Alternative visual region references out-of-range page %s", p_num)
                    continue
                data_url = crop_visual_region_from_image(page_img, box_2d)
                if data_url and data_url not in alt_images:
                    alt_images.append(data_url)

            alt_text = re.sub(r"\[\[IMG_\d+\]\]", "", alt_text)
            alt_text = re.sub(r"\n{3,}", "\n\n", alt_text).strip()
            alt["text"] = alt_text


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


def _clean_extracted_pdf_text(raw_text: str) -> str:
    if not raw_text:
        return ""
    # Join hyphenated line breaks typical of Portuguese exam columns
    text = re.sub(r"([a-zA-ZÀ-ÿ])-\n([a-zA-ZÀ-ÿ])", r"\1\2", raw_text)
    lines = [line.rstrip() for line in text.splitlines()]
    paragraphs: List[str] = []
    buf: List[str] = []
    for line in lines:
        stripped = line.strip()
        if not stripped:
            if buf:
                paragraphs.append(" ".join(buf))
                buf = []
        else:
            buf.append(stripped)
    if buf:
        paragraphs.append(" ".join(buf))
    return "\n\n".join(paragraphs).strip()


def hydrate_reference_text_from_pdf(
    textual_references: List[Dict[str, Any]],
    pdf_bytes: bytes,
) -> None:
    """
    Hydrates textual references whose content was intentionally omitted during
    anti-recitation recovery by extracting the exact text locally from the PDF
    using pdfplumber on the normalized [ymin, xmin, ymax, xmax] text_box_2d region.
    Falls back to queueing a visual_region crop if the PDF page is scanned (no text layer).
    """
    candidates = [
        ref for ref in textual_references
        if not (ref.get("content") or "").strip()
        and isinstance(ref.get("_page_number"), int)
        and ref.get("_page_number", 0) >= 1
    ]
    if not candidates:
        for ref in textual_references:
            ref.pop("_text_box_2d", None)
            ref.pop("_page_number", None)
        return

    try:
        import pdfplumber
    except ImportError:
        logger.warning("pdfplumber nao disponivel para hidratacao local de texto de apoio.")
        for ref in textual_references:
            ref.pop("_text_box_2d", None)
            ref.pop("_page_number", None)
        return

    try:
        with pdfplumber.open(io.BytesIO(pdf_bytes)) as pdf:
            total_pages = len(pdf.pages)
            for ref in textual_references:
                p_num = ref.pop("_page_number", None)
                box_2d = ref.pop("_text_box_2d", None)
                if (ref.get("content") or "").strip():
                    continue
                if not isinstance(p_num, int) or not (1 <= p_num <= total_pages):
                    continue

                page = pdf.pages[p_num - 1]
                extracted = ""
                valid_box = isinstance(box_2d, list) and len(box_2d) == 4
                if valid_box:
                    try:
                        ymin, xmin, ymax, xmax = [max(0, min(1000, int(v))) for v in box_2d]
                        if ymax > ymin and xmax > xmin:
                            pad = 4.0
                            x0 = max(0.0, (xmin / 1000.0) * page.width - pad)
                            top = max(0.0, (ymin / 1000.0) * page.height - pad)
                            x1 = min(page.width, (xmax / 1000.0) * page.width + pad)
                            bottom = min(page.height, (ymax / 1000.0) * page.height + pad)
                            cropped_page = page.crop((x0, top, x1, bottom))
                            extracted = _clean_extracted_pdf_text(cropped_page.extract_text() or "")
                    except Exception as crop_err:
                        logger.warning("Erro ao extrair texto local por box_2d na pagina %d: %s", p_num, crop_err)

                if not extracted:
                    # Fallback: extract page text before the first question marker
                    full_page_text = page.extract_text() or ""
                    q_split = re.split(r"(?im)^\s*(?:quest[ãa]o\s+0*1\b|0*1\s*[\.\)\-])", full_page_text, maxsplit=1)
                    extracted = _clean_extracted_pdf_text(q_split[0] if q_split else full_page_text)

                if extracted:
                    ref["content"] = extracted
                    logger.info(
                        "Texto de apoio '%s' hidratado localmente do PDF (pagina %d, %d chars).",
                        ref.get("label") or ref.get("title") or ref.get("id"),
                        p_num,
                        len(extracted),
                    )
                elif valid_box:
                    # Scanned PDF without selectable text: attach visual region for high-res crop
                    ref.setdefault("_visual_regions", []).append({
                        "page_number": p_num,
                        "box_2d": box_2d,
                        "kind": "figure",
                        "placeholder_id": "IMG_1",
                        "caption": ref.get("title") or ref.get("label") or "Texto de apoio",
                    })
                    ref["content"] = "[[IMG_1]]"
    except Exception as exc:
        logger.warning("Falha ao hidratar textos de apoio localmente do PDF: %s", exc)
        for ref in textual_references:
            ref.pop("_text_box_2d", None)
            ref.pop("_page_number", None)
