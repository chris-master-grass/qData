from pathlib import Path
import os
import subprocess
import sys

sys.dont_write_bytecode = True
sys.path.insert(0,str(Path(__file__).parents[1]/'p1'))
from check_sources import query

for db in ('MySql','DM8'):
    sql=subprocess.check_output(['java','-cp',os.environ['QUALITY_CP'],str(Path(__file__).with_name('RecordProbe.java')),db],text=True)
    assert all(line.startswith("SELECT '") for line in sql.splitlines())
    actual=query(db,sql)
    expected=[]
    for key,valid,bad in [('CONTACT',[1,2,4],[3]),('RECORD',[2,4],[1,3]),('FINISH',[1,3],[2,4]),('LEVEL',[1,2,5],[3,4,6])]:
        expected.append(['S_'+key,str(len(valid)+len(bad)),str(len(bad))])
        expected.extend(['V_'+key,str(i)] for i in valid)
        expected.extend(['E_'+key,str(i)] for i in bad)
    assert sorted(actual)==sorted(expected),actual
    print(db,'12 checks passed')
