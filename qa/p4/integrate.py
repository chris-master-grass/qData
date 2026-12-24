"""Additional checks inside qa/p2's throw-away DB. No shared Redis or real application credentials."""
import os, subprocess
from pathlib import Path
from xml.etree import ElementTree
from datetime import datetime
from zoneinfo import ZoneInfo

def verify(stack,sql,tmp,env,probe):
    cid = subprocess.check_output(['docker','run','--rm','-d','--tmpfs','/data','-p','127.0.0.1::6379',
        'redis:7.4.8','redis-server','--save','','--appendonly','no'], text=True).strip()
    stack.callback(subprocess.run,['docker','stop','-t','2',cid],capture_output=True)
    env['P4_REDIS']=subprocess.check_output(['docker','port',cid,'6379'],text=True).strip().split(':')[-1]
    day=datetime.now(ZoneInfo("Asia/Shanghai")).date().isoformat()
    sql("""DELETE FROM ds_api_log;
        ALTER TABLE ds_api ADD valid_flag CHAR(1) DEFAULT '1', ADD status CHAR(1) DEFAULT '1', ADD limit_json JSON;
        UPDATE ds_api SET limit_json='{"enable":"1","times":60,"seconds":60}';
        CREATE TABLE att_client(id BIGINT PRIMARY KEY,valid_flag CHAR(1),del_flag CHAR(1));
        CREATE TABLE att_client_api_rel(client_id BIGINT,api_id BIGINT,valid_flag CHAR(1),del_flag CHAR(1),status CHAR(1),
            pv_flag CHAR(1),start_time DATE,end_time DATE,PRIMARY KEY(client_id,api_id));
        INSERT INTO att_client VALUES(301,1,0),(302,1,0);
        INSERT INTO att_client_api_rel SELECT c.id,a.id,1,0,1,0,'DAY0','DAY0' FROM att_client c JOIN ds_api a WHERE a.id IN (11,12);
        GRANT SELECT (station_code,district,active_flag) ON basin.station_registry TO 'basin_report'@'%';
        """.replace('DAY0',day))
    probe(tmp,env,os.environ["QUALITY_CP"],"RepairProbe")
    probe(tmp,env,os.environ["SERVER_CP"],"SchedulerProbe")
    probe(tmp,env,os.environ["SERVER_CP"],"FlowProbe")
    probe(tmp,env,os.environ['SERVER_CP'],'AccessProbe')
    mapper=next(Path('qdata-module-system').glob('*/src/main/resources/**/DashboardMapper.xml'))
    query=ElementTree.parse(mapper).find("./select[@id='calls']").text
    result=sql(query.replace('#{recent}',"'2000-01-01'").replace('#{until}',"'2100-01-01'"))
    rows=[list(map(int,r.split()[1:])) for r in result.splitlines()]
    assert list(map(sum,zip(*rows)))==[70,62,8,186],result
    print('Dashboard OK',result)
