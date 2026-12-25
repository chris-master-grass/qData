"""Read-only source check for the two local hydrology installations. DDL stays offline."""
import re
import sys
from pathlib import Path
sys.path.insert(0, str(Path('qa/p1').resolve()))
from check_sources import query

folder = Path('sql/changes/data-quality/reference')
for db, script in [('MySql','hydrology-mysql.sql'), ('DM8','water-dm8.sql')]:
    text = (folder / script).read_text()
    views = dict(re.findall(r'VIEW (dq_\w+) AS\s*(SELECT [^;]+);',text))
    if set(views) != {'dq_station_registry','dq_water_daily'}:
        raise ValueError('Incomplete reference adapter')
    checks = (folder/'check.sql').read_text()
    checks += '\nSELECT COUNT(*) FROM dq_station_registry;\nSELECT COUNT(*) FROM dq_water_daily;'
    for name, source in views.items():
        checks = checks.replace('FROM '+name, 'FROM ('+source+') '+name)
    rows = query(db, checks)
    if len(rows)!=6 or rows[:4]!=[['0']]*4 or min(int(r[0]) for r in rows[4:])<1:
        raise AssertionError((db,rows))
    print(db,'station and daily reference checks passed',rows[4][0],rows[5][0])
