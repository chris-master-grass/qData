"""Run the release digest checks in a temporary tree with deliberate drift."""
import os
from pathlib import Path
import shutil
import sys
import tempfile
import unittest

sys.path.insert(0,'qa/release')
from schema import check_files
from migrations import ROOT, STEPS


class MigrationTest(unittest.TestCase):
    def test_migration_and_rollback_drift(self):
        check_files()
        with tempfile.TemporaryDirectory() as directory:
            for path in [Path('dev/03-phase1.sql'),Path('qa/release/evidence/migrations.csv')]:
                (directory/path).parent.mkdir(parents=True,exist_ok=True)
                shutil.copy(path,directory/path)
            shutil.copytree(ROOT,Path(directory)/ROOT)
            previous = Path.cwd()
            try:
                os.chdir(directory)
                check_files()
                checks = [(Path('dev/03-phase1.sql'),'Dev SQL order drift')]
                for step in ('FIX_29','FIX_37','FIX_42','FIX_46','FIX_49'):
                    migration = STEPS[step]
                    checks.extend([(migration,'Migration changed'),
                                   (migration.parent/'rollback'/migration.name,'Rollback changed')])
                for path, message in checks:
                    with self.subTest(path=path):
                        original = path.read_bytes()
                        path.write_bytes(original+b'\nSOURCE unexpected.sql;\n')
                        with self.assertRaisesRegex(RuntimeError,message):
                            check_files()
                        path.write_bytes(original)
            finally:
                os.chdir(previous)


if __name__ == '__main__':
    unittest.main()
