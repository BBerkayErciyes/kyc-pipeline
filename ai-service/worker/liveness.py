"""Heartbeat file for the container health check. Run as a module to check it."""
import os
import sys
import tempfile
import time
from pathlib import Path

HEARTBEAT_FILE = Path(os.getenv("HEARTBEAT_FILE") or Path(tempfile.gettempdir()) / "kyc-worker-heartbeat")
INTERVAL_S = 10
# OCR blocks the connection's thread, so a slow image delays the heartbeat.
MAX_AGE_S = 180


def keep_beating(connection) -> None:
    """Touch the file now and at every interval while the connection processes events."""
    HEARTBEAT_FILE.touch()
    connection.call_later(INTERVAL_S, lambda: keep_beating(connection))


def is_alive() -> bool:
    try:
        return time.time() - HEARTBEAT_FILE.stat().st_mtime < MAX_AGE_S
    except FileNotFoundError:
        return False


if __name__ == "__main__":
    sys.exit(0 if is_alive() else 1)
