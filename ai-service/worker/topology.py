"""RabbitMQ names and declarations. Each consumer declares the queues it reads from."""
EXCHANGE = "kyc.events"
REQUEST_ROUTING_KEY = "kyc.DocumentOcrRequested"
REQUEST_QUEUE = "worker.DocumentOcrRequested"
DEAD_LETTER_QUEUE = REQUEST_QUEUE + ".dlq"
# Dead-letters a message that keeps crashing the worker before it can be handled.
DELIVERY_LIMIT = 5


def retry_queue(delay_ms: int) -> str:
    """One queue per delay. The delay is in the name, so changing it creates a new queue."""
    return f"{REQUEST_QUEUE}.retry.{delay_ms}"


def declare(channel, retry_delays_ms) -> None:
    channel.exchange_declare(EXCHANGE, exchange_type="topic", durable=True)
    channel.queue_declare(DEAD_LETTER_QUEUE, durable=True)
    for delay_ms in retry_delays_ms:
        channel.queue_declare(retry_queue(delay_ms), durable=True, arguments={
            "x-message-ttl": delay_ms,
            "x-dead-letter-exchange": "",
            "x-dead-letter-routing-key": REQUEST_QUEUE,
        })
    channel.queue_declare(REQUEST_QUEUE, durable=True, arguments={
        "x-queue-type": "quorum",
        "x-delivery-limit": DELIVERY_LIMIT,
        "x-dead-letter-exchange": "",
        "x-dead-letter-routing-key": DEAD_LETTER_QUEUE,
    })
    channel.queue_bind(REQUEST_QUEUE, EXCHANGE, REQUEST_ROUTING_KEY)
