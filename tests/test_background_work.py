import json
import threading
import time
import unittest
from types import SimpleNamespace
from unittest.mock import Mock, patch

from gpu_dashboard_kyant import DataCollector, MonitorState, MonitorThread, ServerInfo
from gpu_history import append_sample
from network_probe import NetworkProbeCache


class BackgroundWorkTest(unittest.TestCase):
    def test_published_history_survives_new_samples_compaction_and_expiry(self):
        original = ServerInfo("node")
        visible, missing, demo = [], [], []
        original.gpu_history = [visible, demo]
        original._gpu_history_by_index = {2: visible, 3: missing}
        original.running_tasks = [{"cmd": "first"}]
        original._prev_gpu_active[2] = True
        for series in [visible, missing, demo]:
            for ts in range(0, 3600, 3):
                append_sample(series, ts, ts % 100, ts % 73)
        before = json.dumps([visible, missing, demo])
        worker = original.copy_for_update()
        self.assertIs(worker.gpu_history[0], worker._gpu_history_by_index[2])
        self.assertIsNot(worker.gpu_history[0], visible)
        self.assertIs(worker.gpu_history[0][0], visible[0])
        worker.running_tasks[0]["cmd"] = "second"
        worker._prev_gpu_active.clear()
        for series in [*worker.gpu_history, worker._gpu_history_by_index[3]]:
            for ts in (3630, 21720, 90000):
                append_sample(series, ts, 70, 60)
        self.assertEqual(before, json.dumps([visible, missing, demo]))
        self.assertEqual("first", original.running_tasks[0]["cmd"])
        self.assertTrue(original._prev_gpu_active[2])

    def test_one_day_aggregate_is_computed_once_and_can_be_omitted(self):
        info = ServerInfo("node")
        info.gpu_history = [[{"t": 1, "v": 2}]]
        with patch("gpu_dashboard_kyant.history_points", return_value=[{"value": 2}]) as aggregate:
            full = MonitorState._history_to_dict(info)["series"][0]
            aggregate.assert_called_once_with(info.gpu_history[0], 1440)
            self.assertEqual(full["points"], full["daily_points"])
            compact = MonitorState._history_to_dict(info, include_daily=False)["series"][0]
            self.assertNotIn("daily_points", compact)
            self.assertEqual(full["points"], compact["points"])

    def test_long_idle_sleep_waits_for_notifications_and_stop(self):
        monitor = MonitorThread({"name": "fixture"})
        monitor.collector = Mock()
        monitor.info.connected = True
        monitor.info.network_checked_at = time.time()
        entered = threading.Event()
        wait = monitor._wake.wait

        def record(timeout):
            self.assertGreater(timeout, 59)
            entered.set()
            return wait(timeout)

        with patch.object(monitor._wake, "wait", side_effect=record) as waiting:
            worker = threading.Thread(target=monitor._sleep, args=(60,), daemon=True)
            worker.start()
            try:
                self.assertTrue(entered.wait(2))
            finally:
                monitor.stop()
                worker.join(2)
            self.assertFalse(worker.is_alive())
            self.assertEqual(1, waiting.call_count)
            monitor.collector._refresh_network.assert_called_once()

    def test_manual_probe_publishes_to_sleeping_aliases_without_a_gpu_poll(self):
        with patch("gpu_dashboard_kyant.NETWORK_PROBES", NetworkProbeCache()) as cache:
            monitors = [MonitorThread({"name": name}) for name in ("one", "two")]
            initial = time.time() - 30
            published = [threading.Event(), threading.Event()]
            workers = []
            identity = SimpleNamespace(host="fixture.test")
            key, host = cache.identity(identity)
            with cache._lock:
                cache._entries[key] = ([], initial, "")
            try:
                for monitor, event in zip(monitors, published):
                    ssh = Mock(host=host)
                    ssh.probe_connection.return_value.exec.return_value = 'baidu\t1\t200 0.01'
                    monitor.collector = DataCollector(ssh, wake_event=monitor._wake)
                    monitor.info.connected = True
                    monitor.info.network_checked_at = initial
                    monitor._emit_snapshot = Mock(side_effect=event.set)
                    worker = threading.Thread(target=monitor._sleep, args=(3600,), daemon=True)
                    workers.append(worker)
                    worker.start()
                monitors[0].collector.request_network_refresh()
                for monitor, worker, event in zip(monitors, workers, published):
                    self.assertTrue(event.wait(3))
                    self.assertGreater(monitor.info.network_checked_at, initial)
                    self.assertTrue(worker.is_alive())
                    monitor.collector.ssh.exec.assert_not_called()
                monitors[0].collector.ssh.probe_connection.assert_called_once()
                monitors[1].collector.ssh.probe_connection.assert_not_called()
            finally:
                for monitor in monitors:
                    monitor.stop()
                for worker in workers:
                    worker.join(2)
            self.assertNotIn(key, cache._listeners)

    def test_reconnect_interrupts_retry_backoff(self):
        monitor = MonitorThread({"name": "fixture"})
        entered = threading.Event()
        wait = monitor._wake.wait

        def record(timeout):
            entered.set()
            return wait(timeout)

        with patch.object(monitor._wake, "wait", side_effect=record):
            worker = threading.Thread(target=monitor._sleep, args=(60,), daemon=True)
            worker.start()
            self.assertTrue(entered.wait(2))
            monitor.reconnect()
            worker.join(2)
            self.assertFalse(worker.is_alive())
