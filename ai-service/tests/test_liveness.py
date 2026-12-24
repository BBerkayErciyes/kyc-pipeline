import os
import time
from unittest.mock import Mock

from worker import liveness


def test_heartbeat_keeps_the_worker_alive_until_it_gets_old(monkeypatch, tmp_path):
    heartbeat = tmp_path / "heartbeat"
    monkeypatch.setattr(liveness, "HEARTBEAT_FILE", heartbeat)
    assert not liveness.is_alive()

    connection = Mock()
    liveness.keep_beating(connection)
    assert liveness.is_alive()

    old = time.time() - liveness.MAX_AGE_S - 1
    os.utime(heartbeat, (old, old))
    assert not liveness.is_alive()

    # The scheduled callback beats again and schedules the next one.
    connection.call_later.call_args.args[1]()
    assert liveness.is_alive()
    assert connection.call_later.call_count == 2
