import hashlib
import io
import logging
import re
import unicodedata
from typing import Any, Dict, List, Optional

import pdfplumber

logger = logging.getLogger("pdf-worker.fingerprint")

KNOWN_BANCAS = [
    ("INSTITUTO CONSULPLAN", "CONSULPLAN"),
    ("CONSULPLAN", "CONSULPLAN"),
    ("CESGRANRIO", "CESGRANRIO"),
    ("FUNDAÇÃO GETULIO VARGAS", "FGV"),
    ("FUNDACAO GETULIO VARGAS", "FGV"),
    ("FGV", "FGV"),
    ("FUNDAÇÃO CARLOS CHAGAS", "FCC"),
    ("FUNDACAO CARLOS CHAGAS", "FCC"),
    ("FCC", "FCC"),
    ("CEBRASPE", "CEBRASPE"),
    ("CESPE", "CEBRASPE"),
    ("VUNESP", "VUNESP"),
    ("IBFC", "IBFC"),
    ("IDECAN", "IDECAN"),
    ("QUADRIX", "QUADRIX"),
    ("INSTITUTO AOCP", "AOCP"),
    ("AOCP", "AOCP"),
    ("FUNDATEC", "FUNDATEC"),
    ("SELECON", "SELECON"),
    ("FEPESE", "FEPESE"),
    ("FUVEST", "FUVEST"),
    ("ENEM", "ENEM"),
    ("MARINHA DO BRASIL", "MARINHA"),
    ("CP-T/", "MARINHA"),
    ("EXÉRCITO BRASILEIRO", "EXERCITO"),
    ("ITA", "ITA"),
    ("IME", "IME"),
]

STOPWORDS = {
    "para", "como", "mais", "pela", "pelo", "pelos", "pelas", "entre", "sobre",
    "apos", "antes", "onde", "quando", "qual", "quais", "esse", "essa", "este",
    "esta", "isso", "isto", "aquele", "aquela", "seus", "suas", "nosso", "nossa",
    "pode", "podem", "seria", "foram", "sendo", "tendo", "muito", "muita", "cada",
    "todo", "toda", "todos", "todas", "outro", "outra", "outros", "outras", "ainda",
    "mesmo", "mesma", "assim", "entao", "porque", "pois", "apenas", "somente",
    "questao", "alternativa", "assinale", "correta", "incorreta", "concurso",
    "publico", "prova", "pagina", "rascunho", "pciconcursos", "pcimarkpci",
}


def _strip_accents(text: str) -> str:
    nfd = unicodedata.normalize("NFD", text or "")
    return "".join(ch for ch in nfd if unicodedata.category(ch) != "Mn")


def _extract_exam_code(text: str) -> Optional[str]:
    patterns = [
        r"\b(CP-T/\d{2,4})\b",
        r"\b(EDITAL\s*(?:N[º°\.]?)?\s*\d{1,4}/\d{2,4})\b",
        r"\b(PROVA\s*\d{1,3})\b",
        r"\b(CADERNO\s+[A-Z0-9]{1,8})\b",
        r"\b(TIPO\s+[A-Z0-9]{1,4})\b",
    ]
    for pat in patterns:
        m = re.search(pat, text, re.I)
        if m:
            return re.sub(r"\s+", " ", m.group(1)).strip().upper()
    return None


def _extract_banca(text: str) -> Optional[str]:
    norm = _strip_accents(text).upper()
    for needle, canonical in KNOWN_BANCAS:
        n_needle = _strip_accents(needle).upper()
        if len(n_needle) <= 3:
            if re.search(rf"\b{re.escape(n_needle)}\b", norm):
                return canonical
        elif n_needle in norm:
            return canonical
    return None


def _extract_year(text: str) -> Optional[int]:
    years = [int(y) for y in re.findall(r"\b((?:199\d|20[0-3]\d))\b", text)]
    if not years:
        return None
    # Most recent plausible year in header/cover
    return max(years)


def _extract_color(text: str) -> Optional[str]:
    m = re.search(
        r"\b(?:PROVA|CADERNO|COR)?\s*(AMARELA|AZUL|BRANCA|VERDE|ROSA|CINZA|CINZENTA|LARANJA)\b",
        _strip_accents(text).upper(),
    )
    return m.group(1) if m else None


def _extract_title(first_pages_text: str) -> Optional[str]:
    for line in first_pages_text.splitlines():
        clean = re.sub(r"\s+", " ", line).strip()
        if len(clean) < 8 or len(clean) > 140:
            continue
        low = _strip_accents(clean).lower()
        if any(
            skip in low
            for skip in (
                "leia atentamente",
                "instrucoes",
                "pcimarkpci",
                "pciconcursos",
                "rascunho",
                "folha de respostas",
                "www.",
                "http",
            )
        ):
            continue
        if re.search(
            r"(?i)(?:concurso|prova\s*\d+|analista|tecnico|engenheiro|auditor|vestibular|enem|processo\s+seletivo|camara|prefeitura|tribunal|ministerio|banco)",
            clean,
        ):
            return clean
    return None


def _build_text_signature(sample_text: str, max_tokens: int = 120) -> str:
    norm = _strip_accents(sample_text).lower()
    norm = re.sub(r"pcimarkpci[a-z0-9_]*", " ", norm)
    norm = re.sub(r"https?://\S+|www\.\S+", " ", norm)
    tokens = re.findall(r"[a-z0-9]{4,}", norm)
    filtered: List[str] = []
    seen_recent = set()
    for tok in tokens:
        if tok in STOPWORDS or tok.isdigit():
            continue
        if tok not in seen_recent:
            filtered.append(tok)
            seen_recent.add(tok)
            if len(filtered) >= max_tokens:
                break
    return " ".join(filtered)


def extract_pdf_fingerprint(pdf_bytes: bytes) -> Dict[str, Any]:
    """
    Fast (<500ms) local text + regex fingerprint extractor for similarity matching
    without invoking any AI model.
    """
    file_hash = hashlib.sha256(pdf_bytes).hexdigest()
    header_chunks: List[str] = []
    body_chunks: List[str] = []
    question_count_estimate = 0

    try:
        with pdfplumber.open(io.BytesIO(pdf_bytes)) as pdf:
            total_pages = len(pdf.pages)
            for idx, page in enumerate(pdf.pages):
                if idx < 6:
                    txt = page.extract_text() or ""
                    if idx < 3:
                        header_chunks.append(txt)
                    body_chunks.append(txt)
                    question_count_estimate += len(
                        re.findall(r"(?m)^\s*(?:QUEST[ÃA]O|ITEM)?\s*\d{1,3}\s*[\.\-\):]", txt, re.I)
                    )
                elif idx < 25:
                    txt = page.extract_text() or ""
                    question_count_estimate += len(
                        re.findall(r"(?m)^\s*(?:QUEST[ÃA]O|ITEM)\s*\d{1,3}\b", txt, re.I)
                    )
    except Exception as exc:
        logger.warning("Erro ao extrair fingerprint com pdfplumber: %s", exc)
        total_pages = 0

    header_text = "\n".join(header_chunks)
    body_text = "\n".join(body_chunks)

    return {
        "fileHash": file_hash,
        "examCode": _extract_exam_code(header_text),
        "detectedTitle": _extract_title(header_text),
        "detectedYear": _extract_year(header_text),
        "detectedBanca": _extract_banca(header_text),
        "detectedColor": _extract_color(header_text),
        "questionCountEstimate": question_count_estimate,
        "totalPages": total_pages,
        "textSignature": _build_text_signature(body_text),
    }
