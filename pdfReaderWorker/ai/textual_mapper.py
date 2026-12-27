import base64
import io
import json
import logging
import re
import time
from typing import Any, Dict, List, Optional, Tuple

from PIL import Image
from pydantic import BaseModel, Field

from .config import AIConfig, get_ai_config
from .gemini_extractor import (
    DAILY_QUOTA_COOLDOWN_SECONDS,
    _create_genai_client,
    _is_daily_quota_error,
    _is_model_in_cooldown,
    _is_retryable_error,
    _mark_model_cooldown,
    _wait_for_rate_limit,
)

logger = logging.getLogger("pdf-worker.ai.textual_mapper")

_BASE64_DATA_URI_RE = re.compile(r"data:image/([a-zA-Z0-9.+-]+);base64,([A-Za-z0-9+/=\s]+)", re.I)
_BASE64_MD_IMG_RE = re.compile(r"!\[[^\]]*\]\(\s*data:image/[^)]+\)", re.I)

TEXTUAL_MAPPING_SYSTEM_PROMPT = """Voce e um especialista em analise de provas de concursos publicos e vestibulares brasileiros.

Sua unica tarefa e mapear corretamente cada questao desta prova aos seus respectivos textos de apoio (textos de leitura, artigos, cronicas, poemas, tirinhas, charges, infograficos ou textos motivadores).

VOCE RECEBERA:
1. `textual_references`: lista ordenada de textos de apoio desta prova, cada um identificado por `ref_index` (0, 1, 2...).
   Quando um texto de apoio for uma imagem (tirinha, charge, infografico, foto ou texto escaneado), a imagem sera enviada como anexo identificada pelo marcador `IMAGEM DO TEXTO DE APOIO ref_index=K`.
2. `questions`: lista ordenada de questoes desta prova, cada uma identificada por `question_index` (0, 1, 2...), contendo `identifier`, `section`, `areaName`, `questionType`, `enunciado` e eventuais `textualReferenceLabels`.

REGRAS OBRIGATORIAS:
1. VINCULE COM PRECISAO:
   - Associe uma questao a um ou mais `ref_index` quando:
     * o enunciado ou as alternativas mencionarem explicitamente o texto (ex: "Texto I", "Textos I e II", "no texto acima", "segundo o autor", "na linha 12", "no 3o paragrafo", "a charge", "a tirinha", "o infografico");
     * o texto de apoio declarar explicitamente a faixa de questoes (`questionRangeStart`..`questionRangeEnd` ou `referencedQuestionIds`) correspondente a esta questao e a mesma disciplina/secao;
     * houver dependencia semantica ou visual clara entre o enunciado/alternativas da questao e o conteudo do texto ou da imagem do texto de apoio;
     * uma questao discursiva/redacao utilizar textos motivadores (vincule TODOS os textos motivadores usados por ela).
2. NAO VINCULE QUESTOES AUTOSSUFICIENTES:
   - Se a questao NAO depender de nenhum texto de apoio (ex: questoes de Matematica, Informatica, Direito, Raciocinio Logico ou gramatica isolada que nao citam nenhum texto), retorne `textual_reference_indices: []` para ela (ou omita-a).
3. RESPEITE IDIOMAS E SECOES:
   - Em provas com multiplos idiomas (ex: Lingua Inglesa e Lingua Espanhola com numeracao 1 a 5 repetida), vincule textos em ingles APENAS a questoes de Lingua Inglesa e textos em espanhol APENAS a questoes de Lingua Espanhola.
4. APENAS INDICES VALIDOS:
   - Retorne apenas valores de `question_index` e `ref_index` existentes nas listas fornecidas, sem duplicatas.
   - Use apenas os textos de apoio desta prova (fornecidos na entrada).
"""


class AIQuestionReferenceMapping(BaseModel):
    question_index: int = Field(
        description="Indice 0-based da questao na lista `questions` fornecida."
    )
    textual_reference_indices: List[int] = Field(
        default_factory=list,
        description="Lista ordenada de indices 0-based (`ref_index`) dos textos de apoio usados por esta questao (vazia se nenhum).",
    )


class AITextualMappingResponse(BaseModel):
    mappings: List[AIQuestionReferenceMapping] = Field(
        default_factory=list,
        description="Mapeamento de cada questao que utiliza ao menos um texto de apoio (ou todas as questoes com lista vazia quando nao usarem).",
    )


def _decode_and_compress_image(data_uri: str, max_width: int = 1024, quality: int = 80) -> Optional[bytes]:
    if not data_uri:
        return None
    m = _BASE64_DATA_URI_RE.search(data_uri)
    if not m:
        return None
    try:
        raw = base64.b64decode(m.group(2).strip())
        img = Image.open(io.BytesIO(raw))
        if img.mode != "RGB":
            img = img.convert("RGB")
        if img.width > max_width:
            ratio = max_width / float(img.width)
            new_h = max(1, int(img.height * ratio))
            img = img.resize((max_width, new_h), Image.Resampling.LANCZOS)
        out = io.BytesIO()
        img.save(out, format="JPEG", quality=quality, optimize=True)
        return out.getvalue()
    except Exception as exc:
        logger.debug("Nao foi possivel decodificar/comprimir imagem de texto de apoio: %s", exc)
        return None


def _strip_base64_for_prompt(text: Optional[str], max_chars: int = 3500) -> str:
    if not text:
        return ""
    cleaned = _BASE64_MD_IMG_RE.sub("[IMAGEM ANEXADA]", text)
    cleaned = _BASE64_DATA_URI_RE.sub("[IMAGEM ANEXADA]", cleaned)
    cleaned = re.sub(r"\n{3,}", "\n\n", cleaned).strip()
    if len(cleaned) > max_chars:
        half = max_chars // 2 - 20
        cleaned = f"{cleaned[:half]}\n[... trecho omitido ...]\n{cleaned[-half:]}"
    return cleaned


def build_textual_mapping_payload(
    questions: List[Dict[str, Any]],
    textual_references: List[Dict[str, Any]],
) -> Tuple[Dict[str, Any], List[Tuple[int, bytes]]]:
    """
    Prepares compact textual JSON payload and extracts compressed JPEG attachments
    for textual references that are or contain images (cartoons, charts, scanned text).
    """
    compact_refs: List[Dict[str, Any]] = []
    ref_images: List[Tuple[int, bytes]] = []

    for r_idx, ref in enumerate(textual_references):
        raw_content = ref.get("content") or ""
        raw_media = ref.get("mediaUrl") or ""

        attached_image = False
        candidate_uris: List[str] = []
        if raw_media and "data:image/" in raw_media:
            candidate_uris.append(raw_media)
        for m in _BASE64_DATA_URI_RE.finditer(raw_content):
            uri = m.group(0)
            if uri not in candidate_uris:
                candidate_uris.append(uri)

        for uri in candidate_uris[:2]:
            jpeg_bytes = _decode_and_compress_image(uri)
            if jpeg_bytes:
                ref_images.append((r_idx, jpeg_bytes))
                attached_image = True

        compact_refs.append({
            "ref_index": r_idx,
            "label": ref.get("label"),
            "title": ref.get("title"),
            "subtitle": ref.get("subtitle"),
            "author": ref.get("author"),
            "caption": ref.get("caption"),
            "questionRangeStart": ref.get("questionRangeStart"),
            "questionRangeEnd": ref.get("questionRangeEnd"),
            "referencedQuestionIds": ref.get("referencedQuestionIds") or [],
            "hasAttachedImage": attached_image,
            "content": _strip_base64_for_prompt(raw_content, max_chars=3200),
        })

    compact_questions: List[Dict[str, Any]] = []
    for q_idx, q in enumerate(questions):
        alts_preview = [
            f"{a.get('identifier', '')}: {_strip_base64_for_prompt(a.get('text'), max_chars=180)}"
            for a in (q.get("alternatives") or [])[:5]
        ]
        compact_questions.append({
            "question_index": q_idx,
            "identifier": q.get("identifier"),
            "questionType": q.get("questionType") or "OBJECTIVE",
            "section": q.get("section"),
            "areaName": q.get("areaName"),
            "textualReferenceLabels": q.get("textualReferenceLabels") or [],
            "enunciado": _strip_base64_for_prompt(q.get("enunciado"), max_chars=1600),
            "alternativesPreview": alts_preview,
        })

    return {
        "textual_references": compact_refs,
        "questions": compact_questions,
    }, ref_images


def sanitize_mapping_response(
    response: AITextualMappingResponse,
    num_questions: int,
    num_refs: int,
) -> List[Dict[str, Any]]:
    by_q: Dict[int, List[int]] = {}
    for item in response.mappings or []:
        q_idx = item.question_index
        if not isinstance(q_idx, int) or q_idx < 0 or q_idx >= num_questions:
            continue
        valid_refs: List[int] = []
        for r_idx in item.textual_reference_indices or []:
            if isinstance(r_idx, int) and 0 <= r_idx < num_refs and r_idx not in valid_refs:
                valid_refs.append(r_idx)
        by_q[q_idx] = valid_refs

    return [
        {"questionIndex": q_idx, "textualReferenceIndices": by_q[q_idx]}
        for q_idx in sorted(by_q.keys())
    ]


def map_textual_references_ai(
    payload: Dict[str, Any],
    config: Optional[AIConfig] = None,
) -> Dict[str, Any]:
    questions = payload.get("questions") or []
    textual_references = payload.get("textualReferences") or payload.get("textual_references") or []

    if not questions or not textual_references:
        return {
            "mappings": [],
            "mappedQuestionCount": 0,
            "model": None,
        }

    cfg = config or get_ai_config()
    client = _create_genai_client(cfg)
    from google.genai import types

    compact_payload, ref_images = build_textual_mapping_payload(questions, textual_references)

    user_text = (
        "Analise os textos de apoio e as questoes desta prova abaixo e retorne o mapeamento "
        "preciso de cada questao para os indices (`ref_index`) dos textos de apoio que ela utiliza.\n\n"
        + json.dumps(compact_payload, ensure_ascii=False)
    )

    contents: List[Any] = [user_text]
    for r_idx, img_bytes in ref_images:
        contents.append(f"IMAGEM DO TEXTO DE APOIO ref_index={r_idx}:")
        contents.append(types.Part.from_bytes(data=img_bytes, mime_type="image/jpeg"))

    gen_config = types.GenerateContentConfig(
        system_instruction=TEXTUAL_MAPPING_SYSTEM_PROMPT,
        response_mime_type="application/json",
        response_schema=AITextualMappingResponse,
        temperature=0.0,
        max_output_tokens=min(cfg.max_output_tokens, 16384),
    )

    candidate_models = [cfg.model]
    for extra in (cfg.fallback_model, "gemini-3.1-flash-lite", "gemini-flash-lite-latest"):
        if extra and extra not in candidate_models:
            candidate_models.append(extra)

    active_candidates = [m for m in candidate_models if not _is_model_in_cooldown(m)] or candidate_models
    attempts = cfg.max_retries + 1
    last_exc: Optional[Exception] = None

    for model_name in active_candidates:
        for attempt in range(1, attempts + 1):
            _wait_for_rate_limit(cfg.min_request_interval_seconds)
            try:
                response = client.models.generate_content(
                    model=model_name,
                    contents=contents,
                    config=gen_config,
                )
                parsed = getattr(response, "parsed", None)
                if not isinstance(parsed, AITextualMappingResponse):
                    raw_text = getattr(response, "text", None)
                    if raw_text:
                        parsed = AITextualMappingResponse.model_validate_json(raw_text)
                    else:
                        raise ValueError("Resposta vazia recebida da API Gemini no mapeamento textual.")

                sanitized = sanitize_mapping_response(parsed, len(questions), len(textual_references))
                mapped_count = sum(1 for item in sanitized if item["textualReferenceIndices"])
                logger.info(
                    "Mapeamento textual concluido (modelo=%s, %d textos, %d imagens de texto, %d/%d questoes vinculadas).",
                    model_name,
                    len(textual_references),
                    len(ref_images),
                    mapped_count,
                    len(questions),
                )
                return {
                    "mappings": sanitized,
                    "mappedQuestionCount": mapped_count,
                    "model": model_name,
                }
            except Exception as exc:
                last_exc = exc
                if _is_daily_quota_error(exc):
                    _mark_model_cooldown(model_name, DAILY_QUOTA_COOLDOWN_SECONDS)
                if attempt < attempts and _is_retryable_error(exc):
                    backoff = min(10.0, (2 ** attempt) * 1.2)
                    logger.warning(
                        "Erro transitorio no mapeamento textual (%s, tentativa %d/%d): %s. Aguardando %.1fs...",
                        model_name,
                        attempt,
                        attempts,
                        exc,
                        backoff,
                    )
                    time.sleep(backoff)
                    continue
                if model_name != active_candidates[-1]:
                    logger.warning(
                        "Modelo %s falhou no mapeamento textual (%s). Tentando modelo alternativo...",
                        model_name,
                        exc,
                    )
                    break
                raise

    assert last_exc is not None
    raise last_exc
