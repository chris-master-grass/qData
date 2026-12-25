"""Exercise path ownership and merge checks with the current project as the base."""
import json
import os
import sys
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest

from check import check, git


class ScopeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.src = Path.cwd()
        cls.temp = TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        subprocess.run(['git','clone','--quiet','--shared','--no-checkout','.',cls.temp.name],check=True)
        os.chdir(cls.temp.name)
        cls.addClassCleanup(os.chdir,cls.src)
        git('config','user.name','CI')
        git('config','user.email','ci@example.invalid')
        cls.base = git('rev-parse','HEAD')

    def revision(self, path, contents='test', mode='100644'):
        git('read-tree', self.base)
        blob = subprocess.check_output(['git','hash-object','-w','--stdin'],input=contents,text=True).strip()
        git('update-index','--add','--cacheinfo',mode,blob,path)
        return git('commit-tree',git('write-tree'),'-p',self.base,'-m','scope test')

    def test_ownership(self):
        for role, path in enumerate(['qa/ci/guard.py','qa/dashboard/test.mjs','qa/metadata/probe.py',
                'qa/data-quality/test.sql','qdata-ui/src/views/ds/api/edit/index.vue',
                'qa/ai/probe.py','qa/asset-security/test.sql']):
            with self.subTest(path=path):
                head=self.revision(path)
                check(self.base,head,'D'+str(role),[])
                with self.assertRaisesRegex(ValueError,'belongs to'):
                    check(self.base,head,'D'+str((role+1)%7),[])

    def test_base_change_and_concurrent_pr(self):
        path='qdata-ui/src/views/sys/dashboard/metrics.js'
        head=self.revision(path)
        unrelated=self.revision('qa/ci/integration.py')
        check(unrelated,head,'D1',[])
        for base,others in [(self.revision(path,'other'),[]),(self.base,[self.revision(path.upper())])]:
            with self.assertRaisesRegex(ValueError,'Overlapping'):
                check(base,head,'D1',others)

    def test_pull_request_and_target_push(self):
        head=self.revision('qa/dashboard/test.mjs')
        git('remote','set-url','origin','.')
        git('update-ref','refs/pull/7/head',head)
        pr=dict(number=7,head=dict(sha=head),base=dict(ref='main',sha=self.base),labels=[dict(name='D1')])
        def invoke(number):
            Path('pulls.json').write_text(json.dumps([[pr]]))
            Path('output').write_text('')
            return subprocess.run([sys.executable,'-B',str(self.src/'qa/ci/pulls.py'),'pulls.json'],
                    text=True,capture_output=True,env=dict(os.environ,PR=str(number),TARGET='main',
                    HEAD_SHA=head,GITHUB_OUTPUT='output'))
        for number in [0,7]:
            run=invoke(number)
            self.assertEqual(run.returncode,0,run.stderr)
            expected=[dict(number=0)] if number else [dict(number=0),dict(number=7,sha=head)]
            self.assertEqual(json.loads(Path('output').read_text().split('=',1)[1]),expected)
        pr['labels'].append(dict(name='D2'))
        self.assertIn('exactly one',invoke(7).stderr)
        pr['base']['sha']=self.revision('qa/ci/other.py')
        self.assertIn('target changed',invoke(7).stderr)

    def test_symlinks_and_empty_changes(self):
        with self.assertRaisesRegex(ValueError,'mode'):
            check(self.base,self.revision('qa/dashboard/link','../ci','120000'),'D1',[])
        with self.assertRaisesRegex(ValueError,'Empty'):
            check(self.base,self.base,'D1',[])


if __name__=='__main__':
    unittest.main()
