"""Offline guards for the local backup and recovery path."""
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase, main
from unittest.mock import Mock, patch

import project_data as data


class BackupTest(TestCase):
    def setUp(self):
        temp=TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder=Path(temp.name)
        for name in data.FILES:
            (self.folder/name).write_text('{}')
            (self.folder/name).chmod(0o600)
        manifest=self.folder/'manifest.json'
        manifest.write_text(json.dumps({name:data.sha(self.folder/name) for name in data.FILES}))
        manifest.chmod(0o600)

    def test_integrity(self):
        self.assertEqual(data.check(self.folder),{})
        (self.folder/'water.bin').write_bytes(b'changed')
        with self.assertRaisesRegex(RuntimeError,'integrity'):
            data.check(self.folder)

    def test_permissions_and_link(self):
        sql=self.folder/'project.sql'
        sql.chmod(0o640)
        with self.assertRaisesRegex(RuntimeError,'Unsafe'):
            data.check(self.folder)
        sql.unlink()
        sql.symlink_to(self.folder/'state.json')
        with self.assertRaisesRegex(RuntimeError,'Unsafe'):
            data.check(self.folder)

    def test_never_restore_over_project(self):
        with patch.object(data,'inside') as execute:
            for restore,cid in [(data.restore_mysql,data.MYSQL),(data.restore_mongo,data.MONGO)]:
                with self.assertRaises(RuntimeError):
                    restore(cid,self.folder)
            execute.assert_not_called()

    def test_require_empty_server(self):
        with patch.object(data,'client',return_value=Mock(return_value='1')), \
                patch.object(data,'mongo_counts',return_value={'reports':[2,1]}),patch.object(data,'inside') as execute:
            for restore in [data.restore_mysql,data.restore_mongo]:
                with self.assertRaises(RuntimeError):
                    restore('a'*64,self.folder)
            execute.assert_not_called()

    def test_verify_cannot_install_missing_views(self):
        sql=Mock(return_value='0')
        with self.assertRaisesRegex(RuntimeError,'quality views'):
            data.references(sql,install=False)
        self.assertTrue(all(call.args[0].startswith('SELECT') for call in sql.call_args_list))


if __name__=='__main__':
    main()
