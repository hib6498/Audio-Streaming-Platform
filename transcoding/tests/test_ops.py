"""Tests for the operability parts of the worker (Phase 11): JSON logs and the heartbeat.

    python -m unittest discover -s tests -v
"""
import json
import logging
import os
import sys
import tempfile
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

    def beat(self, state, at):
        Heartbeat(self.path, clock=lambda: at).beat(state)

    def test_no_file_means_not_healthy_yet(self):
        ok, why = check(self.path, now=1000, max_idle=120, max_busy=3600)

        self.assertFalse(ok)
        self.assertIn("no heartbeat", why)

    def test_a_recent_idle_beat_is_healthy(self):
        self.beat("idle", 1000)

        self.assertTrue(check(self.path, now=1100, max_idle=120, max_busy=3600)[0])

    def test_an_old_idle_beat_is_not(self):
        self.beat("idle", 1000)

        ok, why = check(self.path, now=1200, max_idle=120, max_busy=3600)

        self.assertFalse(ok)
        self.assertIn("idle", why)

    def test_a_worker_inside_a_long_job_is_allowed_to_be_quiet(self):
        self.beat("busy", 1000)

        self.assertTrue(check(self.path, now=1000 + 1800, max_idle=120, max_busy=3600)[0])

    def test_but_not_for_ever(self):
        self.beat("busy", 1000)

        self.assertFalse(check(self.path, now=1000 + 4000, max_idle=120, max_busy=3600)[0])

    def test_a_damaged_file_is_not_healthy_and_does_not_crash_the_check(self):
        with open(self.path, "w") as f:
            f.write("{not json")

        ok, why = check(self.path, now=1000, max_idle=120, max_busy=3600)

        self.assertFalse(ok)
        self.assertIn("unreadable", why)

    def test_an_unwritable_place_does_not_stop_the_worker(self):
        Heartbeat("/nonexistent-dir/beat").beat("idle")  # must not raise


class WorkerWritesTheHeartbeat(unittest.TestCase):
    def test_a_job_is_busy_while_it_runs_and_idle_afterwards(self):
        heartbeat = MagicMock()
        states = []
        heartbeat.beat.side_effect = states.append
        original = worker._process
        worker._process = lambda *a, **k: states.append("processing")
        try:
            worker.process_message(
                MagicMock(), MagicMock(), None, b"{}", config=MagicMock(), s3=MagicMock(),
                heartbeat=heartbeat,
            )
        finally:
            worker._process = original

        self.assertEqual(states, ["busy", "processing", "idle"])

    def test_an_exception_in_a_job_still_ends_busy(self):
        heartbeat = MagicMock()
        original = worker._process
        worker._process = MagicMock(side_effect=RuntimeError("x"))
        try:
            with self.assertRaises(RuntimeError):
                worker.process_message(
                    MagicMock(), MagicMock(), None, b"{}", config=MagicMock(), s3=MagicMock(),
                    heartbeat=heartbeat,
                )
        finally:
            worker._process = original

        self.assertEqual(heartbeat.beat.call_args_list[-1].args, ("idle",))

    def test_the_timer_beats_at_once_and_arms_the_next_beat(self):
        heartbeat = MagicMock()
        connection = MagicMock()

        worker._keep_beating(connection, heartbeat)

        heartbeat.beat.assert_called_once_with("idle")
        connection.call_later.assert_called_once()
        self.assertEqual(connection.call_later.call_args.args[0], worker.HEARTBEAT_INTERVAL_SECONDS)


if __name__ == "__main__":
    unittest.main()
