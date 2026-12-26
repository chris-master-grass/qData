"""From repository root, with MC_CP, DG_CP and AI_CP set to Maven test classpaths."""
from contextlib import ExitStack
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
import json
import os
import secrets
import subprocess
import tempfile
import threading
import time

from baseline import contracts, migrations, trends


def probe(directory, env, cp, name):
    file = Path("qa/p2", name.split(".")[-1] + ".java")
    if not file.exists():
        file = Path("qa/p3",file.name)
    if not file.exists():
        file = Path("qa/p4",file.name)
    subprocess.run(["javac", "-proc:none", "-cp", cp, "-d", directory, file], check=True)
    result = subprocess.run(["java", "-ea", "-cp", directory + os.pathsep + cp, name],
                            env=dict(os.environ, **env), capture_output=True, text=True, timeout=110)
    if result.returncode:
        errors = [line for line in result.stderr.splitlines() if line.startswith(("Exception in thread", "Caused by:", "\tat "))]
        raise RuntimeError(name + " failed\n" + "\n".join(errors[:8]))
    for line in result.stdout.splitlines():
        if line.startswith(("Snapshots OK", "Observation checks passed", "Priority,", "Release A", "Follow-up", "Output OK", "Diff OK","Access OK","P4 OK")):
            print(line)


class Endpoint(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def do_POST(self):
        req=json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        follow='同一天' in req['messages'][-1]['content']
        assert req['stream'] and '2026-12-01' in req['messages'][0 if follow else -1]['content']
        if follow:
            assert '上一轮限定日期' in req['messages'][0]['content'] and 'A 站 3 米' not in str(req)
        assert 'instrument_no' not in str(req) and 'QX-U12' not in str(req)
        plan=json.dumps(dict(table='water_observation',field='water_level_m',operation='MAX' if follow else 'AVG',group='station_code',date='2026-12-01'))
        if '哪个区' in req['messages'][-1]['content']:
            assert 'dimension' in req['messages'][0]['content']
            plan=json.dumps(dict(json.loads(plan),operation='AVG',dimension='district',top=1))
        self.respond(plan)

    def respond(self,plan):
        self.send_response(200)
        self.send_header("Content-Type","text/event-stream");self.end_headers()
        for i,chunk in enumerate([plan[:40],plan[40:]]):
            event=dict(id="resp-986",object="chat.completion.chunk",model="basin-analytics",created=1796100000,choices=[dict(index=0,delta=dict(role="assistant",content=chunk),finish_reason='stop' if i else None)])
            self.wfile.write(('data: '+json.dumps(event)+'\n\n').encode())
        self.wfile.write(b'data: [DONE]\n\n')


def run():
    if not __debug__:
        raise RuntimeError("Assertions must be enabled")
    mc, dg, ai = [os.environ[name + "_CP"] for name in ("MC", "DG", "AI")]
    env = {key: secrets.token_hex(18) for key in ["MYSQL_ROOT_PASSWORD", "P2_PASS", "P2_READER_PASS"]}
    with ExitStack() as stack:
        tmp = stack.enter_context(tempfile.TemporaryDirectory())
        command = ["docker", "run", "--rm", "-d", "--tmpfs", "/var/lib/mysql", "-e", "MYSQL_ROOT_PASSWORD",
                   "-e", "MYSQL_DATABASE=basin", "-p", "127.0.0.1::3306", "mysql:8.0",
                   "--skip-log-bin", "--lower-case-table-names=1", "--innodb-buffer-pool-size=64M"]
        cid = subprocess.check_output(command, text=True, env=dict(os.environ, **env)).strip()
        stack.callback(subprocess.run, ["docker", "stop", "-t", "4", cid], capture_output=True)
        port = subprocess.check_output(["docker", "port", cid, "3306"], text=True).strip().split(":")[-1]
        env["P2_URL"] = f"jdbc:mysql://127.0.0.1:{port}/basin?useSSL=false&allowPublicKeyRetrieval=true"

        def sql(statement):
            proc = subprocess.run(["docker", "exec", "-i", cid, "sh", "-c",
                                   'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -N -uroot --default-character-set=utf8mb4 basin'],
                                  input=statement, text=True, capture_output=True, timeout=30)
            if proc.returncode:
                if "IDENTIFIED BY" in statement:
                    raise RuntimeError("Cannot provision database roles")
                raise RuntimeError(proc.stderr[:300])
            return proc.stdout.strip()

        for attempt in range(80):
            try:
                sql("SELECT 1")
                break
            except RuntimeError:
                if attempt == 79:
                    raise
                time.sleep(1)

        for path in ["qa/p2/before.sql", "qa/p2/basin.sql", "sql/changes/asset-security/mysql/20261225_P1_FIX_26.sql",
                     "sql/changes/asset-security/mysql/20261226_P1_FIX_46.sql",
                     "sql/changes/metadata/mysql/20261224_P1_D2_02.sql", "sql/changes/metadata/mysql/20261224_P1_D2_03.sql",
                     "sql/changes/metadata/mysql/20261225_P1_FIX_29.sql",
                     "sql/changes/metadata/mysql/20261226_P1_FIX_42.sql"]:
            sql(Path(path).read_text())
        sql("ALTER TABLE mc_table_log AUTO_INCREMENT=71001; ALTER TABLE mc_table AUTO_INCREMENT=9101;")
        sql(f"""CREATE USER 'coordinator'@'%' IDENTIFIED BY '{env["P2_PASS"]}';
            GRANT ALL ON basin.* TO 'coordinator'@'%';
            CREATE USER 'basin_report'@'%' IDENTIFIED BY '{env["P2_READER_PASS"]}';
            GRANT SELECT (station_code,obs_date,water_level_m) ON basin.water_observation TO 'basin_report'@'%';""")
        if os.getenv('P1_REPAIR_RUN'):
            import sys
            sys.path.insert(0,str(Path('qa/p4').resolve()))
            from repair import verify_repair
            verify_repair(stack,tmp,env,probe)
            return
        contracts(sql)
        daily = trends(sql)
        if os.environ.get("P2_TRENDS"):
            Path(os.environ["P2_TRENDS"]).write_text(json.dumps(daily) + "\n")
        migrations(sql)
        probe(tmp, env, mc, "SnapshotProbe")
        probe(tmp, env, dg, "PriorityProbe")
        if os.getenv("P3_RUN"):
            from integration import provision
            provision(sql)
            probe(tmp, env, mc, "DiffProbe")
            probe(tmp, env, os.environ["SERVER_CP"], "OutputProbe")
        if os.getenv("P4_RUN"):
            import sys
            sys.path.insert(0,str(Path("qa/p4").resolve()))
            from integrate import verify
            verify(stack,sql,tmp,env,probe)
        server = stack.enter_context(HTTPServer(("127.0.0.1", 0), Endpoint))
        env["P2_ENDPOINT"] = "http://127.0.0.1:" + str(server.server_port)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        stack.callback(server.shutdown)
        probe(tmp, env, ai, "tech.qiantong.qdata.ai.core.service.impl.ObservationProbe")


if __name__ == "__main__":
    run()
