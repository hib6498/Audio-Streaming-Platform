"""Is the worker alive? The worker has no HTTP port, so it writes a small file and the container's
health check (``python health.py``) reads it. Exit code 0 is healthy, 1 is not.

The file says when it was written and whether the worker was idle or busy. An idle worker beats
every 30 s from its I/O loop, so a file older than ``max_idle`` means the loop has stopped. A busy
worker is inside a job and cannot beat (the I/O loop is not running), so it gets ``max_busy``
instead, which must be longer than the longest transcode you accept.
"""
import json
import os
import sys
import time

DEFAULT_MAX_IDLE_SECONDS = 120
DEFAULT_MAX_BUSY_SECONDS = 3600


class Heartbeat:
    def __init__(self, path: str, clock=time.time):
        self.path = path
        self.clock = clock

    def beat(self, state: str = "idle") -> None:
        """Written to a temporary file first and renamed, so a reader never sees half a file.
        A failure to write is not the worker's failure: it is logged by the health check going
        unhealthy, not by stopping the work."""
        tmp = f"{self.path}.tmp"
        try:
            with open(tmp, "w") as f:
                json.dump({"time": self.clock(), "state": state}, f)
            os.replace(tmp, self.path)
        except OSError:
            pass


def check(path: str, *, now: float, max_idle: float, max_busy: float) -> tuple[bool, str]:
    try:
        with open(path) as f:
            beat = json.load(f)
        written, state = float(beat["time"]), str(beat["state"])
    except FileNotFoundError:
        return False, "no heartbeat yet"
    except (OSError, ValueError, KeyError, TypeError):
        return False, "unreadable heartbeat"
    age = now - written
    limit = max_busy if state == "busy" else max_idle
    if age > limit:
        return False, f"{state} and silent for {age:.0f}s (limit {limit:.0f}s)"
    return True, f"{state}, last beat {age:.0f}s ago"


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
