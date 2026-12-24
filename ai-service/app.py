"""Entry point of the OCR worker."""
import logging
import time

import pika
from dotenv import load_dotenv
from pika.exceptions import AMQPError

from worker import liveness, topology
from worker.config import Config
from worker.handler import OcrRequestHandler
from worker.ocr import easyocr_reader

RECONNECT_DELAY_S = 5
# OCR blocks the connection's thread, so heartbeats must allow for a slow image.
HEARTBEAT_S = 600

log = logging.getLogger("worker")


def consume(config: Config, handler: OcrRequestHandler) -> None:
    """Consume until the connection is lost."""
    params = pika.URLParameters(config.rabbitmq_url)
    params.heartbeat = HEARTBEAT_S
    with pika.BlockingConnection(params) as connection:
        channel = connection.channel()
        channel.confirm_delivery()
        topology.declare(channel, config.retry_delays_ms)
        channel.basic_qos(prefetch_count=1)
        channel.basic_consume(topology.REQUEST_QUEUE, handler)
        liveness.keep_beating(connection)
        log.info("Waiting for OCR requests")
        channel.start_consuming()


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    logging.getLogger("pika").setLevel(logging.WARNING)
    load_dotenv()
    config = Config.from_env()
    log.info("Loading OCR model")
    handler = OcrRequestHandler(config, easyocr_reader())
    while True:
        try:
            consume(config, handler)
        except (AMQPError, OSError) as error:
            log.warning("Broker connection lost (%s), reconnecting in %s s", type(error).__name__, RECONNECT_DELAY_S)
            time.sleep(RECONNECT_DELAY_S)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
