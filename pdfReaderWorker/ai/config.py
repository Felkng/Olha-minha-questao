import os
from dataclasses import dataclass


@dataclass(frozen=True)
class AIConfig:
    api_key: str
    model: str
    fallback_model: str
    extraction_mode: str  # "auto" | "ai" | "legacy"
    pages_per_batch: int
    max_workers: int
    min_request_interval_seconds: float
    request_timeout_seconds: int
    max_retries: int
    render_scale_for_ai: float
    render_scale_for_crop: float


def _parse_int(name: str, default: int, minimum: int = 1) -> int:
    raw = os.getenv(name)
    if not raw:
        return default
    try:
        return max(minimum, int(raw.strip()))
    except ValueError:
        return default


def _parse_float(name: str, default: float, minimum: float = 0.0) -> float:
    raw = os.getenv(name)
    if not raw:
        return default
    try:
        return max(minimum, float(raw.strip()))
    except ValueError:
        return default


def get_ai_config() -> AIConfig:
    mode = (os.getenv("EXTRACTION_MODE") or "auto").strip().lower()
    if mode not in ("auto", "ai", "legacy"):
        mode = "auto"

    return AIConfig(
        api_key=(os.getenv("GEMINI_API_KEY") or "").strip(),
        model=(os.getenv("GEMINI_MODEL") or "gemini-3.5-flash-lite").strip(),
        fallback_model=(os.getenv("GEMINI_FALLBACK_MODEL") or "gemini-3.1-flash-lite").strip(),
        extraction_mode=mode,
        pages_per_batch=_parse_int("AI_PAGES_PER_BATCH", default=5, minimum=1),
        max_workers=_parse_int("AI_MAX_WORKERS", default=3, minimum=1),
        min_request_interval_seconds=_parse_float(
            "AI_MIN_REQUEST_INTERVAL_SECONDS", default=1.0, minimum=0.0
        ),
        request_timeout_seconds=_parse_int("AI_REQUEST_TIMEOUT", default=120, minimum=10),
        max_retries=_parse_int("AI_MAX_RETRIES", default=4, minimum=0),
        render_scale_for_ai=_parse_float("AI_RENDER_SCALE", default=2.0, minimum=1.0),
        render_scale_for_crop=_parse_float("AI_CROP_RENDER_SCALE", default=3.5, minimum=1.5),
    )


def should_use_ai(config: AIConfig | None = None) -> bool:
    cfg = config or get_ai_config()
    if cfg.extraction_mode == "legacy":
        return False
    if cfg.extraction_mode == "ai":
        return True
    return bool(cfg.api_key)
