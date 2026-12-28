#!/usr/bin/env python3
"""Times the public read endpoints of a running audio service and counts the SQL statements each
request runs.

    python3 scripts/perf/measure.py

Needs the service on a seeded database with rate limiting switched off (rate-limit.enabled=false),
and PostgreSQL in the compose container. AUDIO_URL, PG_CONTAINER, PG_USER and SAMPLES
override the defaults.
"""
import json, logging, os, re, statistics, subprocess, sys, time, urllib.error, urllib.request, uuid

AUDIO = os.environ.get("AUDIO_URL", "http://localhost:8090/api/v1")
CONTAINER = os.environ.get("PG_CONTAINER", "postgres")
USER = os.environ.get("PG_USER", "guest")
SAMPLES = int(os.environ.get("SAMPLES", "100"))
WARMUP = 10
log = logging.getLogger("measure")
STATEMENT = re.compile(r"LOG:\s+(?:statement|execute [^:]*):\s+(select|with|insert|update|delete)\b", re.I)


def get(path):
    try:
        with urllib.request.urlopen(AUDIO + path, timeout=60) as response:
            return response.read()
    except urllib.error.HTTPError as error:
        sys.exit(f"STOPPED: {path} answered {error.code}: {error.read()[:300]!r}")


def timed(path):
    start = time.perf_counter()
    get(path)
    return (time.perf_counter() - start) * 1000


def timings(path):
    log.info("  warming up with %d requests", WARMUP)
    for number in range(1, WARMUP + 1):
        taken_ms = timed(path)
        if number == 1:
            log.info("  first request took %.0f ms", taken_ms)
    taken = []
    started = time.monotonic()
    for number in range(1, SAMPLES + 1):
        taken.append(timed(path))
        if number % 10 == 0 or number == SAMPLES:
            left = (time.monotonic() - started) / number * (SAMPLES - number)
            log.info("  %d/%d requests, median %.0f ms, about %.0f s left for this endpoint",
                     number, SAMPLES, statistics.median(taken), left)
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
    # stderr, so that redirecting the output keeps only the result table
    logging.basicConfig(format="%(asctime)s %(message)s", datefmt="%H:%M:%S", level=logging.INFO)
    started = time.monotonic()
    log.info("Looking for a READY track at %s", AUDIO)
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

    measured = {}
    for index, path in enumerate(paths, 1):
        log.info("Timing %d/%d: %s", index, len(paths), path)
        measured[path] = timings(path)

    counts = {}
    log.info("Turning on PostgreSQL statement logging")
    log_statements("SET log_statement = 'all'")
    try:
        for path in paths:
            log.info("Counting queries: %s", path)
            # the lowest of three, so that a background job does not inflate the count
            counts[path] = min(statements_for(path) for _ in range(3))
    finally:
        log.info("Turning statement logging off again")
        log_statements("RESET log_statement")
    log.info("Done in %.0f s", time.monotonic() - started)

    print(f"{'endpoint':40} {'p50 ms':>9} {'p95 ms':>9} {'queries':>8}")
    for path in paths:
        p50, p95 = measured[path]
        print(f"{path:40} {p50:9.1f} {p95:9.1f} {counts[path]:8}")


if __name__ == "__main__":
    main()
