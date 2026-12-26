"""Check a running project's MySQL schema. Only --apply changes an existing baseline."""
import argparse
import re
import subprocess
from migrations import BASELINE, ROOT, STEPS, require, sha256, verify, preflight, upgrade, EXTENSIONS


def check_files():
    import csv
    from pathlib import Path
    with Path('qa/release/evidence/migrations.csv').open(encoding='utf-8-sig') as f:
        manifest = list(csv.reader(f))[1:]
    require([row[1] for row in manifest] == list(STEPS), 'Migration order changed')
    for _, key, name, digest, back, back_digest in manifest:
        require(str(STEPS[key]) == name and sha256(Path(name).read_bytes()).hexdigest() == digest,
                'Migration changed: ' + key)
        if back.endswith('.sql'):
            require(sha256(Path(back).read_bytes()).hexdigest() == back_digest, 'Rollback changed: ' + key)
    sources = [line.split()[-1].rstrip(';') for line in Path('dev/03-phase1.sql').read_text().splitlines()
               if line.startswith('SOURCE ')]
    require(sources == ['/opt/qdata/' + str(p.relative_to(ROOT))
                        for p in [*(ROOT / item for item in BASELINE), *STEPS.values()]], 'Dev SQL order drift')


def inspect(sql):
    installed = sql("""SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema=DATABASE() AND table_name='ds_output_review'""") == '1'
    verify(sql, installed)
    ready = {key: check(sql) for key,check in EXTENSIONS.items()}
    require(not any(v for k,v in ready.items() if k!='FIX_37') or installed, "Missing review schema")
    if installed:
        # Validate the bindings as well as their total. A swapped key can silently run a different check.
        for key, path in STEPS.items():
            if key.startswith('D3_'):
                pairs = re.findall(r"WHEN '(\d+)' THEN '([A-Z_]+)'", path.read_text())
                require(len(pairs) == 4, 'Unknown rule script layout')
                values = ','.join("('%s','%s')" % pair for pair in pairs)
                require(sql("SELECT COUNT(*) FROM att_audit_rule WHERE valid_flag=1 AND del_flag=0 "
                            "AND (code,strategy_key) IN (" + values + ")") == '4', 'Incorrect bindings ' + key)
        require(sql("""SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE()
            AND table_name='ds_output_review' AND column_name IN ('api_id','api_version','source_id',
            'config_snapshot','request_snapshot','response_snapshot','field_mapping','policy_version',
            'reviewer_id','approved_at','enabled')""") == '11', 'Incomplete API review schema')
    if sql("""SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
               AND table_name='qa_release_ledger'""") == '1':
        for key, path in STEPS.items():
            record = sql(f"SELECT digest,state FROM qa_release_ledger WHERE step='{key}'")
            if key=='FIX_37' and not record:
                # A validated standalone catalog still needs a ledger entry on --apply.
                continue
            expected = [sha256(path.read_bytes()).hexdigest(), 'applied'] if installed and ready.get(key,True) else []
            require(record.split() == expected, 'Incomplete or changed migration ' + key)
    return installed


def ensure(sql, apply=False):
    check_files()
    if inspect(sql):
        pending = [key for key,check in EXTENSIONS.items() if not check(sql)]
        ledger = sql("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='qa_release_ledger'") == "1"
        if ledger and 'FIX_37' not in pending and not sql("SELECT step FROM qa_release_ledger WHERE step='FIX_37'"):
            pending.insert(0,'FIX_37')
        if not pending: return True
        if not apply:
            raise RuntimeError(pending[0]+" pending. Back up and stop writers before --apply")
        for key in pending:
            path = STEPS[key]
            if ledger:
                sql(f"INSERT INTO qa_release_ledger VALUES('{key}','{sha256(path.read_bytes()).hexdigest()}','running')")
            sql(path.read_text())
            require(EXTENSIONS[key](sql), "Missing "+key)
            if ledger:
                sql(f"UPDATE qa_release_ledger SET state='applied' WHERE step='{key}'")
        return inspect(sql)
    if not apply:
        return False
    preflight(sql)
    upgrade(sql)
    return inspect(sql)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('container', help='MySQL 8 Docker container for the qdata schema')
    parser.add_argument('--apply', action='store_true', help='Only after backup and stopping all writers')
    args = parser.parse_args()
    if not re.fullmatch('[a-zA-Z0-9][a-zA-Z0-9_.-]*', args.container):
        parser.error('Invalid container name')

    def run(statement):
        command = 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot -N --default-character-set=utf8mb4 qdata'
        if not args.apply:
            command += ' --init-command="SET SESSION TRANSACTION READ ONLY"'
        result = subprocess.run(['docker','exec','-i',args.container,'sh','-ec',command],
                                input=statement, text=True, capture_output=True)
        require(result.returncode == 0, 'MySQL command failed, check connection and migration ledger')
        return result.stdout.strip()

    try:
        if not ensure(run, args.apply):
            raise SystemExit('BASELINE: 8 rules. Stop writers and back up before upgrade.')
        print('P1 ready: 20 strategies, indexes, API mapping, catalog, header history, scoped policy and workflow keys verified')
    except RuntimeError as exc:
        raise SystemExit('STOP: ' + str(exc))
