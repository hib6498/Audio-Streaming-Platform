"""Unit tests for the transcoding worker (Phase 1 / Step 4).

Run from the transcoding/ directory:

    python -m unittest discover -s tests -v        (or:  uv run python -m unittest discover -s tests -v)
"""
import json
import os
import sys
import unittest
from unittest.mock import MagicMock, patch

# make `import worker` work no matter where the tests are started from
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import worker  # noqa: E402
from config import WorkerConfig  # noqa: E402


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
            channel, delivery(), None, body, config=make_config(), s3=s3 or MagicMock()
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
        s3 = MagicMock()

        self.run_message(self.job(outputKey="tracks/10/custom.ogg"), s3)

        self.assertEqual(self.SOURCE, s3.download_file.call_args.args[1])
        self.assertEqual("tracks/10/custom.ogg", s3.upload_file.call_args.args[2])
        s3.delete_object.assert_called_once_with(Bucket="music-store", Key=self.SOURCE)

    def test_failure_reports_failed_then_rejects_without_requeue(self):
        s3 = MagicMock()
        s3.download_file.side_effect = RuntimeError("boom")

        channel = self.run_message(self.job(), s3)

        self.assertEqual(
            [{"schemaVersion": 1, "trackId": 10, "status": "FAILED", "error": "boom"}],
            published_payloads(channel),
        )
        channel.basic_reject.assert_called_once_with(delivery_tag=7, requeue=False)
        channel.basic_ack.assert_not_called()

    def test_result_is_published_to_the_output_queue_via_the_default_exchange(self):
        s3 = MagicMock()
        s3.download_file.side_effect = RuntimeError("boom")

        channel = self.run_message(self.job(), s3)

        call = channel.basic_publish.call_args
        self.assertEqual("", call.kwargs["exchange"])
        self.assertEqual("track.transcode.complete", call.kwargs["routing_key"])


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
        s3 = s3 or MagicMock()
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
        s3 = MagicMock()
        s3.download_file.side_effect = RuntimeError("ffmpeg exited with status 1")

        channel = self.run_golden_job(golden("track-transcode-requested.v1.json"), s3)

        self.assertEqual(
            [golden("track-transcode-failed.v1.json")], published_payloads(channel)
        )

    def test_an_answer_names_no_java_class(self):
        s3 = MagicMock()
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
