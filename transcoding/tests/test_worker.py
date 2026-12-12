"""Unit tests for the transcoding worker (Phase 1 / Step 4).

Run from the transcoding/ directory:

    python -m unittest discover -s tests -v        (or:  uv run python -m unittest discover -s tests -v)
"""
import json
import logging
import os
import sys
import unittest
from unittest.mock import MagicMock, patch

import pika.exceptions
from botocore.exceptions import ClientError

# make `import worker` work no matter where the tests are started from
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import worker  # noqa: E402
import config  # noqa: E402
from config import WorkerConfig, correlation_id  # noqa: E402


def make_config() -> WorkerConfig:
    return WorkerConfig(
        rabbitmq_url="amqp://guest:guest@localhost:5672/",
        s3_endpoint="http://localhost:3900",
        s3_access_key="key",
        s3_secret_key="secret",
        s3_region="garage",
        bucket="music-store",
        input_queue="track.transcode",
        output_queue="track.transcode.complete",
        prefetch_count=1,
        max_reconnect_attempts=10,
        reconnect_delay_seconds=5,
    )


def not_found() -> ClientError:
    return ClientError({"Error": {"Code": "404", "Message": "Not Found"}}, "HeadObject")


def new_storage():
    """Storage where the result is not there yet: the usual case for a job."""
    s3 = MagicMock()
    s3.head_object.side_effect = not_found()
    return s3


def delivery(tag: int = 7):
    method = MagicMock()
    method.delivery_tag = tag
    return method


def published_payloads(channel) -> list[dict]:
    return [json.loads(c.kwargs["body"]) for c in channel.basic_publish.call_args_list]


class AttachToQueuesTest(unittest.TestCase):
    """audio_service owns the topology: the worker may look at queues but never declare them."""

    def test_only_checks_that_queues_exist(self):
        channel = MagicMock()

        worker.attach_to_queues(channel, make_config())

        calls = channel.queue_declare.call_args_list
        self.assertEqual(2, len(calls))
        for call in calls:
            self.assertIs(True, call.kwargs.get("passive"), "queue_declare must be passive")
        self.assertEqual(
            {"track.transcode", "track.transcode.complete"},
            {call.kwargs["queue"] for call in calls},
        )

    def test_never_declares_a_dead_letter_queue(self):
        channel = MagicMock()

        worker.attach_to_queues(channel, make_config())

        declared = [call.kwargs["queue"] for call in channel.queue_declare.call_args_list]
        self.assertFalse([q for q in declared if q.endswith((".dead", ".dlq"))])


class CloseQuietlyTest(unittest.TestCase):
    def test_closes_an_open_connection(self):
        connection = MagicMock(is_open=True)
        worker._close_quietly(connection)
        connection.close.assert_called_once()

    def test_ignores_none(self):
        worker._close_quietly(None)  # must not raise

    def test_does_not_close_an_already_closed_connection(self):
        connection = MagicMock(is_open=False)
        worker._close_quietly(connection)
        connection.close.assert_not_called()

    def test_swallows_errors_while_closing(self):
        connection = MagicMock(is_open=True)
        connection.close.side_effect = RuntimeError("already broken")
        worker._close_quietly(connection)  # must not raise


class ValidateMessageTest(unittest.TestCase):
    def test_returns_track_id_and_both_keys_as_strings(self):
        self.assertEqual(
            ("10", "uploads/10/source", "tracks/10/audio.ogg"),
            worker.validate_message(
                {"trackId": 10, "s3Key": "uploads/10/source", "outputKey": "tracks/10/audio.ogg"}
            ),
        )

    def test_missing_output_key_is_invalid(self):
        with self.assertRaises(ValueError):
            worker.validate_message({"trackId": 10, "s3Key": "uploads/10/source"})

    def test_missing_source_key_is_invalid(self):
        with self.assertRaises(ValueError):
            worker.validate_message({"trackId": 10, "outputKey": "tracks/10/audio.ogg"})

    def test_output_key_equal_to_source_key_is_invalid(self):
        # the worker deletes the source after uploading: equal keys would delete the result
        with self.assertRaises(ValueError):
            worker.validate_message({"trackId": 10, "s3Key": "same", "outputKey": "same"})


class ProcessMessageTest(unittest.TestCase):
    """Characterization of how each outcome is acknowledged.

    basic_reject(requeue=False) is what routes a message to the dead-letter queue (D-012), so
    these outcomes are the contract between the worker and the broker topology.
    """

    SOURCE = "uploads/10/source"
    OUTPUT = "tracks/10/audio.ogg"

    def job(self, **overrides) -> bytes:
        message = {"trackId": 10, "s3Key": self.SOURCE, "outputKey": self.OUTPUT}
        message.update(overrides)
        return json.dumps(message).encode()

    def run_message(self, body: bytes, s3=None):
        channel = MagicMock()
        worker.process_message(
            channel, delivery(), None, body, config=make_config(), s3=s3 or new_storage()
        )
        return channel

    def test_malformed_json_is_rejected_without_requeue(self):
        channel = self.run_message(b"{not json")

        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_ack.assert_not_called()
        channel.basic_publish.assert_not_called()

    def test_message_without_track_id_is_rejected_without_requeue(self):
        channel = self.run_message(json.dumps({"s3Key": self.SOURCE, "outputKey": self.OUTPUT}).encode())

        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_publish.assert_not_called()

    def test_message_without_output_key_is_rejected_without_requeue(self):
        channel = self.run_message(json.dumps({"trackId": 10, "s3Key": self.SOURCE}).encode())

        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_publish.assert_not_called()

    @patch("worker.transcode")
    @patch("worker.should_transcode", return_value=True)
    @patch("worker.probe_audio", return_value={"codec": "mp3"})
    def test_success_publishes_result_and_acks(self, _probe, _should, _transcode):
        channel = self.run_message(self.job())

        self.assertEqual(
            [{"schemaVersion": 1, "trackId": 10, "s3Key": self.OUTPUT, "status": "SUCCESS"}],
            published_payloads(channel),
        )
        channel.basic_ack.assert_called_once_with(delivery_tag=7)
        channel.basic_reject.assert_not_called()

    @patch("worker.transcode")
    @patch("worker.should_transcode", return_value=True)
    @patch("worker.probe_audio", return_value={"codec": "mp3"})
    def test_uses_the_keys_from_the_message(self, _probe, _should, _transcode):
        s3 = new_storage()

        self.run_message(self.job(outputKey="tracks/10/custom.ogg"), s3)

        self.assertEqual(self.SOURCE, s3.download_file.call_args.args[1])
        self.assertEqual("tracks/10/custom.ogg", s3.upload_file.call_args.args[2])
        s3.delete_object.assert_called_once_with(Bucket="music-store", Key=self.SOURCE)

    def test_failure_reports_failed_then_rejects_without_requeue(self):
        s3 = new_storage()
        s3.download_file.side_effect = RuntimeError("boom")

        channel = self.run_message(self.job(), s3)

        self.assertEqual(
            [{"schemaVersion": 1, "trackId": 10, "status": "FAILED", "error": "boom"}],
            published_payloads(channel),
        )
        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_ack.assert_not_called()

    def test_result_is_published_to_the_output_queue_via_the_default_exchange(self):
        s3 = new_storage()
        s3.download_file.side_effect = RuntimeError("boom")

        channel = self.run_message(self.job(), s3)

        call = channel.basic_publish.call_args
        self.assertEqual("", call.kwargs["exchange"])
        self.assertEqual("track.transcode.complete", call.kwargs["routing_key"])


class RedeliveryTest(unittest.TestCase):
    """A job can arrive twice (the worker died before acknowledging it): the second time must end
    in the same state, and an answer that could not be sent must never become a FAILED answer."""

    SOURCE = "uploads/10/source"
    OUTPUT = "tracks/10/audio.ogg"
    JOB = json.dumps({"trackId": 10, "s3Key": SOURCE, "outputKey": OUTPUT}).encode()

    def run_job(self, s3, channel=None):
        channel = channel or MagicMock()
        worker.process_message(channel, delivery(), None, self.JOB, config=make_config(), s3=s3)
        return channel

    def stored_result(self):
        s3 = MagicMock()  # head_object succeeds: the result is already there
        return s3

    def test_a_job_whose_result_is_already_stored_is_answered_without_doing_the_work(self):
        s3 = self.stored_result()

        channel = self.run_job(s3)

        s3.download_file.assert_not_called()
        s3.upload_file.assert_not_called()
        self.assertEqual(
            [{"schemaVersion": 1, "trackId": 10, "s3Key": self.OUTPUT, "status": "SUCCESS"}],
            published_payloads(channel),
        )
        channel.basic_ack.assert_called_once_with(delivery_tag=7)

    def test_a_leftover_source_is_removed_when_the_result_is_already_stored(self):
        s3 = self.stored_result()

        self.run_job(s3)

        s3.delete_object.assert_called_once_with(Bucket="music-store", Key=self.SOURCE)

    def test_running_the_same_job_twice_gives_the_same_answer(self):
        with patch("worker.transcode"), patch("worker.should_transcode", return_value=True), patch(
            "worker.probe_audio", return_value={"codec": "mp3"}
        ):
            first = self.run_job(new_storage())
        second = self.run_job(self.stored_result())

        self.assertEqual(published_payloads(first), published_payloads(second))

    def test_a_source_that_cannot_be_deleted_does_not_turn_success_into_failure(self):
        s3 = new_storage()
        s3.delete_object.side_effect = RuntimeError("storage hiccup")

        with patch("worker.transcode"), patch("worker.should_transcode", return_value=True), patch(
            "worker.probe_audio", return_value={"codec": "mp3"}
        ):
            channel = self.run_job(s3)

        self.assertEqual("SUCCESS", published_payloads(channel)[0]["status"])
        channel.basic_ack.assert_called_once_with(delivery_tag=7)
        channel.basic_reject.assert_not_called()

    def test_an_error_other_than_not_found_while_checking_is_a_failure_to_report(self):
        s3 = MagicMock()
        s3.head_object.side_effect = ClientError(
            {"Error": {"Code": "500", "Message": "boom"}}, "HeadObject"
        )

        channel = self.run_job(s3)

        self.assertEqual("FAILED", published_payloads(channel)[0]["status"])
        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)

    @patch("worker.transcode")
    @patch("worker.should_transcode", return_value=True)
    @patch("worker.probe_audio", return_value={"codec": "mp3"})
    def test_an_answer_the_broker_does_not_accept_leaves_the_job_unacknowledged(
        self, _probe, _should, _transcode
    ):
        channel = MagicMock()
        channel.basic_publish.side_effect = pika.exceptions.NackError([])

        with self.assertRaises(pika.exceptions.NackError):
            self.run_job(new_storage(), channel)

        self.assertEqual(1, channel.basic_publish.call_count, "no FAILED answer for a good job")
        channel.basic_ack.assert_not_called()
        channel.basic_reject.assert_not_called()


class CorrelationIdTest(unittest.TestCase):
    """The id of the request that caused a job follows it through the worker and back."""

    JOB = json.dumps(
        {"trackId": 10, "s3Key": "uploads/10/source", "outputKey": "tracks/10/audio.ogg"}
    ).encode()

    def run_job(self, properties, s3=None):
        channel = MagicMock()
        worker.process_message(
            channel, delivery(), properties, self.JOB, config=make_config(), s3=s3 or new_storage()
        )
        return channel

    def sent_properties(self, channel):
        return channel.basic_publish.call_args.kwargs["properties"]

    @patch("worker._transcode_and_store")
    def test_the_answer_carries_the_id_of_the_job(self, _store):
        properties = MagicMock()
        properties.correlation_id = "req-123"

        channel = self.run_job(properties)

        self.assertEqual("req-123", self.sent_properties(channel).correlation_id)

    @patch("worker._transcode_and_store", side_effect=RuntimeError("boom"))
    def test_a_failure_answer_carries_it_too(self, _store):
        properties = MagicMock()
        properties.correlation_id = "req-456"

        channel = self.run_job(properties)

        self.assertEqual("FAILED", published_payloads(channel)[0]["status"])
        self.assertEqual("req-456", self.sent_properties(channel).correlation_id)

    @patch("worker._transcode_and_store")
    def test_a_job_without_an_id_is_answered_without_one(self, _store):
        self.assertIsNone(self.sent_properties(self.run_job(None)).correlation_id)

        properties = MagicMock()
        properties.correlation_id = None
        self.assertIsNone(self.sent_properties(self.run_job(properties)).correlation_id)

    def test_every_log_line_of_the_job_carries_the_id_and_it_is_forgotten_afterwards(self):
        seen = []

        def capture(*args, **kwargs):
            seen.append(correlation_id.get())

        properties = MagicMock()
        properties.correlation_id = "req-789"
        with patch("worker._transcode_and_store", side_effect=capture):
            self.run_job(properties)

        self.assertEqual(["req-789"], seen)
        self.assertEqual("-", correlation_id.get())

    def test_the_logging_filter_adds_the_id_to_the_record(self):
        record = logging.LogRecord("x", logging.INFO, "f", 1, "m", None, None)
        token = correlation_id.set("req-1")
        try:
            self.assertTrue(config._CorrelationFilter().filter(record))
        finally:
            correlation_id.reset(token)

        self.assertEqual("req-1", record.correlation_id)


class PrepareChannelTest(unittest.TestCase):
    def test_every_answer_is_confirmed_by_the_broker(self):
        channel = MagicMock()

        worker.prepare_channel(channel, make_config())

        channel.confirm_delivery.assert_called_once_with()
        channel.basic_qos.assert_called_once_with(prefetch_count=1)
        self.assertEqual(2, channel.queue_declare.call_count)


CONTRACTS = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..", "..", "contracts", "events"
)


def golden(name: str) -> dict:
    with open(os.path.join(CONTRACTS, name), encoding="utf-8") as f:
        return json.load(f)


class EventContractTest(unittest.TestCase):
    """The messages, checked against the golden examples in contracts/events.

    audio_service's tests read the same files, so a change here that it does not follow (or the
    other way round) fails a test, not production. Rules: contracts/events/README.md.
    """

    def run_golden_job(self, job: dict, s3=None):
        channel = MagicMock()
        method = MagicMock()
        method.delivery_tag = 7
        s3 = s3 or new_storage()
        worker.process_message(
            channel, method, MagicMock(), json.dumps(job).encode(), config=make_config(), s3=s3
        )
        return channel

    def test_the_golden_request_is_accepted(self):
        job = golden("track-transcode-requested.v1.json")

        self.assertEqual(
            ("42", "uploads/42/source", "tracks/42/audio.ogg"), worker.validate_message(job)
        )

    @patch("worker.transcode")
    @patch("worker.should_transcode", return_value=True)
    @patch("worker.probe_audio", return_value={"codec": "mp3"})
    def test_the_success_answer_is_exactly_the_golden_message(self, _probe, _should, _transcode):
        channel = self.run_golden_job(golden("track-transcode-requested.v1.json"))

        self.assertEqual(
            [golden("track-transcode-succeeded.v1.json")], published_payloads(channel)
        )

    def test_the_failure_answer_has_the_golden_shape(self):
        s3 = new_storage()
        s3.download_file.side_effect = RuntimeError("ffmpeg exited with status 1")

        channel = self.run_golden_job(golden("track-transcode-requested.v1.json"), s3)

        self.assertEqual(
            [golden("track-transcode-failed.v1.json")], published_payloads(channel)
        )

    def test_an_answer_names_no_java_class(self):
        s3 = new_storage()
        s3.download_file.side_effect = RuntimeError("boom")

        channel = self.run_golden_job(golden("track-transcode-requested.v1.json"), s3)

        properties = channel.basic_publish.call_args.kwargs["properties"]
        self.assertFalse(properties.headers)

    def test_a_job_without_a_version_is_version_one(self):
        job = golden("track-transcode-requested.v1.json")
        del job["schemaVersion"]

        self.assertEqual(3, len(worker.validate_message(job)))

    def test_unknown_fields_in_a_job_are_ignored(self):
        job = golden("track-transcode-requested.v1.json")
        job["somethingNew"] = True

        self.assertEqual(3, len(worker.validate_message(job)))

    def test_a_job_from_a_newer_schema_is_rejected_not_guessed_at(self):
        job = golden("track-transcode-requested.v1.json")
        job["schemaVersion"] = 2

        channel = self.run_golden_job(job)

        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_publish.assert_not_called()


if __name__ == "__main__":
    unittest.main()
