import pytest

from worker.extraction import extract, find_document_number, has_valid_checksum

# A widely used dummy number that satisfies the checksum.
SYNTHETIC_ID = "10000000146"


def test_extracts_labelled_fields():
    result = extract([
        ("T.C. Kimlik No / TR Identity No", 0.9), (SYNTHETIC_ID, 1.0),
        ("Doğum Tarihi / Date of Birth", 0.8), ("31.01.1990", 0.9),
        ("Son Geçerlilik / Valid Until", 0.9), ("31.01.2030", 0.9),
    ])
    assert result == {
        "fields": {"documentNumber": SYNTHETIC_ID, "dateOfBirth": "1990-01-31", "expiryDate": "2030-01-31"},
        "confidence": 0.9,
        "textBlockCount": 6,
    }


def test_no_text():
    assert extract([]) == {
        "fields": {"documentNumber": None, "dateOfBirth": None, "expiryDate": None},
        "confidence": 0.0,
        "textBlockCount": 0,
    }


def test_unlabelled_or_impossible_dates_are_ignored():
    fields = extract([("01.01.2020 Valid Until 45.13.2030", 0.9)])["fields"]
    assert fields["expiryDate"] is None
    assert fields["dateOfBirth"] is None


def test_prefers_number_with_valid_checksum():
    assert find_document_number(f"12345678901 {SYNTHETIC_ID}") == SYNTHETIC_ID
    assert find_document_number("12345678901") == "12345678901"
    assert find_document_number("123456789012") is None


@pytest.mark.parametrize("number, valid", [
    (SYNTHETIC_ID, True), ("10000000147", False), ("10000000156", False), ("00000000000", False)])
def test_checksum(number, valid):
    assert has_valid_checksum(number) is valid
