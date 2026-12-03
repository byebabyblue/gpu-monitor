import unittest
from types import SimpleNamespace
from unittest.mock import Mock
from gpu_dashboard_kyant import DataCollector, MonitorState, ServerInfo
from server_transfer import prepare_server_import

class ServerTransferTests(unittest.TestCase):
    def test_validate_before_apply_and_preserve_secret_fields(self):
        existing = [dict(name='node', host='host', port=22, user='root')]
        payload = {'servers': [dict(name='node', host='second', password='secret', passphrase='keypass'),
                               dict(name='copy', host='host', user='root', port=22)]}
        added, skipped = prepare_server_import(existing, payload)
        self.assertEqual(1, skipped)
        self.assertEqual('node (2)', added[0]['name'])
        self.assertEqual('secret', added[0]['password'])
        self.assertEqual('keypass', added[0]['passphrase'])
        self.assertEqual(1, len(existing))
        payload['servers'].append(dict(name='bad', host='third', port=70000))
        with self.assertRaises(ValueError): prepare_server_import(existing, payload)
        self.assertEqual(1, len(existing))

    def test_save_failure_never_starts_collectors_or_updates_memory(self):
        existing = []
        state = SimpleNamespace(_cfg={'servers': existing}, _save_config=Mock(return_value=False), _attach_server=Mock())
        with self.assertRaises(OSError):
            MonitorState._api_import_servers(state, {'servers':[dict(name='test',host='127.0.0.1', user='root')]})
        self.assertIs(existing, state._cfg['servers'])
        state._attach_server.assert_not_called()

    def test_successful_import_saves_once_and_repeated_import_is_noop(self):
        state = SimpleNamespace(_cfg={'servers': []}, _save_config=Mock(return_value=True), _attach_server=Mock())
        p = {'servers':[dict(name='test',host='127.0.0.1', user='root')]}
        self.assertEqual(1, MonitorState._api_import_servers(state, p)['added'])
        self.assertEqual(1, MonitorState._api_import_servers(state, p)['skipped'])
        state._save_config.assert_called_once()
        state._attach_server.assert_called_once()

    def test_start_time_and_long_command_survive_collection_and_api(self):
        command = 'python train.py --name "a b" ' + '--long-flag=value ' * 100
        ssh = Mock()
        ssh.exec.return_value = f'root 321 12.5 4.2 2-03:45:10 Wed Dec  2 10:20:30 2026 S {command}\nroot 322 0 0 00:10 Wed Dec  2 11:20:30 2026 T sleep 3600'
        collector = DataCollector(ssh)
        running, queued = collector._processes()
        self.assertEqual('2026-12-02 10:20:30', running[0]['started_at'])
        self.assertEqual(command, running[0]['cmd'])
        self.assertEqual('2026-12-02 11:20:30', queued[0]['started_at'])
        self.assertIn('LC_ALL=C', ssh.exec.call_args.args[0])
        info=ServerInfo('test');info.running_tasks=running
        data=MonitorState._server_to_dict(SimpleNamespace(_match_note=lambda _: ''), info)
        self.assertEqual(command,data['running_tasks'][0]['command'])
        self.assertEqual('2026-12-02 10:20:30',data['running_tasks'][0]['started_at'])

    def test_unencodable_text_and_network_key_are_rejected_before_save(self):
        for value in [dict(name="bad" + chr(0xd800), host="host"),
                      dict(name="bad", host="host", key="//server/share/key"),
                      dict(name="bad", host="host", key=chr(92)*2+"server/share/key")]:
            with self.assertRaises(ValueError): prepare_server_import([], {"servers":[value]})

    def test_any_save_exception_restores_in_memory_config(self):
        existing = []
        state = SimpleNamespace(_cfg={"servers":existing}, _save_config=Mock(side_effect=RuntimeError("fixture")), _attach_server=Mock())
        with self.assertRaises(RuntimeError):
            MonitorState._api_import_servers(state, {"servers":[dict(name="test",host="127.0.0.1")]})
        self.assertIs(existing, state._cfg["servers"])
        state._attach_server.assert_not_called()
