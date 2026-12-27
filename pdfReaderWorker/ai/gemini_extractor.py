import logging
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from typing import Any, Dict, List, Optional, Tuple, Type, TypeVar

from pydantic import BaseModel

from .config import AIConfig, get_ai_config
from .image_cropper import (
    get_pdf_page_count,
    hydrate_reference_text_from_pdf,
    materialize_question_images,
    materialize_reference_images,
    render_pdf_pages_for_ai,
)
from .prompts import (
    ANSWER_KEY_EXTRACTION_SYSTEM_PROMPT,
    EXAM_EXTRACTION_SYSTEM_PROMPT,
    build_answer_key_user_prompt,
    build_exam_batch_user_prompt,
    build_recitation_recovery_suffix,
)
from .schemas import AIAnswerKeyExtraction, ExamBatchExtraction
from .stitcher import format_answer_key_extraction, stitch_exam_batches

logger = logging.getLogger("pdf-worker.ai.gemini")

T = TypeVar("T", bound=BaseModel)

_rate_limit_lock = threading.Lock()
_last_request_monotonic: float = 0.0
_cooldown_lock = threading.Lock()
_model_cooldown_until: Dict[str, float] = {}

DAILY_QUOTA_COOLDOWN_SECONDS = 1800.0  # 30 min cooldown when PerDay quota is exhausted


def _is_model_in_cooldown(model_name: str) -> bool:
    with _cooldown_lock:
        until = _model_cooldown_until.get(model_name, 0.0)
        if until <= 0.0:
            return False
        if time.monotonic() < until:
            return True
        _model_cooldown_until.pop(model_name, None)
        return False


def _mark_model_cooldown(model_name: str, seconds: float = DAILY_QUOTA_COOLDOWN_SECONDS) -> None:
    with _cooldown_lock:
        _model_cooldown_until[model_name] = time.monotonic() + seconds


def _wait_for_rate_limit(min_interval: float) -> None:
    """Enforces a minimum interval between Gemini API calls to stay within Free Tier RPM."""
    global _last_request_monotonic
    if min_interval <= 0:
        return
    with _rate_limit_lock:
        now = time.monotonic()
        elapsed = now - _last_request_monotonic
        if _last_request_monotonic > 0 and elapsed < min_interval:
            sleep_for = min_interval - elapsed
            logger.debug("Rate limiter sleeping %.2fs before next Gemini call", sleep_for)
            time.sleep(sleep_for)
        _last_request_monotonic = time.monotonic()


def _is_daily_quota_error(exc: Exception) -> bool:
    msg = str(exc).lower()
    return ("perday" in msg or "per day" in msg) and ("429" in msg or "resource_exhausted" in msg or "quota" in msg)


def _is_retryable_error(exc: Exception) -> bool:
    if _is_daily_quota_error(exc):
        return False
    msg = str(exc).lower()
    retry_signals = (
        "429",
        "resource_exhausted",
        "rate limit",
        "quota",
        "500",
        "502",
        "503",
        "504",
        "unavailable",
        "deadline exceeded",
        "timeout",
        "timed out",
        "connection reset",
        "resposta vazia",
    )
    return any(sig in msg for sig in retry_signals)


def _create_genai_client(config: AIConfig) -> Any:
    if not config.api_key:
        raise RuntimeError("GEMINI_API_KEY nao configurada.")
    try:
        from google import genai
        from google.genai import types
    except ImportError as exc:
        raise RuntimeError(
            "Pacote 'google-genai' nao instalado. Execute 'pip install google-genai'."
        ) from exc
    timeout_ms = max(10_000, int(config.request_timeout_seconds * 1000))
    return genai.Client(
        api_key=config.api_key,
        http_options=types.HttpOptions(timeout=timeout_ms),
    )


def _is_truncated_response(response: Any) -> bool:
    candidates = getattr(response, "candidates", None) or []
    for cand in candidates:
        reason = getattr(cand, "finish_reason", None)
        if reason is not None and "MAX_TOKENS" in str(reason).upper():
            return True
    return False


def _get_finish_reasons(response: Any) -> str:
    candidates = getattr(response, "candidates", None) or []
    reasons = [str(getattr(c, "finish_reason", "UNKNOWN")) for c in candidates]
    return ", ".join(reasons) if reasons else "NO_CANDIDATES"


class _MaxTokensTruncatedError(RuntimeError):
    """Raised when the model response was truncated due to max_output_tokens."""


class _EmptyResponseError(RuntimeError):
    """Raised when the model returned an empty response with no structured output."""


class _RecitationBlockedError(RuntimeError):
    """Raised when the model response was blocked with FinishReason.RECITATION."""


BATCH_CALL_DEADLINE_SECONDS = 210.0


def _call_gemini_structured(
    client: Any,
    config: AIConfig,
    system_prompt: str,
    user_prompt: str,
    page_images: List[Tuple[int, bytes]],
    schema_cls: Type[T],
    model_override: Optional[str] = None,
    temperature: float = 0.0,
) -> Tuple[T, str]:
    from google.genai import types

    target_model = model_override or config.model

    contents: List[Any] = [user_prompt]
    for _page_num, img_bytes in page_images:
        contents.append(types.Part.from_bytes(data=img_bytes, mime_type="image/jpeg"))

    gen_config = types.GenerateContentConfig(
        system_instruction=system_prompt,
        response_mime_type="application/json",
        response_schema=schema_cls,
        temperature=temperature,
        max_output_tokens=config.max_output_tokens,
    )

    candidate_models = [target_model]
    if not model_override:
        for extra in (config.fallback_model, "gemini-3.1-flash-lite", "gemini-flash-lite-latest"):
            if extra and extra not in candidate_models:
                candidate_models.append(extra)

    active_candidates = [m for m in candidate_models if not _is_model_in_cooldown(m)]
    if not active_candidates:
        active_candidates = candidate_models

    last_exc: Optional[Exception] = None
    attempts = config.max_retries + 1
    deadline = time.monotonic() + BATCH_CALL_DEADLINE_SECONDS

    for model_name in active_candidates:
        for attempt in range(1, attempts + 1):
            if time.monotonic() >= deadline:
                raise TimeoutError(
                    f"Tempo limite de processamento do bloco excedido ({BATCH_CALL_DEADLINE_SECONDS:.0f}s)."
                ) from last_exc
            _wait_for_rate_limit(config.min_request_interval_seconds)
            try:
                response = client.models.generate_content(
                    model=model_name,
                    contents=contents,
                    config=gen_config,
                )
                if _is_truncated_response(response):
                    raise _MaxTokensTruncatedError(
                        f"Resposta truncada por limite de tokens (MAX_TOKENS) no modelo {model_name}."
                    )
                parsed = getattr(response, "parsed", None)
                if isinstance(parsed, schema_cls):
                    return parsed, model_name
                raw_text = getattr(response, "text", None)
                if raw_text:
                    return schema_cls.model_validate_json(raw_text), model_name
                reasons = _get_finish_reasons(response)
                logger.warning(
                    "Resposta vazia recebida da API Gemini (modelo=%s, finish_reason=%s).",
                    model_name,
                    reasons,
                )
                if "RECITATION" in reasons.upper():
                    raise _RecitationBlockedError(
                        f"Resposta bloqueada por RECITATION no modelo {model_name} (finish_reason={reasons})."
                    )
                raise _EmptyResponseError(
                    f"Resposta vazia recebida da API Gemini (finish_reason={reasons})."
                )
            except (_MaxTokensTruncatedError, _RecitationBlockedError):
                raise
            except Exception as exc:
                last_exc = exc
                if _is_daily_quota_error(exc):
                    _mark_model_cooldown(model_name)
                    logger.warning(
                        "Modelo %s atingiu limite diario (PerDay); colocado em cooldown de %.0fs.",
                        model_name,
                        DAILY_QUOTA_COOLDOWN_SECONDS,
                    )
                if attempt < attempts and _is_retryable_error(exc):
                    max_empty_retries = 2 if isinstance(exc, _EmptyResponseError) or "resposta vazia" in str(exc).lower() else attempts
                    if attempt <= max_empty_retries:
                        backoff = min(12.0, (2 ** attempt) * 1.2)
                        if time.monotonic() + backoff >= deadline:
                            break
                        logger.warning(
                            "Erro transitorio na API Gemini (%s, tentativa %d/%d): %s. Aguardando %.1fs...",
                            model_name,
                            attempt,
                            attempts,
                            exc,
                            backoff,
                        )
                        time.sleep(backoff)
                        continue
                if model_name != active_candidates[-1] and time.monotonic() < deadline:
                    logger.warning(
                        "Modelo %s falhou (%s). Tentando modelo alternativo...",
                        model_name,
                        exc,
                    )
                    break
                raise

    assert last_exc is not None
    raise last_exc


def _extract_batch_with_split(
    client: Any,
    config: AIConfig,
    batch_pages: List[Tuple[int, bytes]],
    total_pages: int,
    available_areas: Optional[List[str]] = None,
) -> Tuple[List[ExamBatchExtraction], str]:
    page_nums = [p_num for p_num, _ in batch_pages]
    user_prompt = build_exam_batch_user_prompt(
        page_nums, total_pages, available_areas=available_areas
    )
    try:
        extraction, used_model = _call_gemini_structured(
            client=client,
            config=config,
            system_prompt=EXAM_EXTRACTION_SYSTEM_PROMPT,
            user_prompt=user_prompt,
            page_images=batch_pages,
            schema_cls=ExamBatchExtraction,
        )
        return [extraction], used_model
    except _RecitationBlockedError as rec_exc:
        if len(batch_pages) > 1:
            mid = len(batch_pages) // 2
            logger.warning(
                "Lote paginas %s bloqueado por RECITATION (%s); dividindo em sublotes (%s e %s).",
                page_nums,
                rec_exc,
                page_nums[:mid],
                page_nums[mid:],
            )
            left_ext, left_model = _extract_batch_with_split(
                client, config, batch_pages[:mid], total_pages, available_areas=available_areas
            )
            right_ext, right_model = _extract_batch_with_split(
                client, config, batch_pages[mid:], total_pages, available_areas=available_areas
            )
            return left_ext + right_ext, left_model or right_model

        logger.warning(
            "Pagina %s bloqueada por RECITATION; tentando recuperacao hibrida anti-recitacao (temperature=0.2).",
            page_nums,
        )
        recovery_prompt = user_prompt + build_recitation_recovery_suffix()
        try:
            extraction, used_model = _call_gemini_structured(
                client=client,
                config=config,
                system_prompt=EXAM_EXTRACTION_SYSTEM_PROMPT,
                user_prompt=recovery_prompt,
                page_images=batch_pages,
                schema_cls=ExamBatchExtraction,
                temperature=0.2,
            )
            return [extraction], used_model
        except _RecitationBlockedError:
            alt_models = [
                m for m in (config.fallback_model, "gemini-3.1-flash-lite", "gemini-flash-lite-latest")
                if m and m != config.model
            ]
            last_rec_err: Optional[Exception] = rec_exc
            for alt_model in dict.fromkeys(alt_models):
                try:
                    logger.warning(
                        "Pagina %s ainda bloqueada por RECITATION; tentando modelo alternativo %s.",
                        page_nums,
                        alt_model,
                    )
                    extraction, used_model = _call_gemini_structured(
                        client=client,
                        config=config,
                        system_prompt=EXAM_EXTRACTION_SYSTEM_PROMPT,
                        user_prompt=recovery_prompt,
                        page_images=batch_pages,
                        schema_cls=ExamBatchExtraction,
                        model_override=alt_model,
                        temperature=0.3,
                    )
                    return [extraction], used_model
                except Exception as alt_exc:
                    last_rec_err = alt_exc
            assert last_rec_err is not None
            raise last_rec_err
    except (_MaxTokensTruncatedError, _EmptyResponseError) as split_exc:
        if len(batch_pages) <= 1:
            raise
        mid = len(batch_pages) // 2
        logger.warning(
            "Lote paginas %s falhou (%s); dividindo automaticamente em dois sublotes (%s e %s).",
            page_nums,
            split_exc,
            page_nums[:mid],
            page_nums[mid:],
        )
        left_ext, left_model = _extract_batch_with_split(
            client, config, batch_pages[:mid], total_pages, available_areas=available_areas
        )
        right_ext, right_model = _extract_batch_with_split(
            client, config, batch_pages[mid:], total_pages, available_areas=available_areas
        )
        return left_ext + right_ext, left_model or right_model


def parse_exam_pdf_ai(
    pdf_bytes: bytes,
    config: Optional[AIConfig] = None,
    available_areas: Optional[List[str]] = None,
) -> Dict[str, Any]:
    """
    Extracts exam questions, textual references, and cropped visual figures from a PDF
    using Gemini multimodal structured outputs.
    """
    cfg = config or get_ai_config()
    client = _create_genai_client(cfg)

    rendered_pages = render_pdf_pages_for_ai(pdf_bytes, scale=cfg.render_scale_for_ai)
    total_pages = len(rendered_pages)
    if total_pages == 0:
        return {
            "questions": [],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
            "extractionEngine": "ai",
            "extractionModel": cfg.model,
            "fallbackReason": None,
        }

    batch_size = cfg.pages_per_batch
    page_batches = [
        rendered_pages[i : i + batch_size]
        for i in range(0, total_pages, batch_size)
    ]

    logger.info(
        "Iniciando extracao multimodal da prova: %d paginas em %d lote(s) (modelo=%s, max_workers=%d)",
        total_pages,
        len(page_batches),
        cfg.model,
        cfg.max_workers,
    )

    def _process_batch(indexed_batch: Tuple[int, List[Tuple[int, bytes]]]) -> Tuple[int, List[ExamBatchExtraction], str]:
        b_idx, batch_pages = indexed_batch
        page_nums = [p_num for p_num, _ in batch_pages]
        extractions, used_model = _extract_batch_with_split(
            client=client,
            config=cfg,
            batch_pages=batch_pages,
            total_pages=total_pages,
            available_areas=available_areas,
        )
        total_q = sum(len(ext.questions) for ext in extractions)
        total_ref = sum(len(ext.textual_references) for ext in extractions)
        logger.info(
            "Lote %d/%d (paginas %s, modelo=%s) concluido: %d questoes, %d textos",
            b_idx + 1,
            len(page_batches),
            page_nums,
            used_model,
            total_q,
            total_ref,
        )
        return b_idx, extractions, used_model

    if cfg.max_workers <= 1 or len(page_batches) == 1:
        ordered_results = [_process_batch((i, b)) for i, b in enumerate(page_batches)]
    else:
        with ThreadPoolExecutor(max_workers=min(cfg.max_workers, len(page_batches))) as executor:
            ordered_results = list(executor.map(_process_batch, enumerate(page_batches)))
        ordered_results.sort(key=lambda item: item[0])

    batch_extractions: List[ExamBatchExtraction] = []
    for _, exts, _ in ordered_results:
        batch_extractions.extend(exts)
    used_models = [m for _, _, m in ordered_results if m]
    effective_model = used_models[0] if used_models else cfg.model

    stitched = stitch_exam_batches(batch_extractions)

    hydrate_reference_text_from_pdf(
        stitched["textualReferences"],
        pdf_bytes=pdf_bytes,
    )
    materialize_question_images(
        stitched["questions"],
        pdf_bytes=pdf_bytes,
        crop_scale=cfg.render_scale_for_crop,
    )
    materialize_reference_images(
        stitched["textualReferences"],
        pdf_bytes=pdf_bytes,
        crop_scale=cfg.render_scale_for_crop,
    )

    stitched["extractionEngine"] = "ai"
    stitched["extractionModel"] = effective_model
    stitched["fallbackReason"] = None

    return stitched


def parse_exam_pdf_page_range_ai(
    pdf_bytes: bytes,
    start_page: int,
    end_page: int,
    total_pages: Optional[int] = None,
    config: Optional[AIConfig] = None,
    available_areas: Optional[List[str]] = None,
) -> Dict[str, Any]:
    """
    Extracts a single page range [start_page, end_page] (1-indexed inclusive) from an
    exam PDF using Gemini multimodal structured outputs and crops its visual regions.
    Designed to be called in parallel by the async queue orchestrator.
    """
    cfg = config or get_ai_config()
    client = _create_genai_client(cfg)

    actual_total = total_pages or get_pdf_page_count(pdf_bytes)
    if actual_total == 0:
        return {
            "questions": [],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
            "extractionEngine": "ai",
            "extractionModel": cfg.model,
            "fallbackReason": None,
        }

    batch_pages = render_pdf_pages_for_ai(
        pdf_bytes,
        scale=cfg.render_scale_for_ai,
        start_page=start_page,
        end_page=end_page,
    )
    if not batch_pages:
        return {
            "questions": [],
            "textualReferences": [],
            "detectedTitle": None,
            "duplicateGroups": [],
            "extractionEngine": "ai",
            "extractionModel": cfg.model,
            "fallbackReason": None,
        }

    page_nums = [p_num for p_num, _ in batch_pages]
    extractions, used_model = _extract_batch_with_split(
        client=client,
        config=cfg,
        batch_pages=batch_pages,
        total_pages=actual_total,
        available_areas=available_areas,
    )

    total_q = sum(len(ext.questions) for ext in extractions)
    total_ref = sum(len(ext.textual_references) for ext in extractions)
    logger.info(
        "Bloco paginas %s/%d (modelo=%s) concluido: %d questoes, %d textos",
        page_nums,
        actual_total,
        used_model,
        total_q,
        total_ref,
    )

    stitched = stitch_exam_batches(extractions)
    hydrate_reference_text_from_pdf(
        stitched["textualReferences"],
        pdf_bytes=pdf_bytes,
    )
    materialize_question_images(
        stitched["questions"],
        pdf_bytes=pdf_bytes,
        crop_scale=cfg.render_scale_for_crop,
    )
    materialize_reference_images(
        stitched["textualReferences"],
        pdf_bytes=pdf_bytes,
        crop_scale=cfg.render_scale_for_crop,
    )
    stitched["extractionEngine"] = "ai"
    stitched["extractionModel"] = used_model
    stitched["fallbackReason"] = None
    return stitched


def parse_answer_key_pdf_ai(
    pdf_bytes: bytes,
    prova_name: Optional[str] = None,
    exam_context: Optional[Dict[str, Any]] = None,
    config: Optional[AIConfig] = None,
) -> Dict[str, Any]:
    """
    Extracts structured answer keys (gabaritos) from any PDF layout using Gemini
    multimodal structured outputs, including all cargos/provas in a single pass.
    """
    cfg = config or get_ai_config()
    client = _create_genai_client(cfg)

    rendered_pages = render_pdf_pages_for_ai(pdf_bytes, scale=cfg.render_scale_for_ai)
    total_pages = len(rendered_pages)
    if total_pages == 0:
        return {
            "answers": [],
            "sectionAnswers": {},
            "availableProvas": [],
            "selectedProva": None,
            "allProvasAnswers": {},
            "allProvasSectionAnswers": {},
            "extractionEngine": "ai",
            "extractionModel": cfg.model,
            "fallbackReason": None,
        }

    logger.info(
        "Iniciando extracao multimodal do gabarito: %d pagina(s) (modelo=%s, prova_name=%s)",
        total_pages,
        cfg.model,
        prova_name,
    )

    ak_batch_size = max(1, cfg.answer_key_pages_per_batch)
    max_pages_single_call = max(ak_batch_size, 12)
    if total_pages <= max_pages_single_call:
        user_prompt = build_answer_key_user_prompt(
            total_pages, prova_name=prova_name, exam_context=exam_context
        )
        extraction, used_model = _call_gemini_structured(
            client=client,
            config=cfg,
            system_prompt=ANSWER_KEY_EXTRACTION_SYSTEM_PROMPT,
            user_prompt=user_prompt,
            page_images=rendered_pages,
            schema_cls=AIAnswerKeyExtraction,
        )
        formatted = format_answer_key_extraction(extraction)
        formatted["extractionEngine"] = "ai"
        formatted["extractionModel"] = used_model
        formatted["fallbackReason"] = None
        return formatted

    merged_answers: Dict[str, str] = {}
    merged_sections: Dict[str, Dict[str, str]] = {}
    merged_provas: Dict[str, Dict[str, str]] = {}
    merged_all_provas: Dict[str, Dict[str, str]] = {}
    merged_all_sections: Dict[str, Dict[str, Dict[str, str]]] = {}
    selected_prova: Optional[str] = None
    effective_model = cfg.model

    ak_batches = [
        rendered_pages[start : start + ak_batch_size]
        for start in range(0, total_pages, ak_batch_size)
    ]

    def _process_ak_batch(indexed_batch: Tuple[int, List[Tuple[int, bytes]]]) -> Tuple[int, Dict[str, Any], str]:
        b_idx, batch_pages = indexed_batch
        user_prompt = build_answer_key_user_prompt(
            len(batch_pages), prova_name=prova_name, exam_context=exam_context
        )
        extraction, used_model = _call_gemini_structured(
            client=client,
            config=cfg,
            system_prompt=ANSWER_KEY_EXTRACTION_SYSTEM_PROMPT,
            user_prompt=user_prompt,
            page_images=batch_pages,
            schema_cls=AIAnswerKeyExtraction,
        )
        return b_idx, format_answer_key_extraction(extraction), used_model

    ak_workers = max(1, cfg.answer_key_max_workers)
    if len(ak_batches) == 1 or ak_workers <= 1:
        ak_results = [_process_ak_batch((i, b)) for i, b in enumerate(ak_batches)]
    else:
        with ThreadPoolExecutor(max_workers=min(ak_workers, len(ak_batches))) as executor:
            ak_results = list(executor.map(_process_ak_batch, enumerate(ak_batches)))
        ak_results.sort(key=lambda item: item[0])

    for _, formatted, used_model in ak_results:
        effective_model = used_model
        if not selected_prova and formatted.get("selectedProva"):
            selected_prova = formatted["selectedProva"]
        for p in formatted.get("availableProvas", []):
            merged_provas.setdefault(p["id"], p)
        for ans in formatted.get("answers", []):
            merged_answers[ans["identifier"]] = ans["correctAlternative"]
        for sec_name, sec_list in formatted.get("sectionAnswers", {}).items():
            sec_map = merged_sections.setdefault(sec_name, {})
            for ans in sec_list:
                sec_map[ans["identifier"]] = ans["correctAlternative"]
        for pid, ans_list in formatted.get("allProvasAnswers", {}).items():
            pmap = merged_all_provas.setdefault(pid, {})
            for ans in ans_list:
                pmap[ans["identifier"]] = ans["correctAlternative"]
        for pid, sec_dict in formatted.get("allProvasSectionAnswers", {}).items():
            psec = merged_all_sections.setdefault(pid, {})
            for sec_name, sec_list in sec_dict.items():
                smap = psec.setdefault(sec_name, {})
                for ans in sec_list:
                    smap[ans["identifier"]] = ans["correctAlternative"]

    def _to_sorted_list(amap: Dict[str, str]) -> List[Dict[str, str]]:
        return [
            {"identifier": qid, "correctAlternative": alt}
            for qid, alt in sorted(
                amap.items(),
                key=lambda kv: int(kv[0]) if kv[0].isdigit() else 9999,
            )
        ]

    return {
        "answers": _to_sorted_list(merged_answers),
        "sectionAnswers": {sec: _to_sorted_list(smap) for sec, smap in merged_sections.items()},
        "availableProvas": list(merged_provas.values()),
        "selectedProva": selected_prova,
        "allProvasAnswers": {pid: _to_sorted_list(pmap) for pid, pmap in merged_all_provas.items()},
        "allProvasSectionAnswers": {
            pid: {sec: _to_sorted_list(smap) for sec, smap in psec.items()}
            for pid, psec in merged_all_sections.items()
        },
        "extractionEngine": "ai",
        "extractionModel": effective_model,
        "fallbackReason": None,
    }
