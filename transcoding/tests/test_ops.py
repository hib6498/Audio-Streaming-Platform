"""Tests for the operability parts of the worker: JSON logs and the heartbeat.

    python -m unittest discover -s tests -v
"""
import json
import logging
import os
import sys
import tempfile
import threading
import unittest
from unittest.mock import MagicMock

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import config  # noqa: E402
import health  # noqa: E402
import worker  # noqa: E402
from config import JsonFormatter, build_formatter, correlation_id  # noqa: E402
from health import Heartbeat, check  # noqa: E402


def record(message="hello %s", args=("world",), level=logging.INFO, exc_info=None):
    r = logging.LogRecord("worker", level, __file__, 1, message, args, exc_info)
    r.correlation_id = correlation_id.get()
    return r


class JsonLogs(unittest.TestCase):
    def test_a_line_is_one_json_object_with_the_ecs_field_names(self):
        entry = json.loads(JsonFormatter().format(record()))

        self.assertEqual(entry["message"], "hello world")
        self.assertEqual(entry["log.level"], "INFO")
        self.assertEqual(entry["log.logger"], "worker")
        self.assertEqual(entry["service.name"], "transcoder")
        self.assertTrue(entry["@timestamp"].endswith("Z"))

    def test_the_correlation_id_of_the_job_is_in_the_line(self):
        token = correlation_id.set("req-42")
        try:
            entry = json.loads(JsonFormatter().format(record()))
        finally:
            correlation_id.reset(token)

        self.assertEqual(entry["correlationId"], "req-42")

    def test_an_exception_becomes_a_field_not_extra_lines(self):
        try:
            raise ValueError("boom")
        except ValueError:
            line = JsonFormatter().format(record(exc_info=sys.exc_info()))

        self.assertNotIn("\n", line)
        self.assertIn("ValueError: boom", json.loads(line)["error.stack_trace"])

    def test_a_message_with_quotes_and_newlines_stays_one_valid_line(self):
        line = JsonFormatter().format(record(message='bad "input"\nsecond line', args=()))

        self.assertNotIn("\n", line)
        self.assertEqual(json.loads(line)["message"], 'bad "input"\nsecond line')

    def test_the_format_is_chosen_by_name_and_text_is_the_default(self):
        self.assertIsInstance(build_formatter("json"), JsonFormatter)
        self.assertIsInstance(build_formatter("JSON"), JsonFormatter)
        self.assertNotIsInstance(build_formatter("text"), JsonFormatter)
        self.assertNotIsInstance(build_formatter("anything else"), JsonFormatter)


class HeartbeatFile(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.path = os.path.join(self.dir.name, "beat")
        self.addCleanup(self.dir.cleanup)
        self.now = 1000.0
        self.heartbeat = Heartbeat(self.path, clock=lambda: self.now)

    def verdict(self, at, max_idle=90, max_busy=3600):
        return check(self.path, now=at, max_idle=max_idle, max_busy=max_busy)

    def test_no_file_means_not_healthy_yet(self):
        ok, why = self.verdict(1000)

        self.assertFalse(ok)
        self.assertIn("no heartbeat", why)

    def test_a_recent_beat_is_healthy(self):
        self.heartbeat.beat("idle")

        self.assertTrue(self.verdict(1060)[0])

    def test_a_silent_connection_thread_is_unhealthy_whatever_the_state(self):
        self.heartbeat.beat("idle")
        self.assertFalse(self.verdict(1100)[0])

        self.heartbeat.beat("busy")
        self.assertFalse(self.verdict(1100)[0])

    def test_a_worker_inside_a_long_job_is_healthy_as_long_as_it_keeps_beating(self):
        self.heartbeat.beat("busy")
        self.now = 1000 + 1800
        self.heartbeat.beat()  # the timer: same state, new time

        self.assertTrue(self.verdict(1000 + 1810)[0])

    def test_but_a_job_that_never_ends_is_taken_for_stuck(self):
        self.heartbeat.beat("busy")
        self.now = 1000 + 4000
        self.heartbeat.beat()

        ok, why = self.verdict(1000 + 4010)

        self.assertFalse(ok)
        self.assertIn("one job has been running", why)

    def test_the_timer_keeps_the_state_the_jobs_set(self):
        self.heartbeat.beat("busy")
        self.now = 1030
        self.heartbeat.beat()

        with open(self.path) as f:
            beat = json.load(f)
        self.assertEqual(beat["state"], "busy")
        self.assertEqual(beat["busy_since"], 1000)

    def test_finishing_a_job_clears_the_busy_time(self):
        self.heartbeat.beat("busy")
        self.now = 1010
        self.heartbeat.beat("idle")

        with open(self.path) as f:
            beat = json.load(f)
        self.assertEqual((beat["state"], beat["busy_since"]), ("idle", None))

    def test_a_damaged_file_is_not_healthy_and_does_not_crash_the_check(self):
        with open(self.path, "w") as f:
            f.write("{not json")

        ok, why = self.verdict(1000)

        self.assertFalse(ok)
        self.assertIn("unreadable", why)

    def test_an_unwritable_place_does_not_stop_the_worker(self):
        Heartbeat("/nonexistent-dir/beat").beat("idle")  # must not raise


JOB = json.dumps({"trackId": 7, "s3Key": "uploads/7", "outputKey": "streams/7"}).encode()


class FakeConnection:
    """Keeps what a worker thread hands to the connection thread, so a test can run it itself."""

    def __init__(self, open_=True):
        self.callbacks = []
        self.open_ = open_

    def add_callback_threadsafe(self, callback):
        if not self.open_:
            raise RuntimeError("connection closed")
        self.callbacks.append(callback)

    def run_callbacks(self):
        callbacks, self.callbacks = self.callbacks, []
        for callback in callbacks:
            callback()


def fake_config():
    config = MagicMock()
    config.bucket = "music-store"
    config.output_queue = "track.transcode.complete"
    return config


class WorkRunsOnAThread(unittest.TestCase):
    def setUp(self):
        self.ch = MagicMock()
        self.method = MagicMock(delivery_tag=5)
        self.connection = FakeConnection()
        self.events = []
        self._work = worker._work

    def tearDown(self):
        worker._work = self._work

    def start(self, body=JOB, heartbeat=None):
        return worker.consume_in_background(
            self.connection, self.ch, self.method, None, body,
            config=fake_config(), s3=MagicMock(), heartbeat=heartbeat,
        )

    def test_the_channel_is_not_touched_until_the_connection_thread_runs_the_answer(self):
        worker._work = lambda body, **kw: worker.Outcome(result={"status": "SUCCESS"})

        self.start().join(5)

        self.ch.basic_publish.assert_not_called()
        self.ch.basic_ack.assert_not_called()
        self.connection.run_callbacks()
        self.ch.basic_publish.assert_called_once()
        self.ch.basic_ack.assert_called_once_with(delivery_tag=5)

    def test_the_work_does_not_run_on_the_calling_thread(self):
        seen = []
        worker._work = lambda body, **kw: (seen.append(threading.current_thread()), worker.Outcome(discard=True))[1]

        self.start().join(5)

        self.assertNotEqual(seen[0], threading.current_thread())

    def test_a_failed_job_is_answered_then_rejected_without_requeue(self):
        worker._work = lambda body, **kw: worker.Outcome(failed=True, result={"status": "FAILED"})

        self.start().join(5)
        self.connection.run_callbacks()

        self.ch.basic_publish.assert_called_once()
        self.ch.basic_reject.assert_called_once_with(delivery_tag=5, requeue=False)
        self.ch.basic_ack.assert_not_called()

    def test_a_job_that_can_never_be_valid_is_rejected_without_an_answer(self):
        self.start(body=b"{not json").join(5)
        self.connection.run_callbacks()

        self.ch.basic_publish.assert_not_called()
        self.ch.basic_reject.assert_called_once_with(delivery_tag=5, requeue=False)

    def test_a_crash_in_the_work_does_not_leave_the_job_hanging(self):
        def boom(body, **kw):
            raise RuntimeError("bug")

        worker._work = boom

        self.start().join(5)
        self.connection.run_callbacks()

        self.ch.basic_reject.assert_called_once_with(delivery_tag=5, requeue=False)

    def test_a_connection_that_is_gone_is_not_an_error_the_job_will_be_delivered_again(self):
        worker._work = lambda body, **kw: worker.Outcome(result={"status": "SUCCESS"})
        self.connection.open_ = False

        self.start().join(5)  # must not raise

        self.ch.basic_ack.assert_not_called()

    def test_the_heartbeat_says_busy_from_the_start_and_idle_after_the_answer(self):
        heartbeat = MagicMock()
        worker._work = lambda body, **kw: worker.Outcome(result={"status": "SUCCESS"})

        self.start(heartbeat=heartbeat).join(5)
        self.assertEqual(heartbeat.beat.call_args_list[-1].args, ("busy",))
        self.connection.run_callbacks()

        self.assertEqual(heartbeat.beat.call_args_list[-1].args, ("idle",))

    def test_the_connection_thread_is_free_while_the_job_runs(self):
        release = threading.Event()
        worker._work = lambda body, **kw: (release.wait(5), worker.Outcome(discard=True))[1]

        thread = self.start()

        self.assertTrue(thread.is_alive())  # start() returned while the work is still going
        release.set()
        thread.join(5)


class WorkerWritesTheHeartbeat(unittest.TestCase):
    def test_a_job_is_busy_while_it_runs_and_idle_afterwards(self):
        heartbeat = MagicMock()
        states = []
        heartbeat.beat.side_effect = lambda state=None: states.append(state)
        originals = worker._work, worker._finish
        worker._work = lambda body, **kw: (states.append("working"), worker.Outcome(discard=True))[1]
        worker._finish = lambda *a, **k: states.append("answering")
        try:
            worker.process_message(
                MagicMock(), MagicMock(), None, b"{}", config=MagicMock(), s3=MagicMock(),
                heartbeat=heartbeat,
            )
        finally:
            worker._work, worker._finish = originals

        self.assertEqual(states, ["busy", "working", "answering", "idle"])

    def test_the_timer_beats_at_once_and_arms_the_next_beat(self):
        heartbeat = MagicMock()
        connection = MagicMock()

        worker._keep_beating(connection, heartbeat)

        heartbeat.beat.assert_called_once_with()
        connection.call_later.assert_called_once()
        self.assertEqual(connection.call_later.call_args.args[0], worker.HEARTBEAT_INTERVAL_SECONDS)


if __name__ == "__main__":
    unittest.main()
