"""Runs the handler against a real RabbitMQ. Only the OCR model is replaced."""
import json
import time

import pika
import pytest
from testcontainers.community.rabbitmq import RabbitMqContainer

from worker import topology
from worker.handler import OcrRequestHandler


@pytest.fixture(scope="module")
def broker():
    with RabbitMqContainer("rabbitmq:4-management-alpine") as container:
        yield container.get_connection_params()


@pytest.fixture
def channel(broker, config):
    with pika.BlockingConnection(broker) as connection:
        channel = connection.channel()
        channel.confirm_delivery()
        topology.declare(channel, config.retry_delays_ms)
        channel.queue_declare("results", durable=True)
        for event_type in ("DocumentOcrCompleted", "ProcessingFailed"):
            channel.queue_bind("results", topology.EXCHANGE, "kyc." + event_type)
        for queue in (topology.REQUEST_QUEUE, topology.DEAD_LETTER_QUEUE, "results"):
            channel.queue_purge(queue)
        yield channel


def send(channel, request):
    channel.basic_publish(topology.EXCHANGE, topology.REQUEST_ROUTING_KEY, json.dumps(request).encode(), mandatory=True)


def run_until_result(channel, handler):
    tag = channel.basic_consume(topology.REQUEST_QUEUE, handler)
    deadline = time.monotonic() + 20
    try:
        while time.monotonic() < deadline:
            channel.connection.process_data_events(time_limit=0.1)
            _, _, body = channel.basic_get("results", auto_ack=True)
            if body:
                return json.loads(body)
    finally:
        channel.basic_cancel(tag)
    pytest.fail("no result event")


def test_failure_is_retried_with_delay_then_succeeds(channel, config, stored_image, make_request, validate_event):
    calls = []

    def flaky(_image):
        calls.append(time.monotonic())
        if len(calls) < 3:
            raise RuntimeError("temporary")
        return [("10000000146", 0.9)]

    send(channel, make_request(stored_image))
    event = run_until_result(channel, OcrRequestHandler(config, flaky))

    validate_event(event)
    assert event["eventType"] == "DocumentOcrCompleted"
    assert calls[1] - calls[0] >= 0.2
    assert calls[2] - calls[1] >= 0.4


def test_exhausted_message_ends_in_dead_letter_queue(channel, config, stored_image, make_request, validate_event):
    def broken(_image):
        raise RuntimeError("always")

    request = make_request(stored_image)
    send(channel, request)
    event = run_until_result(channel, OcrRequestHandler(config, broken))

    validate_event(event)
    assert event["payload"]["reason"] == "RETRIES_EXHAUSTED"
    assert event["payload"]["attempts"] == 3
    _, _, dead = channel.basic_get(topology.DEAD_LETTER_QUEUE, auto_ack=True)
    assert json.loads(dead) == request


def test_message_that_keeps_crashing_the_worker_is_dead_lettered(broker, channel, config, stored_image, make_request):
    send(channel, make_request(stored_image))
    for _ in range(topology.DELIVERY_LIMIT + 1):
        # Closing the connection without an ack is what a crash looks like to the broker.
        with pika.BlockingConnection(broker) as connection:
            crashing = connection.channel()
            deadline = time.monotonic() + 5
            while time.monotonic() < deadline and not crashing.basic_get(topology.REQUEST_QUEUE)[0]:
                time.sleep(0.05)
    deadline = time.monotonic() + 5
    while time.monotonic() < deadline:
        if channel.basic_get(topology.DEAD_LETTER_QUEUE, auto_ack=True)[0]:
            return
        time.sleep(0.05)
    pytest.fail("message was not dead-lettered")
