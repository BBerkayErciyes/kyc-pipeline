"""Handles OCR request messages: success, retry with delay, or dead-letter."""
import json
import logging
from collections import OrderedDict

import pika

from worker import topology
from worker.config import Config
from worker.events import InvalidEvent, OcrRequest, parse_ocr_request, reply
from worker.extraction import extract
from worker.ocr import PermanentError, TextReader, load_image

log = logging.getLogger(__name__)

ATTEMPT_HEADER = "x-attempt"
REMEMBERED_EVENTS = 10_000


class OcrRequestHandler:
    """Pika callback. A message is acked only after its outcome was confirmed by the broker.

    A publish error is not caught here. The connection then closes and the broker
    redelivers the message.
    """

    def __init__(self, config: Config, read_text: TextReader):
        self._config = config
        self._read_text = read_text
        # Best effort: saves OCR work for duplicates. Correctness comes from the
        # deterministic eventId and the consumer of the result.
        self._handled: OrderedDict = OrderedDict()

    def __call__(self, channel, method, properties, body: bytes) -> None:
        attempt = int((properties.headers or {}).get(ATTEMPT_HEADER, 1))
        try:
            request = parse_ocr_request(body)
        except InvalidEvent as error:
            log.error("Dead-lettering invalid message: %s", error)
            self._send(channel, "", topology.DEAD_LETTER_QUEUE, body, attempt)
        else:
            self._handle(channel, request, body, attempt)
        channel.basic_ack(method.delivery_tag)

    def _handle(self, channel, request: OcrRequest, body: bytes, attempt: int) -> None:
        context = f"document={request.document_id} correlationId={request.correlation_id} attempt={attempt}"
        if request.event_id in self._handled:
            log.info("Skipping duplicate request, %s", context)
            return
        try:
            image = load_image(self._config.storage_root, request.storage_key)
            result = extract(self._read_text(image))
        except PermanentError as error:
            log.error("Permanent failure %s, %s", error.reason, context)
            self._fail(channel, request, body, attempt, error.reason)
        except Exception:
            log.exception("Processing failed, %s", context)
            delays = self._config.retry_delays_ms
            if attempt <= len(delays):
                self._send(channel, "", topology.retry_queue(delays[attempt - 1]), body, attempt + 1)
                return
            self._fail(channel, request, body, attempt, "RETRIES_EXHAUSTED")
        else:
            self._publish(channel, reply(request, "DocumentOcrCompleted", result))
            log.info("OCR completed, %s", context)
        self._remember(request)

    def _fail(self, channel, request: OcrRequest, body: bytes, attempt: int, reason: str) -> None:
        self._send(channel, "", topology.DEAD_LETTER_QUEUE, body, attempt)
        self._publish(channel, reply(request, "ProcessingFailed",
                                     {"step": "OCR", "reason": reason, "attempts": attempt}))

    def _publish(self, channel, event: dict) -> None:
        self._send(channel, topology.EXCHANGE, "kyc." + event["eventType"], json.dumps(event).encode(), 1)

    @staticmethod
    def _send(channel, exchange: str, routing_key: str, body: bytes, attempt: int) -> None:
        # With confirms on, this raises if the broker rejects or cannot route the message.
        channel.basic_publish(exchange, routing_key, body, mandatory=True, properties=pika.BasicProperties(
            content_type="application/json",
            delivery_mode=pika.DeliveryMode.Persistent,
            headers={ATTEMPT_HEADER: attempt},
        ))

    def _remember(self, request: OcrRequest) -> None:
        self._handled[request.event_id] = None
        if len(self._handled) > REMEMBERED_EVENTS:
            self._handled.popitem(last=False)
