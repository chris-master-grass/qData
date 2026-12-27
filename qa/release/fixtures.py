"""Fixtures for the disposable release instance only. No external endpoints or live accounts."""
import json
from pathlib import Path
from math import sin

def seed(sql,port,password,encrypted,secret):
    assert 1024<port<65536 and len(password)>=24 and password.isalnum() and secret.isalnum()
    sql(f"""CREATE DATABASE basin CHARACTER SET utf8mb4;
        CREATE USER 'basin_read'@'%' IDENTIFIED BY '{password}';
        GRANT SELECT ON basin.* TO 'basin_read'@'%';
        DELETE FROM system_role_menu WHERE role_id=7;
        DELETE FROM att_project_user_rel WHERE user_id=2;
        UPDATE da_datasource SET datasource_type='MySql',ip='127.0.0.1',port={port},
        datasource_config=JSON_OBJECT('dbname','basin','username','basin_read','password','{encrypted}')
        WHERE id IN (1,2,3,4,7,8);
        CREATE TABLE basin.water_observation(station_code VARCHAR(16),obs_date DATE,observed_at DATETIME PRIMARY KEY,water_level_m DECIMAL(8,3));
        INSERT INTO basin.water_observation VALUES ('A','2026-12-01','2026-12-01 08:00:00',2),
        ('A','2026-12-01','2026-12-01 16:00:00',4),('B','2026-12-01','2026-12-01 09:00:00',8);
        CREATE TABLE basin.station_registry(station_code VARCHAR(16) PRIMARY KEY,district VARCHAR(20),active_flag CHAR(1));
        INSERT INTO basin.station_registry VALUES ('A','甲区','1'),('B','乙区','1');
        CREATE TABLE basin.readings(id INT PRIMARY KEY,depth_m DECIMAL(6,2),site VARCHAR(12));
        INSERT INTO basin.readings VALUES (1,2,'A'),(2,4,'A'),(3,NULL,'B');
        CREATE TABLE basin.gates(id INT PRIMARY KEY,district VARCHAR(12),active INT);
        INSERT INTO basin.gates VALUES (1,'甲区',1),(2,'乙区',2);
        INSERT INTO dpp_quality_task(id,task_name,cat_code,status,priority,worker_group,asset_flag,asset_id,valid_flag,del_flag)
        VALUES(74,'青溪断面与闸门日检','A01',1,'medium','default',1,17,1,0);
        INSERT INTO dpp_quality_task_obj(id,task_id,name,datasource_id,table_name,valid_flag,del_flag)
        VALUES (741,74,'断面水位',7,'readings',1,0),(742,74,'闸门状态',7,'gates',1,0);
        INSERT INTO att_client(id,name,secret,valid_flag,del_flag) VALUES (7801,'青溪水情调度台','{secret}',1,0);""")
    for i,(obj,title,code,col,params) in enumerate([
            (741,'水位必填',203,'depth_m',{}),(741,'站点必填',203,'site',{}),
            (742,'分区必填',203,'district',{}),(742,'启停状态',306,'active',
             {'minValue':'0','maxValue':'1','includeBoundary':True,'ignoreNullValue':False})]):
        table='readings' if obj==741 else 'gates'
        sql(f"""INSERT INTO dpp_quality_task_evaluate(id,task_id,name,rule_code,rule_name,warning_level,dimension_type,status,obj_id,obj_name,table_name,eva_column,rule,rule_type,valid_flag,del_flag)
        SELECT {7401+i},74,'{title}',code,name,{2 if i==3 else 1},quality_dim,1,{obj},'{table}','{table}','{col}','{json.dumps(params)}',strategy_key,1,0
        FROM att_audit_rule WHERE code='{code}' AND del_flag=0""")
    doc=json.loads(Path('qa/p4/level.json').read_text())
    doc['config']['sourceId']='7'
    config,req,res,mapping=[json.dumps(doc[k],ensure_ascii=False) for k in ('config','request','response','review')]
    sql(f"""INSERT INTO ds_api(id,cat_id,cat_code,name,api_version,api_url,req_method,api_service_type,res_data_type,
        config_json,limit_json,req_params,res_params,status,valid_flag,del_flag)
        VALUES (13,4,'A01A02','{doc["name"]}','v1','/api/water/daily',1,2,2,'{config}',
        '{{"enable":"1","times":60,"seconds":60}}','{req}','{res}',1,1,0);
        INSERT INTO ds_output_review SELECT id,api_version,7,config_json,req_params,res_params,'{mapping}','RC1',1,NOW(),1 FROM ds_api WHERE id=13;
        INSERT INTO att_client_api_rel(client_id,api_id,pv_flag,status,valid_flag,del_flag) SELECT 7801,id,1,1,1,0 FROM ds_api WHERE id IN (9,10,11,13);""")
    seed_asset_tables(sql)


def seed_asset_tables(sql,assets=None):
    # The isolated reader uses one database for ODS, DWD, DWS and ADS.
    # Relocate the corresponding metadata together with its source configuration.
    sql(f"""UPDATE mc_table t JOIN da_asset a ON a.table_id=t.id AND a.datasource_id=t.datasource_id
            SET t.db_name='basin',t.schema_name=NULL
            WHERE a.datasource_id IN ({'1,2,3,4' if assets is None else '1,2'}) AND a.del_flag=0 AND LOWER(a.table_name)=LOWER(t.table_name)""")
    for key,meta in json.loads(Path('qa/p4/assets.json').read_text()).items():
        if assets is not None and int(key) not in assets: continue
        cols=meta['columns'].split(',')
        n=meta['total']
        fields=','.join(f'`{name}` '+('DECIMAL(10,3)' if name.startswith('2025_') else 'VARCHAR(64)') for name in cols)
        rows=[]
        for i in range(n):
            station=(i%500)+1
            level=round(3.4+0.95*sin(station/24)+0.12*(i//500),3)
            date=f"2026-12-{1+i//500:02}"
            values=dict(ID=i+1,STATION_ID=station,STATION_CODE=f'ST{station:06}',STATION_NAME=f'青溪{station:03}断面',
                SENSOR_ID=f'SZ{station:06}',OBS_TIME=date+' 08:00:00',OBS_DATE=date,STAT_DATE=date,
                WATER_LEVEL=level,WATER_LEVEL_M=level,QUALITY_FLAG='1',QUALITY_CODE='A',TRACE_ID=f'WL1201{i:05}',
                DISCHARGE_M3S=round(level*16.8,2),SOURCE='遥测',EXT_JSON='{}',CREATED_AT=date+' 08:01:00',
                UPDATED_AT=date+' 08:02:00',TS=date+' 08:01:00',BASIN_CODE=f'QX{1+station%8:02}',
                RIVER_NAME='青溪',LONGITUDE=round(119+station/1000,5),LATITUDE=round(31+station/1500,5),
                ADMIN_REGION_CODE='320100',STATUS=1,AVG_WATER_LEVEL=level,STAT_MONTH=f'2025-{1+i%12:02}',
                STATION_CNT=24+station%10,AVG_LEVEL=level,P95_LEVEL=round(level+.27,3),MAX_LEVEL=round(level+.36,3),
                MIN_LEVEL=round(level-.29,3),FIRST_OBS_TIME=date+' 00:00:00',LAST_OBS_TIME=date+' 23:00:00',ETL_TIME=date+' 23:55:00')
            values.update({f'2025_{j:02}':round(level+.4*sin(j*.8),3) for j in range(1,8)})
            rows.append('('+','.join("'"+str(values[c])+"'" for c in cols)+')')
        sql(f"CREATE TABLE basin.`{meta['table']}` ({fields});"+(f"INSERT INTO basin.`{meta['table']}` VALUES "+','.join(rows) if rows else ''))

def contact(sql,table_id):
    """Attach the newly collected five-column table after the initial inventory check."""
    assert isinstance(table_id,int) and table_id>0
    sql(f"""INSERT INTO da_asset(id,name,cat_code,datasource_id,table_name,table_comment,data_count,field_count,
         status,valid_flag,del_flag,source,type,create_type,table_type,table_id)
         VALUES (76,'青溪断面值守观测','A04A03',7,'water_observation','水情值守记录',3,5,2,1,0,3,1,2,1,{table_id});
         INSERT INTO da_asset_column(asset_id,column_name,column_type,valid_flag,del_flag)
         SELECT 76,column_name,data_type,1,0 FROM information_schema.columns
         WHERE table_schema='basin' AND table_name='water_observation' ORDER BY ordinal_position;
         UPDATE dg_data_level SET name='敏感联系方式',short_name='L3',description='水情值守人员联络信息，仅用于汛期调度' WHERE id=3 AND short_name='PENDING3';
         INSERT INTO dg_data_category(id,cat_id,cat_code,name,short_name,data_level_id,priority)
         VALUES (76,402,'A08','水文值守联系方式','DUTY_CONTACT',3,'HIGH');
         INSERT INTO dg_desensitize_assetcolumn(asset_id,assetcolumn_id,data_category_id,valid_flag,del_flag)
         SELECT 76,id,76,1,0 FROM da_asset_column WHERE asset_id='76' AND column_name='duty_contact';
         INSERT INTO dg_desensitize_rule(id,name,data_category_id,application_scene,mask_type,replace_rule,replace_content,sort_order)
         VALUES (96,'值守电话隐藏中段',76,'1,3','2','CUSTOM','****',10),(97,'导出移除联系方式',76,'4','2','NULL',NULL,10);
         INSERT INTO dg_desensitize_interval(desensitize_rule_id,interval_no,start_num,end_num,valid_flag,del_flag)
         VALUES (96,1,5,8,1,0);""")
    doc=json.loads(Path('qa/p4/level.json').read_text())
    doc['config'].update(sourceId='7',sqlText=doc['config']['sqlText'].replace('SELECT water_level_m','SELECT duty_contact'))
    doc['response']=[dict(fieldName='duty_contact',fieldComment='值守电话')]
    doc['review'][0].update(column='duty_contact',alias='duty_contact',decision='MASK',categoryId=76)
    config,req,res,mapping=[json.dumps(doc[k],ensure_ascii=False) for k in ('config','request','response','review')]
    sql(f"""INSERT INTO ds_api(id,cat_id,cat_code,name,api_version,api_url,req_method,api_service_type,res_data_type,
        config_json,limit_json,req_params,res_params,status,valid_flag,del_flag)
        SELECT 76,cat_id,cat_code,'青溪断面值守联系','v1','/api/water/duty',1,2,2,'{config}',limit_json,'{req}','{res}',1,1,0
        FROM ds_api WHERE id=13;
        INSERT INTO ds_output_review SELECT id,api_version,7,config_json,req_params,res_params,'{mapping}','RC1',1,NOW(),1 FROM ds_api WHERE id=76;
        INSERT INTO att_client_api_rel(client_id,api_id,pv_flag,status,valid_flag,del_flag) VALUES (7801,76,1,1,1,0);""")

def legacy(sql):
    sql("""CREATE DATABASE DWS;
        CREATE DATABASE hydrology;
        CREATE TABLE basin.STATION(STATION_ID INT PRIMARY KEY, STATION_CODE VARCHAR(12), STATION_NAME VARCHAR(32),
          BASIN_CODE VARCHAR(12), RIVER_NAME VARCHAR(12));
        INSERT INTO basin.STATION WITH RECURSIVE n AS (SELECT 1 i UNION ALL SELECT i+1 FROM n WHERE i<100)
          SELECT i,CONCAT('ST',LPAD(i,4,'0')),CONCAT('青溪',i,'号断面'),'QX01','青溪' FROM n;
        CREATE TABLE DWS.DWS_WATER_LEVEL_DAILY_AGG AS
          SELECT STATION_ID, STATION_CODE, DATE_ADD('2026-11-12', INTERVAL day_no DAY) STAT_DATE,
            2+STATION_ID/50+day_no/20 AVG_LEVEL,2.2+STATION_ID/50+day_no/20 P95_LEVEL,
            2.25+STATION_ID/50+day_no/20 MAX_LEVEL,1.7+STATION_ID/50+day_no/20 MIN_LEVEL
          FROM basin.STATION CROSS JOIN (SELECT 0 day_no UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4) d;
        CREATE TABLE hydrology.hyd_water_level(station_code VARCHAR(16),obs_date DATE,water_level_m DECIMAL(7,3));
        INSERT INTO hydrology.hyd_water_level VALUES ('ST0060',CURDATE()-INTERVAL 30 DAY,8),
          ('ST0060',CURDATE()-INTERVAL 29 DAY,2),('ST0060',CURDATE()-INTERVAL 29 DAY,4),
          ('ST0060',CURDATE(),3.25),('ST0060',CURDATE()+INTERVAL 1 DAY,9);
        GRANT SELECT ON DWS.DWS_WATER_LEVEL_DAILY_AGG TO 'basin_read'@'%';
        GRANT SELECT ON hydrology.hyd_water_level TO 'basin_read'@'%';""")
    for key,source,schema,table,fields in [
            (9,8,'basin','STATION','STATION_ID STATION_CODE STATION_NAME BASIN_CODE RIVER_NAME'),
            (10,3,'DWS','DWS_WATER_LEVEL_DAILY_AGG','STAT_DATE STATION_CODE AVG_LEVEL P95_LEVEL MAX_LEVEL MIN_LEVEL'),
            (11,7,'hydrology','hyd_water_level','station_code stat_date avg_water_level')]:
        mapping=json.dumps([dict(schema=schema,table=table,column={'stat_date':'obs_date',
            'avg_water_level':'water_level_m'}.get(field,field),alias=field,decision='PUBLIC') for field in fields.split()])
        sql(f"""INSERT INTO ds_output_review SELECT id,api_version,{source},config_json,req_params,res_params,
            '{mapping}','RC1',1,NOW(),1 FROM ds_api WHERE id={key}""")
