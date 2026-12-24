import pika
import pytest

from worker.config import Config


def test_builds_url_from_parts(monkeypatch):
    monkeypatch.delenv("RABBITMQ_URL", raising=False)
    for part, value in (("HOST", "rabbitmq"), ("USER", "kyc"), ("PASSWORD", "p@ss/w:rd")):
        monkeypatch.setenv("RABBITMQ_" + part, value)
    params = pika.URLParameters(Config.from_env().rabbitmq_url)
    assert (params.host, params.port, params.virtual_host) == ("rabbitmq", 5672, "/")
    assert (params.credentials.username, params.credentials.password) == ("kyc", "p@ss/w:rd")


def test_missing_url_stops_the_worker(monkeypatch):
    monkeypatch.delenv("RABBITMQ_URL", raising=False)
    with pytest.raises(SystemExit, match="RABBITMQ_URL is not set"):
        Config.from_env()


def test_reads_environment(monkeypatch, tmp_path):
    monkeypatch.setenv("RABBITMQ_URL", "amqp://localhost")
    monkeypatch.setenv("STORAGE_ROOT", str(tmp_path))
    monkeypatch.setenv("RETRY_DELAYS_MS", "10,20")
    assert Config.from_env() == Config("amqp://localhost", tmp_path.resolve(), (10, 20))
