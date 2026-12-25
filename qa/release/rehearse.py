"""Run from qData root. Never targets an existing server. Dumps stay in memory."""
import os
import secrets
import subprocess
import time
from migrations import BASELINE, ROOT, STEPS, Path, preflight, require, rollback, upgrade, verify
from schema import ensure

def rehearse(cid):
    def run(command, data=b''):
        return subprocess.check_output(['docker','exec','-i',cid,'sh','-ec',
            'export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; '+command],input=data,stderr=subprocess.PIPE)

    database='qdata'
    def sql(statement):
        return run('mysql -uroot -h127.0.0.1 --default-character-set=utf8mb4 -N '+database,
                   statement.encode()).decode().strip()

    def fingerprint():
        # Independent of insertion order and auto-increment counters.
        return run('mysqldump -uroot --hex-blob --set-gtid-purged=OFF --no-tablespaces --no-create-info '
                   '--skip-comments --order-by-primary '+database+
                   ' system_user system_role_menu da_asset mc_table mc_table_log ds_api ai_chat_message dpp_quality_log')

    for _ in range(90):
        try:
            if sql('SELECT 1')=='1': break
        except subprocess.CalledProcessError: pass
        time.sleep(1)
    else: raise TimeoutError('MySQL unavailable')
    sql(Path('sql/mysql/initialization/latest初始化.sql').read_text())
    for name in BASELINE: sql((ROOT/name).read_text())
    verify(sql,False)
    require(not ensure(sql) and ensure(sql, True) and ensure(sql, True), 'Baseline upgrade and replay')
    for key in ('FIX_29','FIX_28','FIX_26'):
        path=STEPS[key]
        sql((path.parent/'rollback'/path.name).read_text())
        sql(f"DELETE FROM qa_release_ledger WHERE step='{key}'")
    try: ensure(sql)
    except RuntimeError as e: require('FIX_26 pending' in str(e),'Expected previous P1 installation')
    else: raise AssertionError('Missing field policy accepted')
    require(ensure(sql,True) and ensure(sql),'Existing P1 database upgrade')
    print('FIX-26/28/29 existing P1 upgrade and replay OK')
    path=STEPS['FIX_07']
    sql((path.parent/'rollback'/path.name).read_text())
    sql("DELETE FROM qa_release_ledger WHERE step='FIX_07'")
    try: ensure(sql)
    except RuntimeError as e: require('FIX_07 pending' in str(e),'Expected old P1 database')
    else: raise AssertionError('Missing workflow migration was accepted')
    require(ensure(sql,True) and ensure(sql),'Existing P1 database upgrade')
    print('FIX-07 existing P1 database upgrade and replay OK')
    sql("UPDATE att_audit_rule SET strategy_key='UNAVAILABLE' WHERE code='403' AND del_flag=0")
    try: ensure(sql, True)
    except RuntimeError as e: require('Incorrect bindings' in str(e), 'Expected strategy drift')
    else: raise AssertionError('Strategy drift was accepted')
    sql("UPDATE att_audit_rule SET strategy_key='DAILY_RECONCILE' WHERE code='403' AND del_flag=0")
    rollback(sql)
    print('FIX-01 check, upgrade, replay, drift refusal OK')
    preflight(sql)
    require(upgrade(sql)==list(STEPS) and not upgrade(sql),'Fresh deployment replay failed')
    rollback(sql)
    print('fresh installation, fourteen steps, replay and downgrade OK')
    sql("""INSERT INTO ai_chat_message(conversation_id,user_id,type,content)
        VALUES(4103,1,'1','青溪断面上周的平均水位是多少？'),(4103,1,'2','{"result":"3.20 m"}')""")
    backup=run('mysqldump -uroot --hex-blob --single-transaction --no-tablespaces --set-gtid-purged=OFF qdata')
    before=fingerprint()
    preflight(sql)
    require(upgrade(sql)==list(STEPS) and not upgrade(sql),'History replay failed')
    require(sql('SELECT COUNT(*) FROM ai_chat_message WHERE question_key IS NOT NULL')=='0','Legacy history drift')
    sql("""INSERT INTO ai_chat_message(conversation_id,user_id,type,content)
        VALUES(4103,1,'1','{"requestId":"archive-check"}')""")
    try: rollback(sql)
    except RuntimeError as exc:
        if 'Archive new data' not in str(exc): raise
    else: raise AssertionError('Unsafe rollback accepted')
    verify(sql,True)
    sql("DELETE FROM ai_chat_message WHERE conversation_id=4103 AND question_key='archive-check'")
    rollback(sql)
    require(before==fingerprint(),'Protected rows changed during downgrade')
    print('historical upgrade, replay, stop before destructive rollback and eight-table comparison OK')
    sql('CREATE DATABASE restored')
    database='restored'
    run('mysql -uroot --binary-mode --default-character-set=utf8mb4 restored',backup)
    verify(sql,False)
    require(before==fingerprint(),'Restored rows differ')
    preflight(sql)
    require(upgrade(sql)==list(STEPS),'Restored database upgrade failed')
    print('restore into separate schema, eight-table comparison and re-upgrade OK')

if __name__=='__main__':
    cid=subprocess.check_output(['docker','run','-d','--rm','--network=none','--tmpfs','/var/lib/mysql',
        '-e','MYSQL_ROOT_PASSWORD','-e','MYSQL_DATABASE=qdata','mysql:8.0','--skip-log-bin',
        '--event-scheduler=OFF','--lower-case-table-names=1','--character-set-server=utf8mb4',
        '--collation-server=utf8mb4_general_ci'],env=dict(os.environ,MYSQL_ROOT_PASSWORD=secrets.token_hex(20)),
        text=True).strip()
    try:
        rehearse(cid)
    except subprocess.CalledProcessError as error:
        raise RuntimeError(error.stderr.decode()[:180]) from None
    finally:
        subprocess.run(['docker','stop',cid],check=True,stdout=subprocess.DEVNULL)
