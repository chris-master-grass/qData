"""Compare fixture oracles with the actual generators, and reconcile the read-only source inventories."""
import csv,json,os,sys,subprocess,re
from pathlib import Path
sys.path.insert(0,str(Path('qa/p1').resolve()))
from check_sources import query,baseline
out=Path(sys.argv[1])
out.mkdir(exist_ok=True)
def write(name,rows):
    with (out/name).open('w',encoding='utf-8-sig',newline='') as f:
        csv.writer(f).writerows(rows)

def inventory():
    db=lambda s:query('MySql',s)
    assert db("SELECT COUNT(DISTINCT ip,port),COUNT(*) FROM da_datasource WHERE id BETWEEN 1 AND 4 AND datasource_type='DM8';")==[['1','4']]
    tables=db("""SELECT t.task_id,t.datasource_id,d.source_system_id,UPPER(t.db_name),UPPER(COALESCE(NULLIF(t.schema_name,''),t.db_name)),UPPER(t.table_name),t.version
        FROM mc_table t JOIN mc_db d ON d.id=t.db_id WHERE t.del_flag=0 AND t.task_id BETWEEN 1 AND 5 ORDER BY 1,6;""")
    assert len(tables)==41 and len({tuple(r[3:6]) for r in tables})==30
    assert {tuple(r[3:6]) for r in tables if r[0]=='2'}=={tuple(r[3:6]) for r in tables if r[0]=='5'}
    for task,source,system,dbName,schema,table,version in tables:
        assert re.fullmatch('[A-Z0-9_]+',table)
        assert db(f"""SELECT t.task_id FROM mc_table t JOIN mc_db d ON d.id=t.db_id WHERE t.del_flag=0
        AND t.datasource_id={int(source)} AND d.source_system_id={int(system)} AND UPPER(t.table_name)='{table}' AND t.version={int(version)};""")==[[task]]
    write('metadata.csv',[['任务','数据源','来源系统','库','模式','表','版本'],*tables])
    assets=db("""SELECT a.id,UPPER(JSON_UNQUOTE(JSON_EXTRACT(d.datasource_config,'$.dbname'))),UPPER(a.table_name),a.data_count,a.field_count
        FROM da_asset a JOIN da_datasource d ON a.datasource_id=d.id WHERE a.del_flag=0 ORDER BY a.id;""")
    assert [int(r[0]) for r in assets]==[1,3,4,15,16,17,18,19,20,21,22,23,24,25]
    checks=[]
    for aid,schema,table,total,fields in assets:
        assert re.fullmatch('[A-Z0-9_]+',schema+table)
        checks.append(f"SELECT {aid} AS ASSET_ID,COUNT(*) AS CNT,(SELECT COUNT(*) FROM (SELECT 1 AS N FROM {schema}.{table} LIMIT 10) x) AS PG FROM {schema}.{table};")
    rows=query('DM8','\n'.join(checks))
    assert len(rows)==14,rows
    result=[['资产','物理表','登记行数','物理行数','登记字段','首屏行数','缺规则时预期']]
    for (aid,schema,table,total,fields),(key,count,page) in zip(assets,rows):
        assert key==aid and total==count and int(page)==min(int(total),10),(aid,total,count,page)
        result.append([aid,schema+'.'+table,total,count,fields,page,'受限' if aid in ['1','3','4','16'] else '正常'])
    write('assets.csv',result)
    wide='DWD.DWD_STATION_WATER_MONTH_REPORT_WIDE'
    cols=','.join(['STATION_ID','STATION_NAME']+[f'"2025_0{i}"' for i in range(1,8)])
    pages=[query('DM8',f'SELECT STATION_ID FROM (SELECT {cols} FROM {wide} ORDER BY STATION_ID LIMIT 10 OFFSET {pos}) w;') for pos in (0,10,490)]
    assert len(set(r[0] for page in pages for r in page))==30
    values=query('DM8',f'SELECT "2025_01" FROM {wide} WHERE "2025_01">0 ORDER BY "2025_01" LIMIT 10;')
    assert len(values)==10 and 0<min(float(r[0]) for r in values) and sorted(values,key=lambda r:float(r[0]))==values
    from catalog import snapshot
    assert snapshot()==json.loads(Path("qa/p4/catalog.json").read_text())
    current={aid:dict(table=t,total=int(n),columns=cols) for aid,t,n,cols in db(
        """SELECT a.id,a.table_name,a.data_count,GROUP_CONCAT(c.column_name ORDER BY c.id) FROM da_asset a JOIN da_asset_column c
           ON c.asset_id=a.id AND c.del_flag=0 WHERE a.del_flag=0 GROUP BY a.id ORDER BY a.id;""")}
    assert current==json.loads(Path("qa/p4/assets.json").read_text())
    baseline()
    print('Inventory OK 41 source rows, 30 physical tables, 14 assets, 9 columns, 3 pages, positive months')

def matrix():
    cases={'DATE':('日期',6,[2,3,5,6]),'REQ':('非空',5,[1,2,3]),'BAD':('占位值',5,[1,2,4]),'UNIQ':('唯一',5,[1,2]),
      'CONTACT':('互斥',4,[3]),'RECORD':('整行空值',4,[1,3]),'FINISH':('条件必填',4,[2,4]),'LEVEL':('多列顺序',6,[3,4,6]),
      'M':('中位数偏差',4,[4]),'R':('主数据',3,[2,3]),'D':('跨表一致',5,[2,3,5]),'P':('外键',4,[3,4]),
      'CODE':('字符',3,[2,3]),'LEN':('长度',4,[2,3]),'PREC':('小数精度',4,[2,4]),'STATE':('枚举',4,[2,4]),
      'ORDER':('时间顺序',4,[2,4]),'PAIR':('组合完整',4,[2,3,4]),'RANGE':('范围',5,[3,4,5]),'KEY':('组合唯一',4,[1,2])}
    sheet=[['数据库','策略','用例','正常ID','异常ID','检查数','异常数','差异数','独立查询']]
    for db in ['MySql','DM8']:
        sql=''
        for source in ['data-quality/SingleField','p2/Record','p3/Reference','p4/Legacy']:
            sql+=subprocess.check_output(['java','-cp',os.environ['QUALITY_CP'],'qa/'+source+'Probe.java',db],text=True)
        assert all(line.startswith("SELECT '") for line in sql.splitlines())
        # Use the same source records, independent predicates, and separately specified expected IDs.
        # Reference aggregates are known for this fixed December data set.
        correct={
          'DATE':"VAL_TXT IN ('2024-02-29','2000-02-29')",
          'REQ':"LENGTH(TRIM(VAL_TXT))>0",
          'BAD':"VAL_TXT IS NULL OR VAL_TXT NOT IN ('未知','N/A','A''B')",
          'UNIQ':"VAL_TXT IS NULL OR COUNT(*) OVER(PARTITION BY VAL_TXT)=1",
          'CONTACT':"COALESCE(LENGTH(TRIM(RADIO_CODE)),0)=0 OR COALESCE(LENGTH(TRIM(DUTY_MAIL)),0)=0",
          'RECORD':"LENGTH(TRIM(STATION_CODE))>0 OR LENGTH(TRIM(GAUGE_NOTE))>0",
          'FINISH':"WORK_STATE<>'已完成' OR LENGTH(TRIM(END_AT))>0",
          'LEVEL':"AVG_M BETWEEN MIN_M AND MAX_M",
          'M':"ABS(LEVEL_M-(10+11)/2.0)<=20",
          'R':"CODE_ID='A'",
          'D':"DAY_NO=1 AND ((CODE_ID='A' AND LEVEL_M BETWEEN 2.95 AND 3.05) OR (CODE_ID='B' AND LEVEL_M BETWEEN 7.95 AND 8.05))",
          'P':"CODE_ID IN ('A','B')",
          'CODE':"LENGTH(STATION_REF)=3 AND SUBSTR(STATION_REF,1,1) BETWEEN 'A' AND 'Z' AND SUBSTR(STATION_REF,2,1) BETWEEN '0' AND '9' AND SUBSTR(STATION_REF,3,1) BETWEEN '0' AND '9'",
          'LEN':"LENGTH(ZONE_REF) BETWEEN 2 AND 4",
          'PREC':"CAST(DEPTH_M AS DECIMAL(10,3))=ROUND(CAST(DEPTH_M AS DECIMAL(10,3)),2)",
          'STATE':"GATE_STATE='OPEN' OR GATE_STATE='CLOSED'",
          'ORDER':"END_AT>=START_AT",
          'PAIR':"EAST_M IS NOT NULL AND NORTH_M IS NOT NULL",
          'RANGE':"DEPTH_M BETWEEN 0 AND 12",
          'KEY':"COUNT(*) OVER(PARTITION BY SITE_ID,OBS_DAY)=1"}
        oracle=[]
        for key in cases:
            line=next(line for line in sql.splitlines() if line.startswith(f"SELECT 'V_{key}',"))
            raw=re.search(r"\(SELECT 1 AS RID,.*?\) (?:sample_rows|observations|visits)\b",line)
            assert raw,key
            oracle.append(f"SELECT 'O_{key}',RID,CASE WHEN {correct[key]} THEN 0 ELSE 1 END AS BAD_ROW FROM {raw.group()};")
        sql+='\n'.join(oracle)+'\n'
        actual=query(db,sql)
        (out/(db+'.sql')).write_text(sql)
        for i,(key,(label,n,bad)) in enumerate(cases.items()):
            data=lambda tag:[r[1:] for r in actual if r[0]==tag+'_'+key]
            ids=lambda tag:sorted(int(r[0]) for r in data(tag))
            valid,errors=ids('V'),ids('E')
            assert data('S')==[[str(n),str(len(bad))]] and errors==bad and sorted(valid+errors)==list(range(1,n+1)),(key,valid,errors)
            assert sorted((int(r),int(flag)) for r,flag in data('O'))==[(r,int(r in errors)) for r in range(1,n+1)]
            sheet.append([db,label,key,' '.join(map(str,valid)),' '.join(map(str,errors)),n,len(errors),0,oracle[i]])
    assert len(sheet)==41
    write('matrix.csv',sheet)
    print('Quality OK 20 x 2')
if __name__=='__main__':
    if not __debug__: raise RuntimeError('Assertions required')
    if "--inventory" not in sys.argv: matrix()
    inventory()
