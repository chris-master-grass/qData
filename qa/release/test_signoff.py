"""Negative and positive controls for the evidence checker. All records stay in temporary directories."""
import csv
from hashlib import sha256
import json
import os
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest import TestCase, main
from unittest.mock import patch
from final_checks import approved_model
from signoff import BASE, check, fields, init


class SignoffTest(TestCase):
    def setUp(self):
        tmp=TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder=Path(tmp.name)/'packet'
        self.sha='a'*40
        self.env='unit-test'
        init(self.folder,self.sha,self.env)

    def update(self,name,change):
        path=self.folder/name
        with path.open(encoding='utf-8-sig',newline='') as f: rows=list(csv.DictReader(f))
        change(rows)
        with path.open('w',encoding='utf-8-sig',newline='') as f:
            writer=csv.DictWriter(f,fieldnames=rows[0].keys())
            writer.writeheader()
            writer.writerows(rows)

    def issues(self): return check(self.folder,self.sha,self.env)

    def complete(self):
        artifact=self.folder/'test.txt'
        artifact.write_bytes(b'unit test only')
        def fill(rows):
            for row in rows:
                decision='维持限制' if '绑定ID' in row else '同意发布' if row['检查项']=='D0-决策' else '通过'
                row.update(结论=decision,审核人='unit-test',时间='2021-01-01T00:00:00Z',单号='unit-0',
                           证据文件=artifact.name,证据SHA256=sha256(artifact.read_bytes()).hexdigest())
        for name in ('验收.csv','分级.csv'): self.update(name,fill)
        self.assertEqual(self.issues(),[])

    def test_no_approval(self):
        self.assertEqual(len(self.issues()),23)

    def test_wrong_candidate_or_environment(self):
        self.complete()
        self.assertTrue(check(self.folder,'b'*40,self.env))
        self.assertTrue(check(self.folder,self.sha,'other'))

    def test_binding_inventory(self):
        current=json.loads((BASE/'p4/catalog.json').read_text())
        for original,row in zip(current['bindings'],fields(),strict=True):
            self.assertEqual((original['id'],original['assetId'],original['assetcolumnId'],
                original['assetcolumnName'],original['dataCategoryId'],bool(original['validFlag'])),
                (int(row['绑定ID']),int(row['资产ID']),int(row['字段ID']),row['字段'],int(row['原分类ID']),row['原状态']=='启用'))

    def test_duplicates(self):
        self.complete()
        self.update('分级.csv',lambda rows:rows[0].update(rows[1]))
        self.assertTrue(self.issues())

    def test_edited_evidence(self):
        self.complete()
        (self.folder/'test.txt').write_bytes(b'changed')
        self.assertTrue(self.issues())

    def test_scope_drift(self):
        self.complete()
        self.update('分级.csv',lambda rows:rows[0].update(字段='changed'))
        self.assertTrue(self.issues())

    def test_placeholder_identity_and_late_review(self):
        self.complete()
        self.update('验收.csv',lambda rows:rows[0].update(审核人='SIM-D0-LEAD'))
        self.assertTrue(self.issues())
        self.complete()
        self.update('分级.csv',lambda rows:rows[1].update(时间='2021-02-01T00:00:00Z'))
        self.assertTrue(self.issues())

    def test_endpoint_preflight(self):
        key=self.folder/'key'
        key.write_text('unit-only')
        with patch.dict(os.environ,{'QA_APPROVED_MODEL_NAME':'unit','QA_APPROVED_KEY_FILE':str(key)}):
            for url in ('','http://example.org','https://127.0.0.1','https://localhost:443',
                        'https://example.org:bad','https://example.org:0','https://u:p@example.org','https://example.org?key=x','https://example.org/../'):
                os.environ['QDATA_AI_APPROVED_URL']=url
                with self.assertRaises(RuntimeError): approved_model()
            os.environ['QDATA_AI_APPROVED_URL']='https://example.org/v1'
            self.assertEqual(approved_model()[1],'unit')


if __name__=='__main__': main()
