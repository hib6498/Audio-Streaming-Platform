"""Is the worker alive? The worker has no HTTP port, so it writes a small file and the container's
health check (``python health.py``) reads it. Exit code 0 is healthy, 1 is not.

The file says when it was written, whether the worker is idle or busy, and since when it has been
busy. Jobs run on a thread of their own, so the connection thread beats every 30 s whether or not a
job is running: a file older than ``max_idle`` means that thread has stopped. A job that runs for
longer than ``max_busy`` (set it above the longest transcode you accept) is taken for a stuck one.
"""
import json
import os
import sys
import time

DEFAULT_MAX_IDLE_SECONDS = 90
DEFAULT_MAX_BUSY_SECONDS = 3600


class Heartbeat:
    """The worker's pulse. Written every 30 s by the connection thread and whenever a job starts or
    ends. It says when it was written, whether the worker is idle or busy, and since when it has
    been busy."""

    def __init__(self, path: str, clock=time.time):
        self.path = path
        self.clock = clock
        self._state = "idle"
        self._busy_since = None

    def beat(self, state: str | None = None) -> None:
        """Without a state, repeats the current one. Written to a temporary file first and renamed,
        so a reader never sees half a file. A failure to write is not the worker's failure: the
        health check goes unhealthy, the work goes on."""
        now = self.clock()
        if state is not None and state != self._state:
            self._state = state
            self._busy_since = now if state == "busy" else None
        tmp = f"{self.path}.tmp"
        try:
            with open(tmp, "w") as f:
                json.dump({"time": now, "state": self._state, "busy_since": self._busy_since}, f)
            os.replace(tmp, self.path)
        except OSError:
            pass


def check(path: str, *, now: float, max_idle: float, max_busy: float) -> tuple[bool, str]:
    try:
        with open(path) as f:
            beat = json.load(f)
        written, state = float(beat["time"]), str(beat["state"])
        busy_since = beat.get("busy_since")
        busy_since = float(busy_since) if busy_since is not None else None
    except FileNotFoundError:
        return False, "no heartbeat yet"
    except (OSError, ValueError, KeyError, TypeError):
        return False, "unreadable heartbeat"
    silent = now - written
    if silent > max_idle:
        return False, f"{state} and silent for {silent:.0f}s (limit {max_idle:.0f}s)"
    if state == "busy" and busy_since is not None and now - busy_since > max_busy:
        return False, f"one job has been running for {now - busy_since:.0f}s (limit {max_busy:.0f}s)"
    return True, f"{state}, last beat {silent:.0f}s ago"


def main() -> int:
    path = os.getenv("HEARTBEAT_FILE", "/tmp/transcoder-heartbeat")
    healthy, why = check(
        path,
        now=time.time(),
        max_idle=float(os.getenv("HEALTH_MAX_IDLE_SECONDS", DEFAULT_MAX_IDLE_SECONDS)),
        max_busy=float(os.getenv("HEALTH_MAX_BUSY_SECONDS", DEFAULT_MAX_BUSY_SECONDS)),
    )
    print(("healthy: " if healthy else "UNHEALTHY: ") + why)
    return 0 if healthy else 1


if __name__ == "__main__":
    sys.exit(main())
