"""Isolated MySQL acceptance only. Run with a single writer and all application services stopped."""
from hashlib import sha256
from pathlib import Path

ROOT=Path("sql/changes")
BASELINE=("asset-security/mysql/phase2.sql","asset-security/mysql/phase2-sample.sql",
          "asset-security/mysql/phase3.sql","dashboard/mysql/20261223_D1_002_job_view.sql",
          "data-service/mysql/20261223_D4_001_water_level_apis.sql",
          "data-service/mysql/20261223_D4_002_demo_limits.sql")
PLAN=[
    ("asset-security","D6_02"), ("metadata","D2_02"), ("metadata","D2_03"),
    ("data-quality","D3_01"), ("data-quality","D3_02"), ("data-quality","D3_03"),
    ("ai","D5_03"), ("asset-security","D6_03"), ("data-service","D4_02"),
    ("asset-security","D6_02_enable")]
STEPS={name:ROOT/module/"mysql"/("20261224_P1_"+name+".sql") for module,name in PLAN}

STEPS['FIX_07']=ROOT/'data-service/mysql/20261225_P1_FIX_07.sql'

STEPS['FIX_26']=ROOT/'asset-security/mysql/20261225_P1_FIX_26.sql'
STEPS['FIX_28']=ROOT/'metadata/mysql/20261225_P1_FIX_28.sql'
STEPS['FIX_29']=ROOT/'metadata/mysql/20261225_P1_FIX_29.sql'

STEPS['FIX_37']=ROOT/'ai/mysql/20261225_analysis_dataset.sql'
STEPS['FIX_42']=ROOT/'metadata/mysql/20261226_P1_FIX_42.sql'
STEPS['FIX_46']=ROOT/'asset-security/mysql/20261226_P1_FIX_46.sql'
STEPS['FIX_49']=ROOT/'asset-security/mysql/20261226_P1_FIX_49.sql'

def catalog_ready(sql):
    # A previously installed optional catalog can be adopted only if both tables match.
    shape=sql("""SELECT
      (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
        AND table_name IN ('ai_analysis_dataset','ai_analysis_role')),
      (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND is_nullable='NO'
        AND ((table_name='ai_analysis_dataset' AND
          ((column_name IN ('id','project_id','datasource_id') AND data_type='bigint')
          OR (column_name='name' AND data_type='varchar' AND character_maximum_length=100)
          OR (column_name='definition' AND data_type='json')
          OR (column_name='valid_flag' AND data_type='tinyint' AND column_default='0')))
          OR (table_name='ai_analysis_role' AND column_name IN ('dataset_id','role_id') AND data_type='bigint'))),
      GROUP_CONCAT(CONCAT(table_name,'.',index_name,'.',column_name) ORDER BY table_name,index_name,seq_in_index)
      FROM information_schema.statistics WHERE table_schema=DATABASE()
        AND table_name IN ('ai_analysis_dataset','ai_analysis_role') AND index_name IN ('PRIMARY','idx_analysis_project')""").split()
    expected=['2','8','ai_analysis_dataset.idx_analysis_project.project_id,ai_analysis_dataset.idx_analysis_project.datasource_id,'
             'ai_analysis_dataset.PRIMARY.id,ai_analysis_role.PRIMARY.dataset_id,ai_analysis_role.PRIMARY.role_id']
    require(shape in (['0','0','NULL'],expected),'Incomplete or incompatible analysis catalog')
    return shape==expected

def headers_ready(sql):
    shape=sql("""SELECT COUNT(*),(SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
         AND table_name='mc_table_header_event'),
        (SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
         WHERE table_schema=DATABASE() AND table_name='mc_table_header_event'
         AND index_name='uq_header_instance' AND non_unique=0)
        FROM information_schema.columns WHERE table_schema=DATABASE() AND
        ((table_name='mc_table' AND
           ((column_name='last_collected_at' AND data_type='datetime' AND datetime_precision=6 AND is_nullable='YES')
            OR (column_name='header_pending' AND data_type='tinyint' AND is_nullable='NO' AND column_default='0')))
         OR (table_name='mc_table_header_event' AND column_name IN
            ('id','table_id','task_id','instance_id','old_kind','new_kind','old_comment','new_comment','recorded_at')))""").split()
    require(shape in (['0','0','NULL'],['11','1','table_id,instance_id']),'Partial metadata header migration')
    return shape[0]=='11'

def publication_ready(sql):
    columns=sql('''SELECT GROUP_CONCAT(column_name ORDER BY ordinal_position) FROM information_schema.columns
        WHERE table_schema=DATABASE() AND table_name='da_asset_publication' ''')
    if columns=='NULL': return False
    require(columns=='asset_id,category_id,display_name,update_frequency,delivery_status,delivery_form,description,revision,changed_by,changed_at'
            and sql('''SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
            WHERE table_schema=DATABASE() AND table_name='da_asset_publication' AND index_name='PRIMARY' ''')=='asset_id',
            'Partial publication migration')
    return True

def scoped_policy_ready(sql):
    shape=sql("""SELECT COUNT(*),(SELECT COUNT(*) FROM information_schema.views WHERE table_schema=DATABASE()
         AND table_name IN ('dg_asset_origin','dg_scoped_field_policy') AND security_type='INVOKER')
         FROM information_schema.columns WHERE table_schema=DATABASE() AND
        ((table_name='dg_asset_origin' AND column_name IN ('asset_id','source_id','table_name','resolved',
           'database_name','schema_name','default_db','default_schema')) OR
         (table_name='dg_scoped_field_policy' AND column_name IN ('source_id','database_name','schema_name',
           'table_name','column_name','asset_id','resolved','default_scope','policy_category')))""").split()
    require(shape in (['0','0'],['17','2']),'Partial scoped field policy')
    return shape[0]=='17'

def field_policy_ready(sql):
    fields=sql("""SELECT GROUP_CONCAT(column_name ORDER BY ordinal_position)
        FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='dg_field_policy'""")
    require(fields in ['NULL','source_id,table_name,column_name,policy_category'], 'Partial field policy')
    if fields=='NULL': return False
    require(sql("""SELECT COUNT(*) FROM information_schema.views WHERE table_schema=DATABASE()
        AND table_name='dg_field_policy' AND security_type='INVOKER'""")=='1','Invalid field policy view')
    return True

def callback_ready(sql):
    shape=sql("""SELECT (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
        AND table_name='mc_task_instance' AND column_name='workflow_instance_id'
        AND data_type='bigint' AND is_nullable='YES'),
        GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
        WHERE table_schema=DATABASE() AND table_name='mc_task_instance'
        AND index_name='uq_mc_workflow' AND non_unique=0""").split()
    require(shape in [['0','NULL'],['1','task_id,workflow_instance_id']], 'Partial callback migration')
    return shape[0]=='1'

def workflow_ready(sql):
    shape=sql('''SELECT
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
            AND table_name='ds_output_event' AND column_name IN ('id','api_id','api_version','source_id',
            'policy_version','field_mapping','action','actor_id','created_at','config_snapshot',
            'request_snapshot','response_snapshot')),
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
            AND table_name='ds_api_log' AND column_name IN ('request_id','policy_version')),
        (SELECT COUNT(*) FROM system_menu WHERE perms='ds:api:review'),
        (SELECT COUNT(DISTINCT index_name) FROM information_schema.statistics WHERE table_schema=DATABASE()
            AND table_name='ds_api_log' AND index_name IN ('uq_ds_request','ix_ds_policy'))''').split()
    require(shape in [['0','0','0','0'],['12','2','1','2']], 'Partial API workflow migration')
    return shape[0]=='12'

def collection_ready(sql):
    count=sql("""SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND
        ((table_name='mc_task' AND column_name IN ('object_types','sync_actions','missing_action'))
         OR (table_name='mc_table' AND column_name IN ('object_kind','missing_status')))""")
    require(count in ('0','5'),'Partial collection policy migration')
    return count=='5'

EXTENSIONS={'FIX_07':workflow_ready,'FIX_26':field_policy_ready,'FIX_28':callback_ready,'FIX_29':collection_ready,
            'FIX_37':catalog_ready,'FIX_42':headers_ready,'FIX_46':scoped_policy_ready,'FIX_49':publication_ready}

def require(condition, message):
    if not condition: raise RuntimeError(message)

def preflight(sql):
    catalog_ready(sql)
    headers_ready(sql)
    scoped_policy_ready(sql)
    publication_ready(sql)
    require(sql("SELECT COUNT(*) FROM dg_desensitize_whitelist WHERE del_flag=0 AND valid_flag=1")=="0",
            "Stop. Downgrade would disable existing whitelist entries.")
    require(sql("SELECT COUNT(*) FROM dg_desensitize_rule WHERE replace_rule='NULL'")=="0","Incompatible legacy policy")
    require(sql("SELECT COUNT(*) FROM att_audit_rule WHERE del_flag=0 AND valid_flag=1")=="8","Unexpected policy baseline")
    require(sql("SELECT COUNT(*) FROM system_dict_data WHERE dict_type='dg_application_scene' AND dict_value='3'")=="0",
            "Review existing API scene before applying")
    require(sql("""SELECT COUNT(*) FROM (SELECT 1 FROM mc_table_log
        WHERE instance_id IS NOT NULL AND task_id IS NOT NULL AND db_id IS NOT NULL AND table_name IS NOT NULL
        GROUP BY instance_id,task_id,db_id,table_name HAVING COUNT(*)>1) x""")=="0","Conflicting snapshot keys")
    sql("""CREATE TABLE IF NOT EXISTS qa_release_ledger (
        step VARCHAR(40) PRIMARY KEY, digest CHAR(64) NOT NULL, state VARCHAR(12) NOT NULL)""")

def verify(sql, upgraded):
    expected=20 if upgraded else 8
    result=sql("""SELECT COUNT(*),COUNT(DISTINCT code),COUNT(DISTINCT strategy_key)
        FROM att_audit_rule WHERE del_flag='0' AND valid_flag='1'""").split()
    require(result==[str(expected)]*3, "Strategy count/key mismatch "+str(result))
    columns=sql("""SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND
        (table_name,column_name) IN (('mc_table_log','snapshot_size'),('mc_table','released_log_id'),
        ('mc_table','released_version'),('ai_chat_message','question_key'),('dg_desensitize_rule','effective_from'),
        ('dg_desensitize_rule','effective_until'),('dg_desensitize_whitelist','preview_approved'))""")
    require(int(columns)==(7 if upgraded else 0),"Unexpected columns")
    indexes=sql("""SELECT GROUP_CONCAT(DISTINCT index_name ORDER BY index_name)
        FROM information_schema.statistics WHERE table_schema=DATABASE()
        AND index_name IN ('uq_rule_category','ix_rule_resolution','uq_mc_snapshot_run','uq_ai_question')""")
    require(indexes==("ix_rule_resolution,uq_ai_question,uq_mc_snapshot_run" if upgraded else "uq_rule_category"),"Index drift")
    require(sql("""SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
        AND table_name='ds_output_review'""")==str(int(upgraded)), "Review table drift")
    require(sql("SELECT COUNT(*) FROM system_dict_data WHERE dict_type='dg_application_scene' AND dict_value='3'")==str(int(upgraded)), "Scene drift")

def upgrade(sql):
    applied=[]
    for key,path in STEPS.items():
        digest=sha256(path.read_bytes()).hexdigest()
        row=sql(f"SELECT digest,state FROM qa_release_ledger WHERE step='{key}'")
        if row:
            require(row.split()==[digest,"applied"], "Incomplete or changed migration "+key)
            continue
        sql(f"INSERT INTO qa_release_ledger VALUES('{key}','{digest}','running')")
        result=sql(path.read_text())
        if key.startswith("D3_"): require(result.split()==["4","4"],"Strategy preconditions failed "+key)
        sql(f"UPDATE qa_release_ledger SET state='applied' WHERE step='{key}'")
        applied.append(key)
    verify(sql,True)
    for key,check in EXTENSIONS.items(): require(check(sql),"Missing "+key)
    return applied

def rollback(sql):
    verify(sql,True)
    for key,check in EXTENSIONS.items(): require(check(sql),"Missing "+key)
    for table in ('da_asset_publication','ai_analysis_role','ai_analysis_dataset','mc_table_header_event'):
        require(sql('SELECT COUNT(*) FROM '+table)=='0','Archive new data and stop writers before rollback')
    require(sql('SELECT COUNT(*) FROM mc_table WHERE header_pending<>0 OR last_collected_at IS NOT NULL')=='0',
            'Archive new data and stop writers before rollback')
    if collection_ready(sql):
        require(sql("SELECT COUNT(*) FROM mc_task WHERE object_types IS NOT NULL OR sync_actions IS NOT NULL OR missing_action IS NOT NULL")=='0'
                and sql("SELECT COUNT(*) FROM mc_table WHERE missing_status<>0 OR object_kind IS NOT NULL")=='0',
                "Archive new data and stop writers before rollback")
    # DDL implicitly commits. Refuse destructive downgrade before the first change.
    for statement in [
        "SELECT COUNT(*) FROM mc_task_instance WHERE workflow_instance_id IS NOT NULL",
        "SELECT COUNT(*) FROM ds_output_event",
        "SELECT COUNT(*) FROM ds_api_log WHERE request_id IS NOT NULL OR policy_version IS NOT NULL",
        "SELECT COUNT(*) FROM system_role_menu r JOIN system_menu m ON m.menu_id=r.menu_id WHERE m.perms='ds:api:review'",
        "SELECT COUNT(*) FROM ds_output_review",
        "SELECT COUNT(*) FROM ai_chat_message WHERE question_key IS NOT NULL",
        "SELECT COUNT(*) FROM mc_table WHERE released_log_id IS NOT NULL OR released_version IS NOT NULL",
        "SELECT COUNT(*) FROM mc_table_log WHERE snapshot_size IS NOT NULL",
        "SELECT COUNT(*) FROM dg_desensitize_whitelist WHERE preview_approved=1 OR (valid_flag=1 AND del_flag=0)",
        "SELECT COUNT(*) FROM dg_desensitize_rule WHERE replace_rule='NULL' OR effective_from IS NOT NULL OR effective_until IS NOT NULL",
        "SELECT COUNT(*) FROM (SELECT 1 FROM dg_desensitize_rule WHERE del_flag=0 GROUP BY data_category_id HAVING COUNT(*)>1) d"]:
        require(sql(statement)=="0","Archive new data and stop writers before rollback")
    for key,path in STEPS.items():
        require(sql(f"SELECT digest,state FROM qa_release_ledger WHERE step='{key}'").split()==
                [sha256(path.read_bytes()).hexdigest(),"applied"],"History drift "+key)
    for key,path in reversed(list(STEPS.items())):
        if key=="D6_02_enable": continue  # Restored by D6_02 under its own conflict guard.
        result=sql((path.parent/"rollback"/path.name).read_text())
        if key.startswith("D3_"): require(result.split()[:1]==["4"],"Rule rollback failed "+key)
        sql(f"DELETE FROM qa_release_ledger WHERE step='{key}'")
    sql("DELETE FROM qa_release_ledger WHERE step='D6_02_enable'")
    verify(sql,False)
