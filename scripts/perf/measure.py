#!/usr/bin/env python3
"""Times the public read endpoints of a running audio service and counts the SQL statements each
request runs.

    python3 scripts/perf/measure.py

Needs the service on a seeded database, PostgreSQL in the compose container, and a search rate limit
high enough for a few hundred requests a minute. AUDIO_URL, PG_CONTAINER, PG_USER and SAMPLES
override the defaults.
"""
import json, os, re, statistics, subprocess, sys, time, urllib.error, urllib.request, uuid

AUDIO = os.environ.get("AUDIO_URL", "http://localhost:8090/api/v1")
CONTAINER = os.environ.get("PG_CONTAINER", "postgres")
USER = os.environ.get("PG_USER", "guest")
SAMPLES = int(os.environ.get("SAMPLES", "100"))
WARMUP = 10
STATEMENT = re.compile(r"LOG:\s+(?:statement|execute [^:]*):\s+(select|with|insert|update|delete)\b", re.I)


def get(path):
    try:
        with urllib.request.urlopen(AUDIO + path, timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        sys.exit(f"STOPPED: {path} answered {error.code}: {error.read()[:300]!r}")


def timings(path):
    for _ in range(WARMUP):
        get(path)
    taken = []
    for _ in range(SAMPLES):
        start = time.perf_counter()
        get(path)
        taken.append((time.perf_counter() - start) * 1000)
    cuts = statistics.quantiles(taken, n=20)
    return statistics.median(taken), cuts[18]


def psql(sql):
    subprocess.run(["docker", "exec", CONTAINER, "psql", "-U", USER, "-d", "postgres", "-qc", sql],
                   check=True, capture_output=True)


def log_statements(setting):
    psql(f"ALTER SYSTEM {setting}")
    psql("SELECT pg_reload_conf()")
    time.sleep(1)


def statements_for(path):
    start, end = f"start-{uuid.uuid4().hex}", f"end-{uuid.uuid4().hex}"
    psql(f"SELECT '{start}'")
    get(path)
    psql(f"SELECT '{end}'")
    time.sleep(0.5)
    logs = subprocess.run(["docker", "logs", "--since", "2m", CONTAINER],
                          check=True, capture_output=True, text=True)
    lines = (logs.stdout + logs.stderr).splitlines()
    first = next(i for i, line in enumerate(lines) if start in line)
    last = next(i for i, line in enumerate(lines) if end in line)
    # the outbox relay polls in the background and is not part of the request
    return sum(1 for line in lines[first + 1:last]
               if STATEMENT.search(line) and "outbox" not in line.lower())


def main():
    tracks = json.loads(get("/tracks?size=1"))["items"]
    if not tracks:
        sys.exit("STOPPED: there are no READY tracks. Is the service on the seeded database?")
    paths = [
        "/search/tracks?q=track",
        "/search/suggest?q=track",
        "/artists",
        "/tracks",
        f"/tracks/{tracks[0]['trackId']}/stream-url",
    ]

    measured = {path: timings(path) for path in paths}

    counts = {}
    log_statements("SET log_statement = 'all'")
    try:
        for path in paths:
            # the lowest of three, so that a background job does not inflate the count
            counts[path] = min(statements_for(path) for _ in range(3))
    finally:
        log_statements("RESET log_statement")

    print(f"{'endpoint':40} {'p50 ms':>9} {'p95 ms':>9} {'queries':>8}")
    for path in paths:
        p50, p95 = measured[path]
        print(f"{path:40} {p50:9.1f} {p95:9.1f} {counts[path]:8}")


if __name__ == "__main__":
    main()
