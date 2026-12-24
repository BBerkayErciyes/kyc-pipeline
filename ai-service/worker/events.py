"""Event envelope, as defined in contracts/events.v1.schema.json."""
import json
import uuid
from dataclasses import dataclass
from datetime import datetime, timezone

SUPPORTED_VERSION = 1


class InvalidEvent(Exception):
    """The message can never be processed, no matter how often it is retried."""


@dataclass(frozen=True)
class OcrRequest:
    event_id: uuid.UUID
    correlation_id: str
    case_id: str
    document_id: str
    storage_key: str


def parse_ocr_request(body: bytes) -> OcrRequest:
    try:
        event = json.loads(body)
        if event["eventType"] != "DocumentOcrRequested":
            raise InvalidEvent(f"unexpected eventType {event['eventType']!r}")
        if event["eventVersion"] != SUPPORTED_VERSION:
            raise InvalidEvent(f"unsupported eventVersion {event['eventVersion']!r}")
        payload = event["payload"]
        return OcrRequest(
            event_id=uuid.UUID(event["eventId"]),
            correlation_id=str(uuid.UUID(event["correlationId"])),
            case_id=str(uuid.UUID(event["caseId"])),
            document_id=str(uuid.UUID(payload["documentId"])),
            storage_key=str(payload["storageKey"]),
        )
    except (ValueError, KeyError, TypeError, AttributeError) as error:
        raise InvalidEvent(f"malformed event: {type(error).__name__}") from error


def reply(request: OcrRequest, event_type: str, payload: dict) -> dict:
    """Build an event caused by the request.

    The eventId is derived from the request, so processing the same request twice
    gives the same eventId and the consumer can drop the duplicate.
    """
    return {
        "eventId": str(uuid.uuid5(request.event_id, event_type)),
        "eventType": event_type,
        "eventVersion": SUPPORTED_VERSION,
        "occurredAt": datetime.now(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z"),
        "correlationId": request.correlation_id,
        "caseId": request.case_id,
        "payload": {"documentId": request.document_id, **payload},
    }
