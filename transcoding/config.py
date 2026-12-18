from dataclasses import dataclass
import os
import contextvars
import json
import logging
import sys
import time
import boto3
from botocore.config import Config
from dotenv import load_dotenv

load_dotenv()


@dataclass(frozen=True)
class WorkerConfig:
    rabbitmq_url: str
    s3_endpoint: str
    s3_access_key: str
    s3_secret_key: str
    s3_region: str
    bucket: str
    input_queue: str
    output_queue: str
    prefetch_count: int
    max_reconnect_attempts: int
    reconnect_delay_seconds: int
    # Where the worker says it is alive (see health.py); the container's health check reads it.
    heartbeat_file: str = "/tmp/transcoder-heartbeat"

    @staticmethod
    def from_env() -> "WorkerConfig":
        def require(key: str) -> str:
            value = os.getenv(key)
            if not value:
                raise EnvironmentError(f"Required environment variable missing: {key}")
            return value

        return WorkerConfig(
            rabbitmq_url=require("RABBITMQ_URL"),
            s3_endpoint=require("S3_ENDPOINT"),
            s3_access_key=require("S3_ACCESS_KEY"),
            s3_secret_key=require("S3_SECRET_KEY"),
            s3_region=require("S3_REGION"),
            bucket=require("S3_BUCKET"),
            input_queue=os.getenv("INPUT_QUEUE", "track.transcode"),
            output_queue=os.getenv("OUTPUT_QUEUE", "track.transcode.complete"),
            prefetch_count=int(os.getenv("PREFETCH_COUNT", "1")),
            max_reconnect_attempts=int(os.getenv("MAX_RECONNECT_ATTEMPTS", "10")),
            reconnect_delay_seconds=int(os.getenv("RECONNECT_DELAY_SECONDS", "5")),
            heartbeat_file=os.getenv("HEARTBEAT_FILE", "/tmp/transcoder-heartbeat"),
        )


# The id that ties this job to the request that started it (an AMQP property of the message, not
# part of the contract's body). Every log line written while a job is handled carries it.
correlation_id = contextvars.ContextVar("correlation_id", default="-")


class _CorrelationFilter(logging.Filter):
    def filter(self, record):
        record.correlation_id = correlation_id.get()
        return True


class JsonFormatter(logging.Formatter):
    """One JSON object per line, with the same field names the Java services use (ECS), so one
    log search works across all three programs: @timestamp, log.level, log.logger, message,
    correlationId, service.name, and error.stack_trace when there is an exception."""

    def __init__(self, service_name: str = "transcoder"):
        super().__init__()
        self.service_name = service_name

    def format(self, record: logging.LogRecord) -> str:
        entry = {
            "@timestamp": time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime(record.created))
            + f".{int(record.msecs):03d}Z",
            "log.level": record.levelname,
            "log.logger": record.name,
            "message": record.getMessage(),
            "correlationId": getattr(record, "correlation_id", "-"),
            "service.name": self.service_name,
        }
        if record.exc_info:
            entry["error.stack_trace"] = self.formatException(record.exc_info)
        return json.dumps(entry, ensure_ascii=False)


def build_formatter(log_format: str) -> logging.Formatter:
    if log_format.lower() == "json":
        return JsonFormatter()
    return logging.Formatter(
        fmt="%(asctime)s | %(levelname)-8s | %(correlation_id)s | %(name)s | %(message)s",
        datefmt="%Y-%m-%dT%H:%M:%S",
    )


def setup_logging():
    log_level = os.getenv("LOG_LEVEL", "INFO").upper()
    handler = logging.StreamHandler(sys.stdout)
    handler.addFilter(_CorrelationFilter())
    # LOG_FORMAT=json for a deployment that collects logs; the readable line is the default
    handler.setFormatter(build_formatter(os.getenv("LOG_FORMAT", "text")))
    logging.getLogger().setLevel(log_level)
    logging.getLogger().addHandler(handler)
    logging.getLogger("pika").setLevel(logging.WARNING)
    logging.getLogger("boto3").setLevel(logging.WARNING)
    logging.getLogger("botocore").setLevel(logging.WARNING)


def build_s3_client(config: WorkerConfig):
    return boto3.client(
        "s3",
        endpoint_url=config.s3_endpoint,
        aws_access_key_id=config.s3_access_key,
        aws_secret_access_key=config.s3_secret_key,
        region_name=config.s3_region,
        config=Config(
            signature_version="s3v4",
            retries={"max_attempts": 3, "mode": "adaptive"},  # built-in S3 retry
        ),
    )
