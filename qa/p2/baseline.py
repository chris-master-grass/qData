"""Acceptance cases used only by the disposable MySQL runner."""
from datetime import date, timedelta
from pathlib import Path
from xml.etree import ElementTree
import json


def contracts(sql):
    spec = json.loads(Path("qa/p2/contracts.json").read_text())
    output = spec["output"]
    assert output["principal"]["exclusive"] and output["missingMapping"] == "deny"
    assert len(set(output["scenes"].values())) == 4
    keys = set()
    for api in output["mappings"]:
        assert not api["authorized"]
        for field in api["columns"]:
            row = {**api, **field}
            keys.add(tuple(row[key] for key in output["mappingKey"]))
    assert len(keys) == 14
    assert spec["dashboard"]["visitor"] == []
    assert len(set(spec["dashboard"]["all"])) == 9
    reference = Path('sql/changes/data-quality/reference')
    assert spec['reference']['station'] == 'dq_station_registry' and spec['reference']['daily'] == 'dq_water_daily'
    sql((reference/'20261225_P1_FIX_04.sql').read_text())
    assert sql((reference/'check.sql').read_text()).split() == ['0']*4
    assert sql("SELECT active_flag FROM dq_station_registry WHERE station_code='C'") == '0'
    assert sql("SELECT GROUP_CONCAT(station_code ORDER BY station_code) FROM dq_station_registry WHERE active_flag='1'") == "A,B"
    rows = sql("SELECT station_code,avg_level FROM dq_water_daily WHERE stat_date='2026-12-01' ORDER BY station_code")
    assert [(line.split()[0],float(line.split()[1])) for line in rows.splitlines()] == [('A',3),('B',8)]
    print("Contracts OK, 14 versioned fields and independent water level check")


def trends(sql):
    dates = [(date(2026,11,27)+timedelta(days=i)).isoformat() for i in range(7)]
    # Daily call activity, ETL output and cleaning schedules around month close.
    expected = [(6,0,88,3,2),(3,1,43,2,1),(0,0,0,0,0),(9,1,174,4,3),
                (11,2,212,5,4),(8,0,126,4,3),(4,1,62,2,1)]
    inserts=[]
    for day,(ok,fail,shared,outputs,cleanings) in zip(dates,expected):
        for i in range(ok+fail):
            size = shared//ok + int(i < shared%ok) if i<ok else 0
            inserts.append(f"INSERT INTO DS_API_LOG VALUES('{day} {6+i:02}:15:00',{int(i<ok)},{size},0);")
        for code,n in [(91,outputs),(31,cleanings)]:
            for i in range(n):
                inserts.append(f"INSERT INTO DPP_ETL_NODE_INSTANCE VALUES(71,'BASIN-NORTH',1,{code},7,'{day} {i+1:02}:20:00',0);")
    sql("\n".join(inserts))
    mapper = next(Path('qdata-module-system').glob('*/src/main/resources/**/DashboardMapper.xml'))
    def run(key):
        query = ElementTree.parse(mapper).find("./select[@id='"+key+"']").text
        params = dict(recent=dates[0],today=dates[-1],until='2026-12-03 22:00:00',projectId=71,projectCode='BASIN-NORTH',kind=1)
        for k,v in params.items():
            query=query.replace('#{'+k+'}',"'"+str(v)+"'")
        return [list(map(int,x.split())) for x in sql(query).splitlines()]
    calls=run('calls')
    nodes=run('nodes')
    assert run('executions')==[[1,1,0]]
    assert sorted(calls)==sorted([[int(day[-2:]),a+b,a,b,c] for day,(a,b,c,d,e) in zip(dates,expected) if a+b])
    assert sorted(nodes)==sorted([[int(day[-2:]),d,e] for day,(a,b,c,d,e) in zip(dates,expected) if d+e])
    def daily(rows,keys):
        return {'state':'ok','data':[dict(zip(keys.split(),row)) for row in rows]}
    print('Dashboard SQL OK',list(map(sum,zip(*expected))))
    return {'dates':dates,'calls':daily(calls,'dayNumber calls successes failures sharedRows'),
            'nodes':daily(nodes,'dayNumber outputs cleanings')}


def migrations(sql):
    base=Path('sql/changes/data-quality/mysql/20261224_P1_D3_02.sql')
    for path in [base,base.parent/'rollback'/base.name]:
        for expected in [4,0]:
            assert int(sql(path.read_text()).split()[0])==expected
    root=Path('sql/changes/asset-security/mysql')
    file='20261224_P1_D6_02.sql'
    sql("INSERT INTO dg_desensitize_rule(id,name,data_category_id,application_scene,mask_type,replace_rule,replace_content,sort_order) VALUES (91,'站码中段保护',51,'1,4','2','CUSTOM','****',10)")
    original=sql("SELECT * FROM dg_desensitize_rule")
    sql((root/file).read_text())
    sql((root/file.replace('.sql','_enable.sql')).read_text())
    sql("INSERT INTO dg_desensitize_rule(id,name,data_category_id,application_scene,mask_type,replace_rule,sort_order,effective_from) VALUES (92,'导出隐藏站码',51,'4','2','NULL',60,'2026-11-30 20:00:00')")
    assert sql("SELECT COUNT(*) FROM dg_desensitize_rule WHERE data_category_id=51")=='2'
    rollback=(root/'rollback'/file).read_text()
    try:
        sql(rollback)
    except RuntimeError as failure:
        if 'Resolve new rules' not in str(failure): raise
    else:
        raise AssertionError("unsafe downgrade")
    sql("DELETE FROM dg_desensitize_rule WHERE id=92")
    sql(rollback)
    assert original==sql("SELECT * FROM dg_desensitize_rule")
    print("Rule migration, conflict guard and downgrade OK")
