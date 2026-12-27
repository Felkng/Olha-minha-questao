import json
from typing import Any, Dict, List, Optional
from fastapi import FastAPI, UploadFile, File, Form, HTTPException, Query, Body
from fastapi.concurrency import run_in_threadpool
from parser import (
    inspect_pdf,
    parse_exam_pdf,
    parse_exam_pdf_batch,
    parse_answer_key_pdf,
)
from ai.config import get_ai_config, should_use_ai
from ai.tutor import (
    generate_question_hint,
    review_question_mistake,
    grade_discursive_answer,
)
from ai.textual_mapper import map_textual_references_ai
import logging

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger("pdf-worker")

app = FastAPI(title="Olha Minha Questão - PDF Worker", version="2.1.0")

@app.get("/health")
def health():
    cfg = get_ai_config()
    return {
        "status": "ok",
        "extractionMode": cfg.extraction_mode,
        "aiEnabled": should_use_ai(cfg),
        "model": cfg.model if should_use_ai(cfg) else None,
    }

@app.post("/inspect-pdf")
async def inspect_exam_pdf(file: UploadFile = File(...)):
    if not file.filename.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Apenas arquivos PDF são suportados.")
    try:
        content = await file.read()
        return await run_in_threadpool(inspect_pdf, content)
    except Exception as e:
        logger.error(f"Error inspecting PDF {file.filename}: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao inspecionar PDF: {str(e)}")

def _parse_available_areas(raw: Optional[str]) -> Optional[List[str]]:
    if not raw or not raw.strip():
        return None
    try:
        parsed = json.loads(raw)
        if isinstance(parsed, list):
            cleaned = [str(item).strip().upper() for item in parsed if item and str(item).strip()]
            return cleaned or None
    except Exception:
        cleaned = [part.strip().upper() for part in raw.split(",") if part.strip()]
        return cleaned or None
    return None


@app.post("/parse-exam-batch")
async def parse_exam_batch(
    file: UploadFile = File(...),
    start_page: int = Query(..., ge=1),
    end_page: int = Query(..., ge=1),
    total_pages: int = Query(None, ge=1),
    available_areas: Optional[str] = Form(None),
):
    if not file.filename.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Apenas arquivos PDF são suportados.")
    if end_page < start_page:
        raise HTTPException(status_code=400, detail="end_page deve ser maior ou igual a start_page.")
    try:
        content = await file.read()
        areas_list = _parse_available_areas(available_areas)
        result = await run_in_threadpool(
            parse_exam_pdf_batch,
            content,
            start_page,
            end_page,
            total_pages,
            areas_list,
        )
        logger.info(
            "Parsed batch %d-%d from %s: %d questions (%s)",
            start_page,
            end_page,
            file.filename,
            len(result.get("questions", [])),
            result.get("extractionEngine"),
        )
        return result
    except Exception as e:
        logger.error(f"Error parsing batch {start_page}-{end_page} of {file.filename}: {e}", exc_info=True)
        msg_lower = str(e).lower()
        transient_signals = ("503", "429", "timeout", "timed out", "unavailable", "quota", "resposta vazia", "max_tokens")
        status_code = 503 if any(sig in msg_lower for sig in transient_signals) else 500
        raise HTTPException(status_code=status_code, detail=f"Erro ao processar bloco do PDF: {str(e)}")

@app.post("/parse-exam-pdf")
async def parse_exam(
    file: UploadFile = File(...),
    available_areas: Optional[str] = Form(None),
):
    if not file.filename.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Apenas arquivos PDF são suportados.")

    try:
        content = await file.read()
        areas_list = _parse_available_areas(available_areas)
        result = await run_in_threadpool(parse_exam_pdf, content, areas_list)
        logger.info(f"Parsed {len(result.get('questions', []))} questions and {len(result.get('textualReferences', []))} references from {file.filename}")
        return result
    except Exception as e:
        logger.error(f"Error parsing exam PDF {file.filename}: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao processar PDF da prova: {str(e)}")

@app.post("/parse-answer-key-pdf")
async def parse_answer_key(
    file: UploadFile = File(...),
    prova_name: str = None,
    user_title: str = None,
    exam_detected_title: str = None,
    exam_banca: str = None,
    exam_year: int = None,
    exam_question_count: int = None,
    exam_sections: str = None,
):
    if not file.filename.lower().endswith(".pdf"):
        raise HTTPException(status_code=400, detail="Apenas arquivos PDF são suportados.")

    try:
        content = await file.read()
        exam_context = {
            k: v
            for k, v in {
                "user_title": user_title,
                "exam_detected_title": exam_detected_title,
                "exam_banca": exam_banca,
                "exam_year": exam_year,
                "exam_question_count": exam_question_count,
                "exam_sections": exam_sections,
            }.items()
            if v is not None and str(v).strip() != ""
        }
        result = await run_in_threadpool(
            parse_answer_key_pdf,
            content,
            prova_name=prova_name,
            exam_context=exam_context or None,
        )
        logger.info(
            f"Parsed {len(result.get('answers', []))} answers and {len(result.get('allProvasAnswers', {}))} cached cargos from {file.filename} (prova_name={prova_name})"
        )
        return result
    except Exception as e:
        logger.error(f"Error parsing answer key PDF {file.filename}: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao processar PDF do gabarito: {str(e)}")


@app.post("/ai/question-hint")
async def ai_question_hint(payload: Dict[str, Any] = Body(...)):
    try:
        return await run_in_threadpool(generate_question_hint, payload)
    except Exception as e:
        logger.error(f"Error generating question hint: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao gerar dica: {str(e)}")


@app.post("/ai/review-mistake")
async def ai_review_mistake(payload: Dict[str, Any] = Body(...)):
    try:
        return await run_in_threadpool(review_question_mistake, payload)
    except Exception as e:
        logger.error(f"Error reviewing mistake: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao revisar erro: {str(e)}")


@app.post("/ai/grade-discursive")
async def ai_grade_discursive(payload: Dict[str, Any] = Body(...)):
    try:
        return await run_in_threadpool(grade_discursive_answer, payload)
    except Exception as e:
        logger.error(f"Error grading discursive answer: {e}", exc_info=True)
        raise HTTPException(status_code=500, detail=f"Erro ao corrigir questão discursiva: {str(e)}")


@app.post("/ai/map-textual-references")
async def ai_map_textual_references(payload: Dict[str, Any] = Body(...)):
    try:
        return await run_in_threadpool(map_textual_references_ai, payload)
    except Exception as e:
        logger.error(f"Error mapping textual references: {e}", exc_info=True)
        msg_lower = str(e).lower()
        transient_signals = ("503", "429", "timeout", "timed out", "unavailable", "quota", "resposta vazia")
        status_code = 503 if any(sig in msg_lower for sig in transient_signals) else 500
        raise HTTPException(status_code=status_code, detail=f"Erro no mapeamento textual: {str(e)}")
