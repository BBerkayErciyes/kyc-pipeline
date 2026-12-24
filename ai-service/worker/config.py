"""Worker settings, read from the environment."""
import os
import sys
from dataclasses import dataclass
from pathlib import Path

DEFAULT_STORAGE_ROOT = Path(__file__).resolve().parents[2] / "core-backend" / "uploads"
DEFAULT_RETRY_DELAYS_MS = "5000,30000,120000,600000"


@dataclass(frozen=True)
class Config:
    rabbitmq_url: str
    storage_root: Path
    retry_delays_ms: tuple[int, ...]

    @classmethod
    def from_env(cls) -> "Config":
        url = os.getenv("RABBITMQ_URL")
        if not url:
            sys.exit("FATAL: RABBITMQ_URL is not set. Define it in the environment "
                     "or in ai-service/.env (see .env.example).")
        delays = os.getenv("RETRY_DELAYS_MS") or DEFAULT_RETRY_DELAYS_MS
        return cls(
            rabbitmq_url=url,
            storage_root=Path(os.getenv("STORAGE_ROOT") or DEFAULT_STORAGE_ROOT).resolve(),
            retry_delays_ms=tuple(int(delay) for delay in delays.split(",")),
        )
