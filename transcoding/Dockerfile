FROM python:3.12-slim-trixie

COPY --from=ghcr.io/astral-sh/uv:latest /uv /uvx /bin/

WORKDIR /app

# Install FFmpeg and FFprobe binaries
RUN apt-get update \
    && apt-get install -y --no-install-recommends ffmpeg \
    && rm -rf /var/lib/apt/lists/*

COPY . /app

ENV UV_NO_DEV=1

RUN uv sync --locked

# The worker has no HTTP port: it writes a heartbeat file and health.py reads it (see health.py).
# Python from the project's own environment, not `uv run`, so the check does not touch the network.
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD ["/app/.venv/bin/python", "health.py"]

CMD ["uv", "run", "worker.py"]