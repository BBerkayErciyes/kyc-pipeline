"""Turns OCR text into document fields."""
import re
from datetime import date

DATE = r"(\d{2})[./-](\d{2})[./-](\d{4})"
# The label may be followed by other short values before its date.
MAX_LABEL_DISTANCE = 40
BIRTH_LABELS = r"(?:do[ğg]um\s*tarihi|date\s*of\s*birth)"
EXPIRY_LABELS = r"(?:son\s*ge[çc]erlilik|valid\s*until)"


def extract(blocks: list[tuple[str, float]]) -> dict:
    """Build the DocumentOcrCompleted payload from (text, confidence) pairs."""
    text = " ".join(block for block, _ in blocks)
    confidence = sum(score for _, score in blocks) / len(blocks) if blocks else 0.0
    return {
        "fields": {
            "documentNumber": find_document_number(text),
            "dateOfBirth": find_labelled_date(BIRTH_LABELS, text),
            "expiryDate": find_labelled_date(EXPIRY_LABELS, text),
        },
        "confidence": round(min(max(float(confidence), 0.0), 1.0), 4),
        "textBlockCount": len(blocks),
    }


def find_document_number(text: str) -> str | None:
    """Return the first 11-digit number, preferring one with a valid checksum."""
    candidates = re.findall(r"(?<!\d)[0-9]{11}(?!\d)", text)
    return next((c for c in candidates if has_valid_checksum(c)), candidates[0] if candidates else None)


def has_valid_checksum(number: str) -> bool:
    """Check digits of a Turkish national ID number."""
    d = [int(c) for c in number]
    return (d[0] != 0
            and (sum(d[0:9:2]) * 7 - sum(d[1:8:2])) % 10 == d[9]
            and sum(d[:10]) % 10 == d[10])


def find_labelled_date(labels: str, text: str) -> str | None:
    match = re.search(rf"{labels}.{{0,{MAX_LABEL_DISTANCE}}}?\b{DATE}\b", text, re.IGNORECASE)
    if not match:
        return None
    day, month, year = (int(part) for part in match.groups())
    try:
        return date(year, month, day).isoformat()
    except ValueError:
        return None
