"""One-time reconciliation of the sealed local project. No credential or approval fixtures."""
import argparse
from pathlib import Path
from tempfile import TemporaryDirectory
import project_data as project
from migrations import require


def initialize(sql, folder):
    state = project.check(folder)
    project.stopped()
    require(len(state['mysql']) == 207 and state['mysql'] == project.checksums(sql)
            and state['mongo'] == project.mongo_counts(project.MONGO), 'Changed or unexpected project')
    with TemporaryDirectory() as temp:
        project.dm_command('backup', Path(temp))
        require(project.sha(Path(temp)/'water.bin') == project.sha(folder/'water.bin'), 'DM8 changed')
    project.connections(sql)
    project.stopped()
    require(state['mysql'] == project.checksums(sql), 'Changed before initialization')
    sql(Path(__file__).with_suffix('.sql').read_text())
    print('Local registrations, rule dimensions and delivery profiles initialized')


def verify(sql):
    checks = [
        ('applied migrations', "SELECT COUNT(*) FROM qa_release_ledger WHERE state='applied'", '18'),
        ('catalogs', """SELECT COUNT(*) FROM mc_db b JOIN da_datasource d ON d.id=b.datasource_id
            WHERE b.del_flag=0 AND d.del_flag=0 AND b.db_type=d.datasource_type AND b.ip=d.ip AND b.port=d.port
            AND BINARY b.datasource_config=BINARY d.datasource_config""", '5'),
        ('live tables', 'SELECT COUNT(*) FROM mc_table WHERE del_flag=0', '41'),
        ('live fields', 'SELECT COUNT(*) FROM mc_column WHERE del_flag=0', '332'),
        ('original field links', """SELECT COUNT(DISTINCT c.id) FROM mc_column c
            JOIN mc_column_log f ON f.column_id=c.id AND BINARY f.column_name=BINARY c.column_name
            JOIN mc_table_log t ON t.id=f.table_id AND t.table_id=c.table_id
            WHERE c.del_flag=0 AND t.snapshot_size IS NULL AND t.id<=41""", '332'),
        ('complete snapshots', """SELECT COUNT(DISTINCT t.id), COUNT(DISTINCT c.id) FROM mc_table t
            JOIN mc_table_log l ON l.table_id=t.id AND l.snapshot_size=t.column_count
            AND l.id=(SELECT MAX(h.id) FROM mc_table_log h WHERE h.table_id=t.id AND h.del_flag=0)
            JOIN mc_column_log f ON f.table_id=l.id JOIN mc_column c ON c.id=f.column_id AND c.table_id=t.id
            AND BINARY f.column_name=BINARY c.column_name AND f.column_type=c.column_type
            WHERE t.del_flag=0 AND l.del_flag=0 AND c.del_flag=0 AND f.del_flag=0""", '41 332'),
        ('repeated collections', """SELECT COUNT(DISTINCT task_id),COUNT(*),SUM(total_count),SUM(update_count)
            FROM (SELECT i.*,ROW_NUMBER() OVER(PARTITION BY task_id ORDER BY id DESC) AS seq
            FROM mc_task_instance i WHERE task_id BETWEEN 1 AND 5) x WHERE seq<=2 AND status='9'
            AND success_count=total_count AND add_count=0 AND del_count=0 AND (seq=2 OR update_count=0)""", '5 10 82 30'),
        ('rules by dimension', """SELECT quality_dim,COUNT(*) FROM att_audit_rule WHERE valid_flag=1
            AND del_flag=0 GROUP BY quality_dim ORDER BY quality_dim""", '1 5 2 3 3 7 4 4 5 1'),
        ('quality objects', """SELECT COUNT(DISTINCT t.id),COUNT(DISTINCT a.id) FROM dpp_quality_task t
            JOIN dpp_quality_task_obj o ON o.task_id=t.id AND o.del_flag=0
            LEFT JOIN da_asset a ON t.asset_flag='1' AND a.id=t.asset_id AND a.del_flag=0
            AND a.datasource_id=o.datasource_id AND UPPER(a.table_name)=UPPER(o.table_name)
            WHERE t.del_flag=0 AND (t.asset_flag='0' OR a.id IS NOT NULL)""", '6 3'),
        ('task dimensions', """SELECT COUNT(*),SUM(e.dimension_type=r.quality_dim) FROM dpp_quality_task_evaluate e
            JOIN dpp_quality_task t ON t.id=e.task_id JOIN att_audit_rule r ON r.code=e.rule_code
            WHERE t.del_flag=0 AND e.del_flag=0 AND r.del_flag=0""", '7 7'),
        ('delivery profiles', """SELECT COUNT(*) FROM da_asset_publication p JOIN da_asset a ON a.id=p.asset_id
            JOIN dg_asset_origin o ON o.asset_id=a.id AND o.resolved=1 WHERE a.del_flag=0 AND a.status='2'
            AND p.delivery_status='ON_REQUEST' AND p.delivery_form='TABLE'""", '14'),
    ]
    for title, statement, expected in checks:
        result = ' '.join(sql(statement).split())
        require(result == expected, title + ' returned ' + result)
        print(title, result)


def check_copy(stack):
    """Authenticated checks on a disposable restore with all source connections disabled."""
    import json
    import subprocess
    admin, guest = stack.roles()

    def get(path):
        response = stack.request(path, admin)
        require(response['code'] == 200, path)
        return response['data']

    totals = get('/system/dashboard/overview?projectId=1&projectCode=152317790975712')['totals']
    require([totals[k]['data']['total'] for k in ('integration','development','job','asset','api')]
            == [14,2,2,14,3], 'Dashboard totals')
    tables = '/mc/table/list?pageNum=1&pageSize=100'
    require(get(tables)['total'] == 41 and get(tables+'&physical=true')['total'] == 30, 'Metadata scopes')
    versions = get('/mc/mcTableLog/list?tableId=32&pageNum=1&pageSize=20')['rows']
    require(len(versions)==2 and versions[0]['snapshotSize']==9 and versions[1]['id']==32,
            'Table 32 history')
    dimensions = {3:['1','2'], 5:['4'], 8:['2'], 9:['4'], 11:['3'], 12:['3']}
    for key, expected in dimensions.items():
        task = get('/dpp/qualityTask/'+str(key))
        require(sorted(r['dimensionType'] for r in task['dppQualityTaskEvaluateRespVOS'])==expected,
                'Quality dimensions '+str(key))
    services = get('/ds/api/list?pageNum=1&pageSize=15')['rows']
    require({r['id']:r['missingReview'] for r in services}=={9:1,10:1,11:1}, 'Pending reviews')
    for key in [1,3,4,15,16,17,18,19,20,21,22,23,24,25]:
        path = f'/da/asset/{key}/publication'
        data = get(path)
        require(data['revision']==1 and data['deliveryStatus']=='ON_REQUEST' and data['displayName']
                and data['description'] and data['status']=='2', 'Delivery profile '+str(key))
        require(stack.request(path,guest)['code']==403, 'Guest publication access')
    subprocess.run(['node','qa/release/browser/handover.mjs'],check=True,text=True,
                   input=json.dumps(dict(main=stack.main,ai=stack.ai,admin=admin)))
    print('Delivered copy dashboard, snapshots, quality tasks, service reviews and 14 profiles OK')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--initialize-from', type=Path, help='Requires the unchanged, rehearsed local backup')
    args = parser.parse_args()
    project.local()
    client = project.client(project.MYSQL)
    if args.initialize_from:
        initialize(client, args.initialize_from)
    else:
        verify(client)
