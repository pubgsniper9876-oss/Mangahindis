"""Minimal environment-driven configuration — NO Gemini or AI API key required!

Only TELEGRAM_BOT_TOKEN is required (add it in GitHub Secrets).
OCR runs 100% free & offline on GitHub Actions using Tesseract OCR.
"""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path
from typing import FrozenSet

try:
    from dotenv import load_dotenv

    load_dotenv()
except ImportError:
    pass


def _parse_int(name: str, default: int, minimum: int = 1) -> int:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError as exc:
        raise ValueError(f"Invalid integer for {name}: {raw!r}") from exc
    return max(value, minimum)


def _parse_float(name: str, default: float, minimum: float = 0.0) -> float:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        value = float(raw)
    except ValueError as exc:
        raise ValueError(f"Invalid float for {name}: {raw!r}") from exc
    return max(value, minimum)


def _parse_bool(name: str, default: bool) -> bool:
    raw = os.getenv(name, "").strip().lower()
    if not raw:
        return default
    return raw in {"1", "true", "yes", "on"}


def _parse_chat_ids(name: str) -> FrozenSet[int]:
    raw = os.getenv(name, "").strip()
    if not raw:
        return frozenset()
    result = set()
    for part in raw.split(","):
        item = part.strip()
        if not item:
            continue
        try:
            result.add(int(item))
        except ValueError as exc:
            raise ValueError(f"Invalid chat ID in {name}: {item!r}") from exc
    return frozenset(result)


@dataclass(frozen=True)
class BotConfig:
    # ONLY required secret — from Telegram @BotFather
    telegram_bot_token: str

    # Optional security: comma-separated Telegram chat IDs (empty = allow anyone)
    allowed_chat_ids: FrozenSet[int] = field(default_factory=frozenset)

    # Free local Tesseract OCR settings (runs on GitHub Actions Ubuntu server)
    ocr_lang: str = "eng"
    ocr_psm: int = 11  # Sparse text — best for scattered comic/manga speech bubbles
    ocr_min_confidence: int = 45
    ocr_target_width: int = 1800
    tile_max_height: int = 2800
    tile_overlap_px: int = 160
    ocr_batch_size: int = 5

    # Telegram Bot API limits
    telegram_poll_timeout_seconds: int = 2
    max_updates_per_run: int = 15
    max_zip_size_mb: int = 20
    max_json_size_mb: int = 10
    max_pages_per_chapter: int = 250
    max_uncompressed_mb: int = 250

    # When merging user-uploaded Hinglish JSON, auto-convert lowercase letters to UPPERCASE
    auto_uppercase_on_merge: bool = True

    # Reliability & GitHub Actions runtime protection
    max_retries: int = 4
    initial_backoff_seconds: float = 2.0
    max_backoff_seconds: float = 40.0
    http_timeout_seconds: int = 90
    run_time_budget_seconds: int = 240

    # Persistent directories
    state_dir: Path = Path("state")
    work_dir: Path = Path("work")

    @property
    def max_zip_bytes(self) -> int:
        return self.max_zip_size_mb * 1024 * 1024

    @property
    def max_json_bytes(self) -> int:
        return self.max_json_size_mb * 1024 * 1024

    @property
    def max_uncompressed_bytes(self) -> int:
        return self.max_uncompressed_mb * 1024 * 1024

    @property
    def state_file(self) -> Path:
        return self.state_dir / "bot_state.json"

    @property
    def chapters_dir(self) -> Path:
        return self.state_dir / "chapters"

    def is_chat_allowed(self, chat_id: int) -> bool:
        if not self.allowed_chat_ids:
            return True
        return chat_id in self.allowed_chat_ids

    def ensure_directories(self) -> None:
        self.state_dir.mkdir(parents=True, exist_ok=True)
        self.chapters_dir.mkdir(parents=True, exist_ok=True)
        self.work_dir.mkdir(parents=True, exist_ok=True)


def load_config(require_secrets: bool = True) -> BotConfig:
    """Load config from environment variables / GitHub Secrets."""
    telegram_token = os.getenv("TELEGRAM_BOT_TOKEN", "").strip()
    if require_secrets and not telegram_token:
        raise EnvironmentError(
            "Missing required secret TELEGRAM_BOT_TOKEN. "
            "Add it in GitHub Repo > Settings > Secrets and variables > Actions."
        )

    return BotConfig(
        telegram_bot_token=telegram_token,
        allowed_chat_ids=_parse_chat_ids("ALLOWED_CHAT_IDS"),
        ocr_lang=os.getenv("OCR_LANG", "eng").strip() or "eng",
        ocr_psm=_parse_int("OCR_PSM", 11, 1),
        ocr_min_confidence=_parse_int("OCR_MIN_CONFIDENCE", 45, 0),
        ocr_target_width=_parse_int("OCR_TARGET_WIDTH", 1800, 600),
        tile_max_height=_parse_int("TILE_MAX_HEIGHT", 2800, 800),
        tile_overlap_px=_parse_int("TILE_OVERLAP_PX", 160, 0),
        ocr_batch_size=_parse_int("OCR_BATCH_SIZE", 5, 1),
        telegram_poll_timeout_seconds=_parse_int("TELEGRAM_POLL_TIMEOUT_SECONDS", 2, 0),
        max_updates_per_run=_parse_int("MAX_UPDATES_PER_RUN", 15, 1),
        max_zip_size_mb=_parse_int("MAX_ZIP_SIZE_MB", 20, 1),
        max_json_size_mb=_parse_int("MAX_JSON_SIZE_MB", 10, 1),
        max_pages_per_chapter=_parse_int("MAX_PAGES_PER_CHAPTER", 250, 1),
        max_uncompressed_mb=_parse_int("MAX_UNCOMPRESSED_MB", 250, 10),
        auto_uppercase_on_merge=_parse_bool("AUTO_UPPERCASE_ON_MERGE", True),
        max_retries=_parse_int("MAX_RETRIES", 4, 1),
        initial_backoff_seconds=_parse_float("INITIAL_BACKOFF_SECONDS", 2.0, 0.2),
        max_backoff_seconds=_parse_float("MAX_BACKOFF_SECONDS", 40.0, 1.0),
        http_timeout_seconds=_parse_int("HTTP_TIMEOUT_SECONDS", 90, 10),
        run_time_budget_seconds=_parse_int("RUN_TIME_BUDGET_SECONDS", 240, 30),
        state_dir=Path(os.getenv("STATE_DIR", "state")),
        work_dir=Path(os.getenv("WORK_DIR", "work")),
    )
