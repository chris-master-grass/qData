"""Exercise reference mappings on two new disposable databases, never on a project connection."""
from contextlib import ExitStack
import os
import secrets
import subprocess
import time
import sys
import tempfile

from build import compile_apps


def start(cleanup, env, image, port, options):
    cid = subprocess.check_output(
        ['docker', 'run', '--rm', '--pull=never', '-d', '-p', f'127.0.0.1::{port}', *options, image],
        text=True, env=env).strip()
    cleanup.callback(subprocess.run, ['docker', 'stop', '-t', '10', cid], check=True, stdout=subprocess.DEVNULL)
    binding = subprocess.check_output(['docker', 'port', cid, str(port)], text=True)
    return cid, str(int(binding.strip().split(':')[-1]))


def run():
    image = os.environ['QDATA_DM_IMAGE']
    if not os.environ.get('QA_QUALITY_CP') or '--analysis' in sys.argv and not os.environ.get('QA_AI_CP'):
        compile_apps()
    env = dict(os.environ, SYSDBA_PWD='Rq4'+secrets.token_hex(10),
               SYSAUDITOR_PWD='Qk6'+secrets.token_hex(10), MYSQL_ROOT_PASSWORD=secrets.token_hex(18))
    with ExitStack() as cleanup:
        dm, env['PEER_DM_PORT'] = start(cleanup, env, image, 5236,
            ['--shm-size=512m', '-e', 'SYSDBA_PWD', '-e', 'SYSAUDITOR_PWD', '-e', 'BUFFER=128',
             '-e', 'CHARSET=1', '-e', 'CASE_SENSITIVE=1'])
        mysql, env['PEER_MY_PORT'] = start(cleanup, env, 'mysql:8.0', 3306,
            ['-e', 'MYSQL_ROOT_PASSWORD', '-e', 'MYSQL_DATABASE=basin'])
        for _ in range(120):
            logs = subprocess.check_output(['docker', 'logs', dm], stderr=subprocess.STDOUT)
            if b'SYSTEM IS READY' in logs and subprocess.run(
                ['docker', 'exec', mysql, 'sh', '-ec',
                 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -h127.0.0.1 -uroot basin -e "SELECT 1"'],
                capture_output=True).returncode == 0:
                break
            time.sleep(2)
        else:
            raise TimeoutError('Reference database startup')
        if '--analysis' in sys.argv:
            env['REPORT_PASSWORD']='Qx8'+secrets.token_hex(10)
            tmp=cleanup.enter_context(tempfile.TemporaryDirectory())
            cp=env['QA_AI_CP']
            subprocess.run(['javac','-proc:none','-cp',cp,'-d',tmp,'qa/release/AnalysisDialectProbe.java'],check=True)
            subprocess.run(['java','-ea','-cp',tmp+os.pathsep+cp,
                     'tech.qiantong.qdata.ai.core.service.impl.AnalysisDialectProbe'],env=env,check=True)
            return
        subprocess.run(['java', '-ea', '-cp', env['QA_QUALITY_CP'],
                        'qa/release/ReferenceMappingProbe.java', '--live'], check=True, env=env)


if __name__ == '__main__':
    run()
