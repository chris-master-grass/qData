from pathlib import Path
import os,sys,subprocess
sys.path.insert(0,str(Path(__file__).parents[1]/'p1'))
from check_sources import query
for db in ['MySql','DM8']:
    sql=subprocess.check_output(['java','-cp',os.environ['QUALITY_CP'],'qa/p3/ReferenceProbe.java',db],text=True)
    expected=[]
    for key,valid,errors in [('M',[1,2,3],{4:'OUTLIER'}),('R',[1],{2:'INVALID_REFERENCE',3:'INVALID_REFERENCE'}),
            ('D',[1,4],{2:'MISMATCH',3:'NO_COUNTERPART',5:'DUPLICATE_COUNTERPART'}),
            ('P',[1,2],{3:'INVALID_REFERENCE',4:'MISSING_KEY'}),('N',[1,2],{})]:
        expected.append(['S_'+key,str(len(valid)+len(errors)),str(len(errors))])
        expected.extend(['V_'+key,str(i)] for i in valid)
        expected.extend(['E_'+key,str(i),reason] for i,reason in errors.items())
    assert all(line.startswith("SELECT '") for line in sql.splitlines())
    actual=query(db,sql)
    assert sorted(actual)==sorted(expected),actual
    print(db,'15 queries OK', [r for r in actual if r[0].startswith('E_')])
