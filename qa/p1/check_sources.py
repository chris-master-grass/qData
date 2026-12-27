"""Read-only checks against local demo sources. QUALITY_CP is the test classpath after test-compile."""
import json
import os
import re
import subprocess
from pathlib import Path

def query(db, stmt):
    if db == 'MySql':
        cmd = ['docker','exec','-i','docker-mysql-1','sh','-c',
               'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql --default-character-set=utf8mb4 -uroot -N qdata --init-command="SET SESSION TRANSACTION READ ONLY"']
    else:
        cmd = ['docker','exec','-i','docker-dm8-demo-1','sh','-c',
               'disql=/home/dmdba/dmdb/bin/disql; [ -x "$disql" ] || disql=/home/dmdba/dmdbms/bin/disql; export LANG=en_US.utf8 LC_ALL=en_US.utf8; exec "$disql" "$QDATA_USER/$QDATA_PWD@127.0.0.1:5236"']
        stmt += '\nEXIT;\n'
    out = subprocess.run(cmd,input=stmt,text=True,capture_output=True,check=True).stdout
    if db=='DM8':
        if '[-' in out: raise ValueError(out[:600])
        return [line.split()[1:] for line in out.splitlines() if re.match(r'^\d+\s{2,}',line)]
    return [line.split() for line in out.splitlines()]

def single_fields(db):
    source = Path(__file__).parents[1]/'data-quality/SingleFieldProbe.java'
    probe = subprocess.check_output(['java','-cp',os.environ['QUALITY_CP'],str(source),db],text=True)
    assert all(line.startswith("SELECT '") for line in probe.splitlines())
    actual = query(db,probe)
    expected = []
    for key,valid,errors in [('DATE',[1,4],[2,3,5,6]),('TIME',[1],[2]),('REQ',[4,5],[1,2,3]),
                             ('ZERO',[1],[2]),('BAD',[3,5],[1,2,4]),('UNIQ',[3,4,5],[1,2]),('SCOPE',[2,3],[4])]:
        expected.append(['S_'+key,str(len(valid)+len(errors)),str(len(errors))])
        expected.extend(['V_'+key,str(i)] for i in valid)
        expected.extend(['E_'+key,str(i)] for i in errors)
    assert sorted(actual)==sorted(expected),actual
    print(db,'7 cases, 21 generated queries OK')

def water():
    assert query('DM8',"""SELECT COUNT(*) FROM (SELECT STATION_ID,STATION_CODE,STATION_NAME,BASIN_CODE,RIVER_NAME FROM WATER_TP.STATION) s;
SELECT COUNT(*) FROM WATER_TP.STATION WHERE STATION_CODE='ST0001';
SELECT COUNT(*) FROM WATER_TP.STATION WHERE STATION_CODE='SIM-NO-MATCH';
SELECT COUNT(*) FROM DWS.DWS_WATER_LEVEL_DAILY_AGG;
SELECT COUNT(*) FROM DWS.DWS_WATER_LEVEL_DAILY_AGG WHERE STAT_DATE='2026-11-16' AND STATION_CODE='ST0060';
SELECT COUNT(*) FROM ODS.ODS_STATION;""")==[['504'],['1'],['0'],['500'],['1'],['0']]
    seen = set()
    for page,count in [(1,20),(2,20),(25,20),(26,0)]:
        rows = query('DM8',f"""SELECT STAT_DATE,STATION_CODE,AVG_LEVEL,P95_LEVEL,MAX_LEVEL,MIN_LEVEL FROM DWS.DWS_WATER_LEVEL_DAILY_AGG ORDER BY STAT_DATE DESC,STATION_CODE,STATION_ID LIMIT 20 OFFSET {20*(page-1)};""")
        keys = {(r[0],r[1]) for r in rows}
        assert len(keys)==len(rows)==count and not seen.intersection(keys),(page,rows[:2])
        seen.update(keys)
    try:
        query('DM8','SELECT * FROM;')
    except ValueError:
        pass
    else:
        raise AssertionError('invalid SQL was accepted')
    assert query('MySql',"""SELECT MAX(obs_date),COUNT(CASE WHEN obs_date>=CURDATE()-INTERVAL 29 DAY AND obs_date<CURDATE()+INTERVAL 1 DAY THEN 1 END) FROM hydrology.hyd_water_level;
WITH sample AS (SELECT 'A' station_code,DATE('2026-11-24') obs_date,9 water_level_m UNION ALL SELECT 'A','2026-11-25',2 UNION ALL SELECT 'A','2026-11-25',4 UNION ALL SELECT 'A','2026-12-24',2 UNION ALL SELECT 'A','2026-12-24',4 UNION ALL SELECT 'A','2026-12-25',9)
SELECT station_code,obs_date,ROUND(AVG(water_level_m),0) FROM sample WHERE obs_date>=DATE('2026-12-24')-INTERVAL 29 DAY AND obs_date<DATE('2026-12-24')+INTERVAL 1 DAY GROUP BY station_code,obs_date ORDER BY obs_date;""")==[['2025-06-01','0'],['A','2026-11-25','3'],['A','2026-12-24','3']]
    print('Station, daily pages, empty/error and 30-day boundary OK')

def baseline():
    sample = json.loads(Path(__file__).with_name('simulation.json').read_text())
    rows = query('MySql',"""SELECT b.id,b.asset_id,b.assetcolumn_id,a.column_name,c.id,c.name,l.short_name,b.valid_flag
FROM dg_desensitize_assetcolumn b JOIN da_asset_column a ON a.id=b.assetcolumn_id
JOIN dg_data_category c ON b.data_category_id=c.id JOIN dg_data_level l ON c.data_level_id=l.id
WHERE b.del_flag=0 ORDER BY b.id;""")
    expected = []
    for b in sample['bindings']:
        name,level = sample['categories'][str(b['category'])]
        expected.append(list(map(str,[b['id'],b['asset'],b['column'],b['field'],b['category'],name,
                                      sample['originalLevels'][str(level)],int(b['originalEnabled'])])))
    assert rows==expected,'Binding snapshot changed, review the proposals again'
    inventory = query('MySql',"""SELECT type,COUNT(*) FROM dpp_etl_task WHERE project_id=1 AND project_code='152317790975712' AND del_flag='0' AND status NOT IN ('-2','-3') AND type IN ('1','3','4') GROUP BY type ORDER BY type;
SELECT COUNT(*) FROM da_asset WHERE del_flag='0';
SELECT COUNT(*) FROM ds_api WHERE del_flag='0';
SELECT t.status,l.id,l.version,COUNT(c.id) FROM mc_table t JOIN mc_table_log l ON t.id=l.table_id AND t.db_id=l.db_id AND t.datasource_id=l.datasource_id LEFT JOIN mc_column_log c ON c.table_id=l.id AND c.del_flag='0' WHERE t.id=32 AND t.del_flag='0' AND l.del_flag='0' GROUP BY t.status,l.id,l.version ORDER BY l.id;
SELECT COUNT(*) FROM ai_model WHERE valid_flag='1' AND del_flag='0';""")
    assert inventory[:5] == [['1','14'],['3','2'],['4','2'],['14'],['3']], 'Dashboard totals'
    assert inventory[-1] == ['0'], 'An active model requires an approved test profile'
    versions = inventory[5:-1]
    assert versions[0] == ['0','32','V2026.07.241121','9'], 'Original table 32 log changed'
    # The handover preserves legacy history and adds a verified observation with a generated version.
    assert len(versions) in (1,2), 'Unexpected table 32 history'
    if len(versions) == 2:
        status, log, version, count = versions[1]
        assert status=='0' and int(log)>32 and re.fullmatch(r'V[0-9.]+',version) and count=='9'
        assert query('MySql',f"""SELECT l.snapshot_size,COUNT(DISTINCT c.id) FROM mc_table_log l
            JOIN mc_column_log f ON f.table_id=l.id AND f.del_flag=0
            JOIN mc_column c ON c.id=f.column_id AND c.table_id=l.table_id AND c.del_flag=0
            WHERE l.id={int(log)} AND l.table_id=32 GROUP BY l.snapshot_size;""")==[['9','9']]
    print('D1/D2/D5/D6 local baseline OK')

if __name__=='__main__':
    baseline()
    for dialect in ['MySql','DM8']:
        single_fields(dialect)
    water()
