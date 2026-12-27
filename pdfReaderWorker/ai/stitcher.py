import re
from difflib import SequenceMatcher
from typing import Any, Dict, List, Optional, Tuple

from .schemas import AIAnswerKeyExtraction, ExamBatchExtraction


def _normalize_question_id(raw_id: Optional[str]) -> str:
    if not raw_id:
        return ""
    s = str(raw_id).strip()
    m = re.search(r"(\d+)", s)
    if m and re.fullmatch(r"(?:quest[ãa]o|item)?\s*0*\d+\s*[\.\-\:]?", s, re.I):
        return str(int(m.group(1)))
    if s.isdigit():
        return str(int(s))
    return s


_BASE64_MD_IMG_RE = re.compile(r"!\[[^\]]*\]\(\s*data:image/[^)]+\)", re.I)
_BASE64_HTML_IMG_RE = re.compile(r"<img[^>]+src=['\"]?data:image/[^'\"\s>]+['\"]?[^>]*>", re.I)
_BASE64_RAW_DATA_URI_RE = re.compile(r"data:image/[a-zA-Z0-9.+-]+;base64,[A-Za-z0-9+/=\s]+", re.I)


def _strip_llm_base64_images(text: Optional[str]) -> str:
    """Defensive sanitizer: removes any base64 image data mistakenly emitted by an LLM."""
    if not text:
        return ""
    cleaned = _BASE64_MD_IMG_RE.sub("", text)
    cleaned = _BASE64_HTML_IMG_RE.sub("", cleaned)
    cleaned = _BASE64_RAW_DATA_URI_RE.sub("", cleaned)
    cleaned = re.sub(r"\n{3,}", "\n\n", cleaned)
    return cleaned.strip()


def _normalize_area_name(raw_area: Optional[str]) -> Optional[str]:
    if not raw_area:
        return None
    cleaned = re.sub(r"\s+", " ", str(raw_area)).strip().upper()
    if not cleaned:
        return None
    return cleaned[:100]


def _normalize_alt_id(raw_id: Optional[str]) -> str:
    if not raw_id:
        return ""
    s = re.sub(r"[^A-Za-z]", "", str(raw_id)).upper()
    return s[:1] if s else ""


def _normalize_match_text(text: str) -> str:
    s = (text or "").lower()
    s = re.sub(r"!\[[^\]]*\]\([^)]+\)", " ", s)
    s = re.sub(r"[^a-z0-9\s]", " ", s)
    return re.sub(r"\s+", " ", s).strip()


def _is_duplicate_artifact(q1: Dict[str, Any], q2: Dict[str, Any]) -> bool:
    if q1.get("identifier") != q2.get("identifier"):
        return False
    s1, s2 = q1.get("section"), q2.get("section")
    if s1 and s2 and s1.upper() != s2.upper():
        return False

    e1 = _normalize_match_text(q1.get("enunciado", ""))
    e2 = _normalize_match_text(q2.get("enunciado", ""))
    if e1 and e2:
        if e1 == e2:
            return True
        shorter, longer = (e1, e2) if len(e1) <= len(e2) else (e2, e1)
        if len(shorter) >= 20 and shorter in longer:
            return True
        if SequenceMatcher(None, e1, e2).ratio() >= 0.85:
            return True
    return False


def _merge_question_continuation(target: Dict[str, Any], cont: Dict[str, Any]) -> None:
    cont_enunc = (cont.get("enunciado") or "").strip()
    if cont_enunc:
        existing_enunc = (target.get("enunciado") or "").strip()
        if existing_enunc:
            target["enunciado"] = f"{existing_enunc}\n\n{cont_enunc}"
        else:
            target["enunciado"] = cont_enunc

    existing_alt_ids = {a["identifier"] for a in target.get("alternatives", [])}
    for alt in cont.get("alternatives", []):
        if alt["identifier"] and alt["identifier"] not in existing_alt_ids:
            target["alternatives"].append(alt)
            existing_alt_ids.add(alt["identifier"])

    if cont.get("_visual_regions"):
        target.setdefault("_visual_regions", []).extend(cont["_visual_regions"])

    if not target.get("section") and cont.get("section"):
        target["section"] = cont["section"]

    if not target.get("areaName") and cont.get("areaName"):
        target["areaName"] = cont["areaName"]


def stitch_exam_batches(batches: List[ExamBatchExtraction]) -> Dict[str, Any]:
    """
    Consolidates sequential page-batch extractions into the exact response shape
    expected by ParsedExamResponseDTO, keeping `_visual_regions` attached on each
    question for downstream high-resolution cropping.
    """
    detected_title: Optional[str] = None
    textual_references: List[Dict[str, Any]] = []
    ref_id_to_global_idx: Dict[Tuple[int, str], int] = {}
    global_ref_by_local_id: Dict[str, int] = {}
    stitched_questions: List[Dict[str, Any]] = []

    for batch_idx, batch in enumerate(batches):
        if not detected_title and batch.detected_title:
            detected_title = batch.detected_title.strip() or None

        # 1. Stitch textual references
        for ref in batch.textual_references:
            local_id = (ref.id or "").strip()
            if ref.continues_from_previous and textual_references:
                prev_ref = textual_references[-1]
                clean_ref_content = _strip_llm_base64_images(ref.content)
                if clean_ref_content:
                    prev_content = (prev_ref.get("content") or "").strip()
                    prev_ref["content"] = (
                        f"{prev_content}\n\n{clean_ref_content}"
                        if prev_content
                        else clean_ref_content
                    )
                for field in ("author", "source", "reference", "caption", "subtitle"):
                    val = getattr(ref, field, None)
                    if val and not prev_ref.get(field):
                        prev_ref[field] = val.strip()
                if ref.visual_regions:
                    prev_ref.setdefault("_visual_regions", []).extend(
                        [vr.model_dump() for vr in ref.visual_regions]
                    )
                global_idx = len(textual_references) - 1
            else:
                global_idx = len(textual_references)
                clean_ref_content = _strip_llm_base64_images(ref.content)
                clean_label = (
                    re.sub(r"\s+", " ", str(getattr(ref, "label", None) or "")).strip().upper()
                    or None
                )
                ref_q_ids = [
                    _normalize_question_id(qid)
                    for qid in (getattr(ref, "referenced_question_ids", None) or [])
                    if _normalize_question_id(qid)
                ]
                textual_references.append({
                    "id": f"ref_{global_idx + 1}",
                    "label": clean_label,
                    "title": ref.title.strip() if ref.title else None,
                    "subtitle": ref.subtitle.strip() if ref.subtitle else None,
                    "content": clean_ref_content or None,
                    "author": ref.author.strip() if ref.author else None,
                    "source": ref.source.strip() if ref.source else None,
                    "reference": ref.reference.strip() if ref.reference else None,
                    "caption": ref.caption.strip() if ref.caption else None,
                    "questionRangeStart": getattr(ref, "question_range_start", None),
                    "questionRangeEnd": getattr(ref, "question_range_end", None),
                    "referencedQuestionIds": ref_q_ids,
                    "continuesFromPrevious": bool(ref.continues_from_previous),
                    "mediaUrl": None,
                    "_page_number": getattr(ref, "page_number", None),
                    "_text_box_2d": getattr(ref, "text_box_2d", None),
                    "_visual_regions": [vr.model_dump() for vr in (ref.visual_regions or [])],
                })

            if local_id:
                ref_id_to_global_idx[(batch_idx, local_id)] = global_idx
                global_ref_by_local_id[local_id] = global_idx

        # 2. Stitch questions
        for q in batch.questions:
            qid = _normalize_question_id(q.identifier)
            section = q.section.strip().upper() if q.section and q.section.strip() else None
            area_name = _normalize_area_name(getattr(q, "area", None)) or _normalize_area_name(section)

            alternatives: List[Dict[str, Any]] = []
            seen_alts = set()
            for alt in q.alternatives:
                aid = _normalize_alt_id(alt.identifier)
                atext = _strip_llm_base64_images(alt.text)
                alt_vrs = [vr.model_dump() for vr in (getattr(alt, "visual_regions", None) or [])]
                if aid and aid not in seen_alts:
                    seen_alts.add(aid)
                    alt_dict: Dict[str, Any] = {"identifier": aid, "text": atext, "images": []}
                    if alt_vrs:
                        alt_dict["_visual_regions"] = alt_vrs
                    alternatives.append(alt_dict)

            raw_qtype = (q.question_type or "OBJECTIVE").strip().upper()
            qtype = "DISCURSIVE" if raw_qtype == "DISCURSIVE" else "OBJECTIVE"
            if qtype == "DISCURSIVE":
                alternatives = []

            visual_regions = [vr.model_dump() for vr in q.visual_regions]

            ref_indices: List[int] = []
            raw_ref_ids: List[str] = []
            if q.textual_reference_id and q.textual_reference_id.strip():
                raw_ref_ids.append(q.textual_reference_id.strip())
            for rid in (q.textual_reference_ids or []):
                if rid and rid.strip() and rid.strip() not in raw_ref_ids:
                    raw_ref_ids.append(rid.strip())

            for rid in raw_ref_ids:
                resolved = ref_id_to_global_idx.get((batch_idx, rid))
                if resolved is None:
                    resolved = global_ref_by_local_id.get(rid)
                if resolved is not None and resolved not in ref_indices:
                    ref_indices.append(resolved)

            ref_idx: Optional[int] = ref_indices[0] if ref_indices else None

            ref_labels = [
                re.sub(r"\s+", " ", str(lbl)).strip().upper()
                for lbl in (getattr(q, "textual_reference_labels", None) or [])
                if lbl and str(lbl).strip()
            ]
            ref_labels = list(dict.fromkeys(ref_labels))

            q_dict: Dict[str, Any] = {
                "identifier": qid,
                "questionType": qtype,
                "enunciado": _strip_llm_base64_images(q.enunciado),
                "section": section,
                "areaName": area_name,
                "textualReferenceIndex": ref_idx,
                "textualReferenceIndices": ref_indices,
                "textualReferenceLabels": ref_labels,
                "alternatives": alternatives,
                "images": [],
                "continuesFromPrevious": bool(q.continues_from_previous),
                "_visual_regions": visual_regions,
            }

            if q.continues_from_previous and stitched_questions:
                prev_q = stitched_questions[-1]
                if not qid or qid == prev_q["identifier"]:
                    _merge_question_continuation(prev_q, q_dict)
                    continue

            if not qid:
                continue

            # Deduplicate artifacts while preserving legitimately duplicated numbers in different sections
            merged_duplicate = False
            for idx, existing in enumerate(stitched_questions):
                if _is_duplicate_artifact(existing, q_dict):
                    if len(q_dict["alternatives"]) > len(existing["alternatives"]) or (
                        len(q_dict["alternatives"]) == len(existing["alternatives"])
                        and len(q_dict["enunciado"]) > len(existing["enunciado"])
                    ):
                        stitched_questions[idx] = q_dict
                    merged_duplicate = True
                    break

            if not merged_duplicate:
                stitched_questions.append(q_dict)

    # 3. Compute duplicateGroups and isDuplicate flags
    id_counts: Dict[str, int] = {}
    for q in stitched_questions:
        qid = q["identifier"]
        id_counts[qid] = id_counts.get(qid, 0) + 1

    for q in stitched_questions:
        q["isDuplicate"] = id_counts.get(q["identifier"], 0) > 1

    duplicate_groups: List[Dict[str, Any]] = []
    dup_ids = sorted(
        [qid for qid, cnt in id_counts.items() if cnt > 1],
        key=lambda x: int(x) if x.isdigit() else 999,
    )
    for qid in dup_ids:
        qs_for_id = [q for q in stitched_questions if q["identifier"] == qid]
        sections = [q["section"] for q in qs_for_id if q.get("section")]
        duplicate_groups.append({
            "identifier": qid,
            "count": len(qs_for_id),
            "sections": sections,
        })

    return {
        "questions": stitched_questions,
        "textualReferences": textual_references,
        "detectedTitle": detected_title,
        "duplicateGroups": duplicate_groups,
    }


def _normalize_correct_alternative(raw_alt: Optional[str]) -> str:
    if not raw_alt:
        return ""
    s = str(raw_alt).strip().upper()
    if s in ("A", "B", "C", "D", "E"):
        return s
    if s in ("X", "*", "-", "NULA", "ANULADA", "ANULADO", "CANCELADA"):
        return "X"
    m = re.match(r"^([A-E])\b", s)
    if m:
        return m.group(1)
    if "ANUL" in s:
        return "X"
    return s[:1] if s else ""


def format_answer_key_extraction(extraction: AIAnswerKeyExtraction) -> Dict[str, Any]:
    """
    Converts AIAnswerKeyExtraction into the exact JSON shape expected by
    ParsedAnswerKeyResponseDTO, including allProvasAnswers for instant cargo switching.
    """
    def _sort_answer_items(items: List[Any]) -> List[Dict[str, str]]:
        amap: Dict[str, str] = {}
        for item in items or []:
            qid = _normalize_question_id(item.identifier)
            alt = _normalize_correct_alternative(item.correct_alternative)
            if qid and alt:
                amap[qid] = alt
        return [
            {"identifier": qid, "correctAlternative": alt}
            for qid, alt in sorted(
                amap.items(),
                key=lambda kv: int(kv[0]) if kv[0].isdigit() else 9999,
            )
        ]

    def _format_sections(sec_items: List[Any]) -> Dict[str, List[Dict[str, str]]]:
        out: Dict[str, List[Dict[str, str]]] = {}
        for sec in sec_items or []:
            sec_name = (sec.section or "").strip().upper()
            if not sec_name:
                continue
            formatted_list = _sort_answer_items(sec.answers)
            if formatted_list:
                out[sec_name] = formatted_list
        return out

    sorted_answers = _sort_answer_items(extraction.answers)
    section_answers = _format_sections(extraction.section_answers)

    available_provas: List[Dict[str, str]] = []
    seen_ids = set()
    for p in extraction.available_provas:
        pid = (p.id or "").strip()
        pname = (p.name or pid).strip()
        if pid and pid not in seen_ids:
            seen_ids.add(pid)
            available_provas.append({"id": pid, "name": pname})

    all_provas_answers: Dict[str, List[Dict[str, str]]] = {}
    all_provas_section_answers: Dict[str, Dict[str, List[Dict[str, str]]]] = {}

    for pf in extraction.all_provas_answers or []:
        pid = (pf.prova_id or "").strip()
        pname = (pf.prova_name or pid).strip()
        if not pid:
            continue
        if pid not in seen_ids:
            seen_ids.add(pid)
            available_provas.append({"id": pid, "name": pname})
        pf_answers = _sort_answer_items(pf.answers)
        if pf_answers:
            all_provas_answers[pid] = pf_answers
        pf_sections = _format_sections(pf.section_answers)
        if pf_sections:
            all_provas_section_answers[pid] = pf_sections

    selected_prova = extraction.selected_prova.strip() if extraction.selected_prova else None
    if not selected_prova and available_provas:
        selected_prova = available_provas[0]["id"]

    # Ensure selected_prova is also cached in all_provas_answers
    if selected_prova:
        if sorted_answers and selected_prova not in all_provas_answers:
            all_provas_answers[selected_prova] = sorted_answers
        elif not sorted_answers and selected_prova in all_provas_answers:
            sorted_answers = all_provas_answers[selected_prova]

        if section_answers and selected_prova not in all_provas_section_answers:
            all_provas_section_answers[selected_prova] = section_answers
        elif not section_answers and selected_prova in all_provas_section_answers:
            section_answers = all_provas_section_answers[selected_prova]

    return {
        "answers": sorted_answers,
        "sectionAnswers": section_answers,
        "availableProvas": available_provas,
        "selectedProva": selected_prova,
        "allProvasAnswers": all_provas_answers,
        "allProvasSectionAnswers": all_provas_section_answers,
    }
