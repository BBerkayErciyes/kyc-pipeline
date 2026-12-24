import json
from types import SimpleNamespace

import numpy as np
import pika
import pytest

from worker import topology
from worker.handler import OcrRequestHandler


class FakeChannel:
    def __init__(self, fail_publish=False):
        self.published = []
        self.acked = []
        self.fail_publish = fail_publish

    def basic_publish(self, exchange, routing_key, body, properties, mandatory):
        assert mandatory
        if self.fail_publish:
            raise pika.exceptions.UnroutableError([])
        self.published.append((exchange, routing_key, json.loads(body), properties.headers["x-attempt"]))

    def basic_ack(self, tag):
        self.acked.append(tag)


def deliver(handler, channel, event, attempt=None):
    body = event if isinstance(event, bytes) else json.dumps(event).encode()
    headers = {"x-attempt": attempt} if attempt else None
    handler(channel, SimpleNamespace(delivery_tag=7), pika.BasicProperties(headers=headers), body)


def reads(image):
    assert isinstance(image, np.ndarray) and image.shape == (10, 20, 3)
    return [("10000000146", 0.95)]


def breaks(_image):
    raise RuntimeError("out of memory")


def test_success_publishes_valid_result(config, stored_image, make_request, validate_event):
    channel, request = FakeChannel(), make_request(stored_image)
    deliver(OcrRequestHandler(config, reads), channel, request)

    [(exchange, routing_key, event, _)] = channel.published
    assert (exchange, routing_key) == ("kyc.events", "kyc.DocumentOcrCompleted")
    validate_event(event)
    assert event["correlationId"] == request["correlationId"]
    assert event["payload"]["fields"]["documentNumber"] == "10000000146"
    assert channel.acked == [7]


def test_reprocessing_gives_the_same_event_id(config, stored_image, make_request):
    channel, request = FakeChannel(), make_request(stored_image)
    # Two handlers stand for a worker restart between deliveries.
    deliver(OcrRequestHandler(config, reads), channel, request)
    deliver(OcrRequestHandler(config, reads), channel, request)
    assert channel.published[0][2]["eventId"] == channel.published[1][2]["eventId"]


def test_duplicate_is_acked_without_work(config, stored_image, make_request):
    channel, handler, request = FakeChannel(), OcrRequestHandler(config, reads), make_request(stored_image)
    deliver(handler, channel, request)
    deliver(handler, channel, request)
    assert len(channel.published) == 1
    assert channel.acked == [7, 7]


def test_transient_error_uses_next_retry_queue(config, stored_image, make_request):
    channel, handler, request = FakeChannel(), OcrRequestHandler(config, breaks), make_request(stored_image)
    deliver(handler, channel, request)
    deliver(handler, channel, request, attempt=2)
    assert channel.published == [
        ("", topology.retry_queue(200), request, 2),
        ("", topology.retry_queue(400), request, 3),
    ]


def test_exhausted_retries_dead_letter_and_report(config, stored_image, make_request, validate_event):
    channel, request = FakeChannel(), make_request(stored_image)
    deliver(OcrRequestHandler(config, breaks), channel, request, attempt=3)

    dead, failed = channel.published
    assert dead[1:3] == (topology.DEAD_LETTER_QUEUE, request)
    validate_event(failed[2])
    assert failed[1] == "kyc.ProcessingFailed"
    assert failed[2]["payload"]["reason"] == "RETRIES_EXHAUSTED"
    assert failed[2]["payload"]["attempts"] == 3


@pytest.mark.parametrize("key, reason", [
    ("missing.png", "FILE_NOT_FOUND"), ("../secret.png", "FILE_NOT_FOUND"), ("broken.png", "UNREADABLE_IMAGE")])
def test_permanent_errors_are_not_retried(config, stored_image, make_request, validate_event, key, reason):
    (config.storage_root / "broken.png").write_bytes(b"\x89PNG\r\n\x1a\nbroken")
    (config.storage_root.parent / "secret.png").write_bytes(b"x")
    request = make_request(stored_image)
    request["payload"]["storageKey"] = key
    channel = FakeChannel()
    deliver(OcrRequestHandler(config, reads), channel, request)

    assert [p[1] for p in channel.published] == [topology.DEAD_LETTER_QUEUE, "kyc.ProcessingFailed"]
    validate_event(channel.published[1][2])
    assert channel.published[1][2]["payload"]["reason"] == reason


@pytest.mark.parametrize("change", [{"eventVersion": 2}, {"eventType": "Other"}, {"eventId": "x"}, {"payload": None}])
def test_invalid_event_is_dead_lettered(config, stored_image, make_request, change):
    channel = FakeChannel()
    deliver(OcrRequestHandler(config, reads), channel, make_request(stored_image) | change)
    assert [p[1] for p in channel.published] == [topology.DEAD_LETTER_QUEUE]
    assert channel.acked == [7]


def test_failed_publish_is_not_acked(config, stored_image, make_request):
    channel = FakeChannel(fail_publish=True)
    with pytest.raises(pika.exceptions.UnroutableError):
        deliver(OcrRequestHandler(config, reads), channel, make_request(stored_image))
    assert channel.acked == []
