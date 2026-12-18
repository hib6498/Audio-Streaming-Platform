import json
import logging
import os
import tempfile
import threading
import time
from dataclasses import dataclass
import pika
import pika.exceptions
from botocore.exceptions import ClientError

from config import WorkerConfig, build_s3_client, correlation_id, setup_logging
from health import Heartbeat
from ffmpeg_utils import transcode, strip_metadata
from ffbprobe_utils import probe_audio, should_transcode

logger = logging.getLogger(__name__)

# The message contract (contracts/events/README.md). A job from a newer schema is rejected, never
# guessed at; every result carries the version it follows.
SCHEMA_VERSION = 1


def validate_message(message: dict) -> tuple[str, str, str]:
    # a job without a version is version 1
    version = message.get("schemaVersion", SCHEMA_VERSION)
    if isinstance(version, bool) or not isinstance(version, int) or version > SCHEMA_VERSION:
        raise ValueError(f"Invalid message, unsupported schemaVersion: {version!r}")

    track_id = message.get("trackId")
    s3_key = message.get("s3Key")
    output_key = message.get("outputKey")
    if not track_id or not s3_key or not output_key:
        raise ValueError(
            f"Invalid message, missing trackId, s3Key or outputKey: {message}"
        )
    if s3_key == output_key:
        # the source is deleted after the upload: equal keys would delete the result
        raise ValueError(f"Invalid message, s3Key equals outputKey: {message}")
    return str(track_id), str(s3_key), str(output_key)


@dataclass
class Outcome:
    """What to do with a job once the work is done: throw it away (it can never be valid), or send
    the answer and then acknowledge it (done) or reject it (failed)."""

    discard: bool = False
    result: dict | None = None
    failed: bool = False


def process_message(ch, method, properties, body, *, config: WorkerConfig, s3, heartbeat=None):
    """The whole job on the calling thread: work, then answer. Used where the caller is happy to
    block (tests, scripts). The worker itself uses consume_in_background."""
    cid = _correlation_id_of(properties)
    token = correlation_id.set(cid or "-")
    if heartbeat is not None:
        heartbeat.beat("busy")
    try:
        _finish(ch, method, _work(body, config=config, s3=s3), cid, config)
    finally:
        correlation_id.reset(token)
        if heartbeat is not None:
            heartbeat.beat("idle")


def consume_in_background(
    connection, ch, method, properties, body, *, config: WorkerConfig, s3, heartbeat=None
):
    """Does the work on a thread of its own, so the connection thread keeps answering the broker's
    heartbeats however long the transcode takes. The answer and the acknowledgement go back to the
    connection thread (a channel may only be used from the thread that owns the connection), where
    a failure to publish ends the connection exactly as it does in process_message: the job is
    then delivered again. Returns the thread."""
    cid = _correlation_id_of(properties)
    if heartbeat is not None:
        heartbeat.beat("busy")

    def finish_on_connection_thread(outcome):
        token = correlation_id.set(cid or "-")
        try:
            _finish(ch, method, outcome, cid, config)
        finally:
            correlation_id.reset(token)
            if heartbeat is not None:
                heartbeat.beat("idle")

    def run():
        token = correlation_id.set(cid or "-")
        try:
            outcome = _work(body, config=config, s3=s3)
        except BaseException:  # _work answers every error itself: this is a bug, not a bad job
            logger.error("The job crashed the worker thread", exc_info=True)
            outcome = Outcome(failed=True, result=None, discard=True)
        finally:
            correlation_id.reset(token)
        try:
            connection.add_callback_threadsafe(lambda: finish_on_connection_thread(outcome))
        except Exception as e:
            # the connection is gone: the broker delivers the job again, and the work is safe to repeat
            logger.warning("Connection lost before the job could be answered | error=%s", e)

    thread = threading.Thread(target=run, name="transcode", daemon=True)
    thread.start()
    return thread


def _correlation_id_of(properties):
    # The id of the request that caused this job travels in the message's properties; it goes into
    # every log line and back out on the answer.
    return getattr(properties, "correlation_id", None) if properties is not None else None


def _work(body, *, config: WorkerConfig, s3) -> Outcome:
    """Everything except talking to the broker."""
    try:
        message = json.loads(body)
    except json.JSONDecodeError as e:
        # malformed message: will never be valid
        logger.error("Malformed message, discarding | error=%s | body=%s", e, body)
        return Outcome(discard=True)

    try:
        track_id, s3_key, output_key = validate_message(message)
        # answered exactly as it came, so a JSON integer stays an integer
        answer_id = message["trackId"]
    except ValueError as e:
        logger.error("Invalid message, discarding | error=%s", e)
        return Outcome(discard=True)

    logger.info("Received transcode job | trackId=%s | s3Key=%s", track_id, s3_key)
    start = time.monotonic()

    try:
        if _output_exists(s3, config.bucket, output_key):
            # A redelivered job (the worker died after storing the result but before the answer
            # was acknowledged): the work is done. Doing it again would fail anyway, because the
            # source is deleted once the result is stored.
            logger.info("Result already stored, not transcoding again | trackId=%s", track_id)
            _delete_source_quietly(s3, config.bucket, s3_key, track_id)
        else:
            _transcode_and_store(s3, config, track_id, s3_key, output_key)
            logger.info(
                "Transcode complete | trackId=%s | duration=%.2fs",
                track_id,
                time.monotonic() - start,
            )
        return Outcome(
            result={
                "schemaVersion": SCHEMA_VERSION,
                "trackId": answer_id,
                "s3Key": output_key,
                "status": "SUCCESS",
            }
        )
    except Exception as e:
        logger.error(
            "Transcode failed | trackId=%s | duration=%.2fs | error=%s",
            track_id,
            time.monotonic() - start,
            e,
            exc_info=True,
        )
        return Outcome(
            failed=True,
            result={
                "schemaVersion": SCHEMA_VERSION,
                "trackId": answer_id,
                "status": "FAILED",
                "error": str(e),
            },
        )


def _finish(ch, method, outcome: Outcome, cid, config: WorkerConfig):
    """Answers and acknowledges. Not caught here: if the broker does not confirm the answer, the
    exception ends this connection, the job is never acknowledged, and the broker delivers it
    again. The job is safe to run again, so the answer is sent at least once."""
    if outcome.discard:
        ch.basic_reject(delivery_tag=method.delivery_tag, requeue=False)
        return

    _publish_result(ch, config.output_queue, outcome.result, cid)

    if outcome.failed:
        # reject (not nack) without requeue: broken files won't recover on retry; they go to the
        # dead letter queue for manual inspection
        ch.basic_reject(delivery_tag=method.delivery_tag, requeue=False)
    else:
        ch.basic_ack(delivery_tag=method.delivery_tag)


def _output_exists(s3, bucket: str, key: str) -> bool:
    try:
        s3.head_object(Bucket=bucket, Key=key)
        return True
    except ClientError as e:
        if e.response.get("Error", {}).get("Code") in ("404", "NoSuchKey", "NotFound"):
            return False
        raise


def _delete_source_quietly(s3, bucket: str, key: str, track_id: str):
    # The result is stored, so the job succeeded. A source that cannot be deleted now is a
    # leftover file, not a failed track.
    try:
        s3.delete_object(Bucket=bucket, Key=key)
    except Exception as e:
        logger.warning("Could not delete the source | trackId=%s | key=%s | error=%s", track_id, key, e)


def _transcode_and_store(s3, config: WorkerConfig, track_id: str, s3_key: str, output_key: str):
    with tempfile.NamedTemporaryFile(
        suffix=".original", delete=False
    ) as input_file, tempfile.NamedTemporaryFile(suffix=".ogg", delete=False) as output_file:
        input_path = input_file.name
        output_path = output_file.name

    try:
        logger.info("Downloading | trackId=%s | key=%s", track_id, s3_key)
        s3.download_file(config.bucket, s3_key, input_path)

        logger.info("Transcoding | trackId=%s", track_id)
        probe = probe_audio(input_path)

        if should_transcode(probe):
            transcode(input_path, output_path)
        else:
            strip_metadata(input_path, output_path, probe["codec"])

        logger.info("Uploading | trackId=%s | key=%s", track_id, output_key)
        s3.upload_file(
            output_path,
            config.bucket,
            output_key,
            ExtraArgs={"ContentType": "audio/ogg"},
        )
    finally:
        # always clean up temp files regardless of outcome
        for path in (input_path, output_path):
            try:
                os.unlink(path)
            except OSError:
                pass

    logger.info("Deleting original | trackId=%s | key=%s", track_id, s3_key)
    _delete_source_quietly(s3, config.bucket, s3_key, track_id)


def _publish_result(channel, queue: str, payload: dict, cid=None):
    channel.basic_publish(
        exchange="",
        routing_key=queue,
        body=json.dumps(payload),
        properties=pika.BasicProperties(
            delivery_mode=2,
            # No __TypeId__ header: the reader decides the type from the queue, and Java class
            # names are not part of the contract.
            content_type="application/json",
            correlation_id=cid,
        ),
    )

def attach_to_queues(channel, config: WorkerConfig):
    """Verify that the queues we use exist. We never declare them.

    audio_service (Java) owns the whole RabbitMQ topology ... A passive declare only checks
    existence, and makes the broker close the channel with a 404 when the queue is missing.
    """
    for queue in (config.input_queue, config.output_queue):
        channel.queue_declare(queue=queue, passive=True)


def prepare_channel(channel, config: WorkerConfig):
    """What every channel needs before it consumes."""
    # Every answer is confirmed by the broker: an answer that is not accepted raises, the job
    # stays unacknowledged, and it is delivered again.
    channel.confirm_delivery()
    attach_to_queues(channel, config)
    channel.basic_qos(prefetch_count=config.prefetch_count)


HEARTBEAT_INTERVAL_SECONDS = 30


def _keep_beating(connection, heartbeat: Heartbeat):
    """Writes the heartbeat now and every 30 s while the connection is being served. The timer
    runs inside the connection's I/O loop, so it stops when the loop stops: a worker whose
    connection thread is stuck goes quiet and its health check fails, busy or not."""

    def tick():
        heartbeat.beat()
        connection.call_later(HEARTBEAT_INTERVAL_SECONDS, tick)

    tick()


def _close_quietly(connection):
    try:
        if connection is not None and connection.is_open:
            connection.close()
    except Exception:
        pass


def main():
    setup_logging()

    config = WorkerConfig.from_env()
    s3 = build_s3_client(config)

    logger.info("Worker starting | queue=%s", config.input_queue)
    heartbeat = Heartbeat(config.heartbeat_file)

    while True:
        connection = None
        try:
            connection = pika.BlockingConnection(pika.URLParameters(config.rabbitmq_url))
            channel = connection.channel()
            prepare_channel(channel, config)
            channel.basic_consume(
                queue=config.input_queue,
                on_message_callback=lambda ch, method, props, body: consume_in_background(
                    connection, ch, method, props, body, config=config, s3=s3, heartbeat=heartbeat
                ),
            )
            _keep_beating(connection, heartbeat)

            logger.info("Worker ready | queue=%s", config.input_queue)
            channel.start_consuming()

        except pika.exceptions.ChannelClosedByBroker as e:
            if e.reply_code == 404:
                logger.warning("Queue not found. audio_service declares the queues: is it running? "
                               "Retrying | error=%s", e)
            else:
                logger.error("Channel closed by broker, reconnecting | error=%s", e)

        except pika.exceptions.AMQPChannelError as e:
            logger.error("Channel error, reconnecting | error=%s", e, exc_info=True)

        except pika.exceptions.AMQPConnectionError as e:
            logger.error("Connection lost, reconnecting | error=%s", e)

        except KeyboardInterrupt:
            logger.info("Shutting down")
            break

        finally:
            _close_quietly(connection)

        time.sleep(config.reconnect_delay_seconds)


if __name__ == "__main__":
    main()
