from pathlib import Path
import json

def provision(sql):
    sql("""CREATE TABLE ds_api(id bigint primary key,api_version varchar(64),config_json longtext,
        req_params longtext,res_params longtext,del_flag char(1) DEFAULT '0');
        CREATE TABLE dg_desensitize_whitelist(id bigint primary key,valid_flag char(1),del_flag char(1));
        CREATE TABLE system_dict_data(dict_sort int,dict_label varchar(60),dict_value varchar(10),dict_type varchar(60),create_by varchar(40),create_time datetime);
        CREATE TABLE ai_chat_message(user_id bigint,conversation_id bigint,type varchar(10),content longtext);
        INSERT INTO att_audit_rule VALUES ('308','数值字段异常值识别',NULL,'0','0'),('112','主数据引用一致性校验',NULL,'0','0'),
        ('403','跨表字段值一致性校验',NULL,'0','0'),('404','外键有效性校验',NULL,'0','0');""")
    root=Path("sql/changes")
    quality=root/'data-quality/mysql/20261224_P1_D3_03.sql'
    for path in [quality,quality.parent/'rollback'/quality.name]:
        for count in [4,0]:
            assert int(sql(path.read_text()).split()[0])==count
    for path in ['data-service/mysql/20261224_P1_D4_02.sql','ai/mysql/20261224_P1_D5_03.sql',
                 'asset-security/mysql/20261224_P1_D6_03.sql']:
        sql((root/path).read_text())
    assert sql("SELECT dict_value FROM system_dict_data WHERE dict_type='dg_application_scene'")=='3'
    insert="""INSERT INTO ai_chat_message(user_id,conversation_id,type,content) VALUES(301,31,'1','{"requestId":"00000000000040008000000000000861","msg":"按站统计当日水位"}')"""
    sql(insert)
    try:
        sql(insert)
    except RuntimeError as error:
        assert 'Duplicate' in str(error)
    else:
        raise AssertionError("duplicate committed")
    definitions=json.loads(Path('qa/p2/contracts.json').read_text())['output']['mappings']
    definitions.append(dict(apiId=12,apiVersion='v1',datasourceId=12,schema='basin',table='water_observation',
        columns=[dict(column=k,alias=k) for k in ('station_code','water_level_m')]))
    for d in definitions:
        fields=[]
        for field in d['columns']:
            sensitive=field['alias'].lower() in ['station_code','station_name','station_id']
            fields.append(dict(schema=d['schema'],table=d['table'],**field,
                **(dict(decision='MASK',categoryId=51) if sensitive else dict(decision='PUBLIC'))))
        cfg=dict(sourceId=str(d['datasourceId']),apiServiceType='1',tableName=d['table'])
        if d['apiId']==10:
            cfg.update(apiServiceType='2',sqlText='SELECT STAT_DATE,STATION_CODE,AVG_LEVEL,P95_LEVEL,MAX_LEVEL,MIN_LEVEL FROM DWS.DWS_WATER_LEVEL_DAILY_AGG')
        if d['apiId']==11:
            cfg.update(apiServiceType='2',sqlText='SELECT station_code,DATE(obs_date) AS stat_date,AVG(water_level_m) AS avg_water_level FROM hydrology.hyd_water_level WHERE obs_date >= CURDATE() - INTERVAL 29 DAY AND obs_date < CURDATE() + INTERVAL 1 DAY GROUP BY station_code,DATE(obs_date)')
        results=[dict(fieldName=k['alias']) for k in fields]
        sql(f"""INSERT INTO ds_api VALUES({d['apiId']},'{d['apiVersion']}','{json.dumps(cfg)}','[]','{json.dumps(results)}','0');
            INSERT INTO ds_output_review SELECT id,api_version,{d['datasourceId']},config_json,req_params,res_params,
            '{json.dumps(fields)}','B3.1',308,NOW(),1 FROM ds_api WHERE id={d['apiId']};""")
    print("Quality migration, API scene and question uniqueness OK")
