import base64
import logging
import re
from typing import Any, Dict, List, Optional, Tuple

from pydantic import BaseModel, Field

from .config import get_ai_config, should_use_ai
from .gemini_extractor import _call_gemini_structured, _create_genai_client

logger = logging.getLogger("pdf-worker.ai.tutor")

_DATA_URL_RE = re.compile(r"^data:(image/[a-zA-Z0-9.+-]+);base64,(.+)$", re.DOTALL)


class QuestionHintSchema(BaseModel):
    hint: str = Field(
        description=(
            "Dica breve e pedagógica (2 a 4 frases) que orienta o raciocínio do estudante "
            "sem nunca revelar a letra correta nem entregar a resposta."
        )
    )


class MistakeReviewSchema(BaseModel):
    whyUserChoseIt: str = Field(
        description=(
            "Análise empática e didática explicando por que a alternativa escolhida pelo estudante "
            "pode ter parecido correta ou qual pegadinha/erro conceitual ela explora."
        )
    )
    correctReasoning: str = Field(
        description=(
            "Explicação clara e passo a passo de como resolver a questão e por que a alternativa "
            "gabarito é a correta."
        )
    )
    keyTakeaway: str = Field(
        description="Resumo em 1 frase curta com a regra ou conceito principal para memorizar."
    )


class DiscursiveGradeSchema(BaseModel):
    score: int = Field(
        ge=0,
        le=100,
        description="Nota final geral de 0 a 100 considerando gramática e conteúdo/contexto.",
    )
    grammarScore: int = Field(
        ge=0,
        le=100,
        description="Sub-nota de 0 a 100 para ortografia, pontuação, coesão, coerência e clareza.",
    )
    contentScore: int = Field(
        ge=0,
        le=100,
        description="Sub-nota de 0 a 100 para aderência ao tema, critérios da proposta e domínio do conteúdo.",
    )
    summary: str = Field(
        description="Parecer geral objetivo em 2 a 3 frases sobre o desempenho na resposta discursiva."
    )
    strengths: List[str] = Field(
        default_factory=list,
        description="Lista concisa (1 a 4 itens) de pontos fortes do texto.",
    )
    grammarFeedback: List[str] = Field(
        default_factory=list,
        description="Lista objetiva de apontamentos gramaticais, ortográficos ou de coesão (vazia se não houver problemas relevantes).",
    )
    contentFeedback: List[str] = Field(
        default_factory=list,
        description="Lista objetiva de apontamentos contextuais, argumentativos e de aderência aos critérios da questão.",
    )
    suggestedImprovements: str = Field(
        description="Orientação prática e direta sobre como aprimorar a resposta para alcançar nota máxima."
    )


HINT_SYSTEM_PROMPT = (
    "Você é um tutor didático brasileiro experiente em vestibulares e concursos públicos. "
    "Sua missão é fornecer UMA DICA BREVE que funcione apenas como GUIA de raciocínio para o estudante.\n"
    "REGRAS OBRIGATÓRIAS:\n"
    "1. NUNCA revele qual letra ou alternativa está correta.\n"
    "2. NUNCA transcreva ou parafraseie diretamente o texto da alternativa correta a ponto de entregá-la.\n"
    "3. NUNCA elimine alternativas até restar apenas uma.\n"
    "4. Foque em lembrar o conceito-chave, a lei/fórmula aplicável, o detalhe importante do enunciado ou do texto de apoio que destrava o raciocínio.\n"
    "5. Seja conciso (2 a 4 frases), claro, encorajador e escreva em português do Brasil."
)

MISTAKE_REVIEW_SYSTEM_PROMPT = (
    "Você é um professor particular brasileiro experiente em vestibulares e concursos públicos. "
    "Um estudante acabou de errar uma questão objetiva. Sua missão é:\n"
    "1. Analisar a alternativa que o estudante marcou e entender a lógica plausível ou pegadinha que levou a essa escolha (sem julgamento, de forma acolhedora e didática).\n"
    "2. Explicar de forma clara e objetiva o erro conceitual da alternativa escolhida e ensinar o passo a passo correto para chegar à alternativa gabarito.\n"
    "3. Entregar um ponto-chave curto para memorização.\n"
    "Escreva sempre em português do Brasil, de maneira clara, direta e bem estruturada."
)

DISCURSIVE_GRADE_SYSTEM_PROMPT = (
    "Você é um corretor oficial rigoroso e justo de provas discursivas e redações de concursos e vestibulares brasileiros. "
    "Analise o enunciado da questão, os textos de apoio (caso existam) e a resposta escrita pelo estudante.\n"
    "REGRAS DE AVALIAÇÃO:\n"
    "1. Identifique quaisquer critérios explícitos de avaliação mencionados no enunciado ou nos textos de apoio (tema, gênero textual, tópicos obrigatórios, abordagem técnica, extensão) e aplique-os rigorosamente.\n"
    "2. Quando não houver critérios explícitos detalhados, avalie com rigor padrão: aderência ao tema/proposta, precisão conceitual/argumentativa, estrutura, coesão, coerência e norma culta da língua portuguesa.\n"
    "3. Se a resposta fugir totalmente do tema, for vazia, sem sentido ou cópia pura do enunciado, atribua nota muito baixa (0 a 15).\n"
    "4. Atribua pontuações inteiras de 0 a 100 (score geral, grammarScore e contentScore) coerentes com os apontamentos.\n"
    "5. Seja construtivo, específico (citando trechos quando útil) e objetivo, escrevendo em português do Brasil."
)


def _decode_images(images_base64: Optional[List[str]]) -> List[Tuple[int, bytes]]:
    decoded: List[Tuple[int, bytes]] = []
    if not images_base64:
        return decoded
    for idx, raw in enumerate(images_base64[:4], start=1):
        if not raw or not isinstance(raw, str):
            continue
        s = raw.strip()
        match = _DATA_URL_RE.match(s)
        b64_payload = match.group(2) if match else s
        try:
            img_bytes = base64.b64decode(b64_payload)
            if img_bytes:
                decoded.append((idx, img_bytes))
        except Exception:
            continue
    return decoded


def _format_textual_references(refs: Optional[List[Dict[str, Any]]]) -> str:
    if not refs:
        return ""
    blocks: List[str] = []
    for idx, ref in enumerate(refs, start=1):
        title = (ref.get("title") or f"Texto de Apoio {idx}").strip()
        content = (ref.get("content") or "").strip()
        if content:
            # Remove base64 inline images from plain text prompt to avoid token bloat
            clean_content = re.sub(r"!\[[^\]]*\]\(data:image/[^)]+\)", "[imagem de apoio]", content)
            blocks.append(f"[{title}]\n{clean_content[:4000]}")
    return "\n\n".join(blocks)


def _format_alternatives(alts: Optional[List[Dict[str, Any]]], include_correct_flag: bool = True) -> str:
    if not alts:
        return ""
    lines: List[str] = []
    for alt in alts:
        iden = (alt.get("identifier") or "").strip()
        text = (alt.get("text") or "").strip()
        clean_text = re.sub(r"!\[[^\]]*\]\(data:image/[^)]+\)", "[imagem na alternativa]", text)
        tag = " [GABARITO OFICIAL]" if include_correct_flag and alt.get("isCorrect") else ""
        lines.append(f"({iden}) {clean_text}{tag}")
    return "\n".join(lines)


def _clamp_score(value: int) -> int:
    return max(0, min(100, int(value)))


def generate_question_hint(payload: Dict[str, Any]) -> Dict[str, Any]:
    cfg = get_ai_config()
    if not should_use_ai(cfg):
        raise RuntimeError("Recurso de IA indisponível no momento.")

    enunciado = (payload.get("enunciado") or "").strip()
    question_type = (payload.get("questionType") or "OBJECTIVE").strip().upper()
    refs_text = _format_textual_references(payload.get("textualReferences"))
    alts_text = _format_alternatives(payload.get("alternatives"), include_correct_flag=True)
    images = _decode_images(payload.get("imagesBase64"))

    parts = [f"TIPO DA QUESTÃO: {question_type}"]
    if refs_text:
        parts.append(f"TEXTOS DE APOIO:\n{refs_text}")
    parts.append(f"ENUNCIADO:\n{enunciado}")
    if alts_text:
        parts.append(f"ALTERNATIVAS (use o gabarito APENAS para saber o conceito-chave, SEM revelá-lo):\n{alts_text}")
    parts.append("Gere uma dica breve e orientadora em JSON seguindo estritamente as regras.")

    client = _create_genai_client(cfg)
    result, used_model = _call_gemini_structured(
        client=client,
        config=cfg,
        system_prompt=HINT_SYSTEM_PROMPT,
        user_prompt="\n\n".join(parts),
        page_images=images,
        schema_cls=QuestionHintSchema,
    )
    logger.info("Dica gerada com sucesso via %s", used_model)
    return {"hint": result.hint.strip()}


def review_question_mistake(payload: Dict[str, Any]) -> Dict[str, Any]:
    cfg = get_ai_config()
    if not should_use_ai(cfg):
        raise RuntimeError("Recurso de IA indisponível no momento.")

    enunciado = (payload.get("enunciado") or "").strip()
    refs_text = _format_textual_references(payload.get("textualReferences"))
    alts_text = _format_alternatives(payload.get("alternatives"), include_correct_flag=True)
    selected_id = (payload.get("selectedAlternativeIdentifier") or "").strip()
    selected_text = (payload.get("selectedAlternativeText") or "").strip()
    correct_id = (payload.get("correctAlternativeIdentifier") or "").strip()
    correct_text = (payload.get("correctAlternativeText") or "").strip()
    images = _decode_images(payload.get("imagesBase64"))

    parts: List[str] = []
    if refs_text:
        parts.append(f"TEXTOS DE APOIO:\n{refs_text}")
    parts.append(f"ENUNCIADO:\n{enunciado}")
    if alts_text:
        parts.append(f"ALTERNATIVAS:\n{alts_text}")
    parts.append(f"ALTERNATIVA MARCADA PELO ESTUDANTE (INCORRETA): ({selected_id}) {selected_text}")
    parts.append(f"ALTERNATIVA CORRETA (GABARITO): ({correct_id}) {correct_text}")
    parts.append("Analise por que o estudante pode ter marcado a alternativa incorreta e ensine a resolver corretamente.")

    client = _create_genai_client(cfg)
    result, used_model = _call_gemini_structured(
        client=client,
        config=cfg,
        system_prompt=MISTAKE_REVIEW_SYSTEM_PROMPT,
        user_prompt="\n\n".join(parts),
        page_images=images,
        schema_cls=MistakeReviewSchema,
    )
    logger.info("Revisao de erro gerada com sucesso via %s", used_model)
    return {
        "whyUserChoseIt": result.whyUserChoseIt.strip(),
        "correctReasoning": result.correctReasoning.strip(),
        "keyTakeaway": result.keyTakeaway.strip(),
    }


def grade_discursive_answer(payload: Dict[str, Any]) -> Dict[str, Any]:
    cfg = get_ai_config()
    if not should_use_ai(cfg):
        raise RuntimeError("Recurso de IA indisponível no momento.")

    enunciado = (payload.get("enunciado") or "").strip()
    refs_text = _format_textual_references(payload.get("textualReferences"))
    user_answer = (payload.get("userAnswerText") or "").strip()
    images = _decode_images(payload.get("imagesBase64"))

    if not user_answer:
        return {
            "score": 0,
            "grammarScore": 0,
            "contentScore": 0,
            "summary": "Nenhuma resposta foi escrita para avaliação.",
            "strengths": [],
            "grammarFeedback": [],
            "contentFeedback": ["É necessário redigir uma resposta para que a correção possa ser realizada."],
            "suggestedImprovements": "Leia atentamente a proposta e os textos de apoio e elabore sua resposta discursiva.",
        }

    parts: List[str] = []
    if refs_text:
        parts.append(f"TEXTOS DE APOIO E EVENTUAIS CRITÉRIOS:\n{refs_text}")
    parts.append(f"PROPOSTA / ENUNCIADO DA QUESTÃO DISCURSIVA:\n{enunciado}")
    parts.append(f"RESPOSTA ESCRITA PELO ESTUDANTE:\n{user_answer}")
    parts.append(
        "Avalie gramaticalmente e contextualmente a resposta acima considerando todos os critérios presentes "
        "no enunciado e nos textos de apoio, atribuindo notas de 0 a 100."
    )

    client = _create_genai_client(cfg)
    result, used_model = _call_gemini_structured(
        client=client,
        config=cfg,
        system_prompt=DISCURSIVE_GRADE_SYSTEM_PROMPT,
        user_prompt="\n\n".join(parts),
        page_images=images,
        schema_cls=DiscursiveGradeSchema,
    )
    logger.info("Correcao discursiva gerada com sucesso via %s (score=%d)", used_model, result.score)
    return {
        "score": _clamp_score(result.score),
        "grammarScore": _clamp_score(result.grammarScore),
        "contentScore": _clamp_score(result.contentScore),
        "summary": result.summary.strip(),
        "strengths": [s.strip() for s in (result.strengths or []) if s and s.strip()],
        "grammarFeedback": [s.strip() for s in (result.grammarFeedback or []) if s and s.strip()],
        "contentFeedback": [s.strip() for s in (result.contentFeedback or []) if s and s.strip()],
        "suggestedImprovements": result.suggestedImprovements.strip(),
    }
