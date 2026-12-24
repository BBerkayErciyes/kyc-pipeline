import json
import uuid
from pathlib import Path

import jsonschema
import pytest
from PIL import Image

from worker.config import Config

SCHEMA = Path(__file__).resolve().parents[2] / "contracts" / "events.v1.schema.json"


@pytest.fixture(scope="session")
def validate_event():
    validator = jsonschema.Draft202012Validator(
        json.loads(SCHEMA.read_text(encoding="utf-8")), format_checker=jsonschema.FormatChecker())
    return validator.validate


@pytest.fixture
def config(tmp_path):
    return Config(rabbitmq_url="amqp://unused", storage_root=tmp_path.resolve(), retry_delays_ms=(200, 400))


@pytest.fixture
def stored_image(config):
    key = f"{uuid.uuid4()}.png"
    Image.new("RGB", (20, 10)).save(config.storage_root / key)
    return key


@pytest.fixture
def make_request(validate_event):
    def make(storage_key):
        document_id = str(uuid.uuid4())
        event = {
            "eventId": str(uuid.uuid4()),
            "eventType": "DocumentOcrRequested",
            "eventVersion": 1,
            "occurredAt": "2026-01-01T12:00:00Z",
            "correlationId": str(uuid.uuid4()),
            "caseId": document_id,
            "payload": {"documentId": document_id, "storageKey": storage_key, "documentType": "ID_CARD"},
        }
        validate_event(event)
        return event
    return make
