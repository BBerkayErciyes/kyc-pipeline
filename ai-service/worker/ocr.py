"""Reads a stored image and runs OCR on it."""
import io
from pathlib import Path
from typing import Callable

import numpy as np
from PIL import Image, ImageOps

# Takes an RGB image array and returns (text, confidence) pairs.
TextReader = Callable[[np.ndarray], list[tuple[str, float]]]


class PermanentError(Exception):
    """Retrying cannot help. The reason is one of the ProcessingFailed reasons."""

    def __init__(self, reason: str):
        super().__init__(reason)
        self.reason = reason


def load_image(storage_root: Path, storage_key: str) -> np.ndarray:
    path = (storage_root / storage_key).resolve()
    if path.parent != storage_root:
        raise PermanentError("FILE_NOT_FOUND")
    try:
        content = path.read_bytes()
    except FileNotFoundError as error:
        raise PermanentError("FILE_NOT_FOUND") from error
    try:
        with Image.open(io.BytesIO(content), formats=("JPEG", "PNG")) as image:
            return np.array(ImageOps.exif_transpose(image).convert("RGB"))
    except (OSError, SyntaxError, ValueError, Image.DecompressionBombError) as error:
        raise PermanentError("UNREADABLE_IMAGE") from error


def easyocr_reader() -> TextReader:
    import easyocr  # Slow to import and not needed by the tests.

    reader = easyocr.Reader(["tr", "en"], gpu=False)
    return lambda image: [(text, float(score)) for _, text, score in reader.readtext(image)]
