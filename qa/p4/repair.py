"""Run only inside the temporary MySQL fixture. MongoDB is bound to loopback with random credentials."""
import os
import secrets
import subprocess
import time

def verify_repair(stack, tmp, env, probe):
    secret = secrets.token_hex(24)
    mongo = subprocess.check_output(['docker','run','--rm','-d','-p','127.0.0.1::27017',
        '-e','MONGO_INITDB_ROOT_USERNAME=qcheck','-e','MONGO_INITDB_ROOT_PASSWORD',
        os.environ.get('QDATA_MONGO_IMAGE','mongo:4.4')], text=True,
        env=dict(os.environ, MONGO_INITDB_ROOT_PASSWORD=secret)).strip()
    stack.callback(subprocess.run,['docker','stop','-t','5',mongo],capture_output=True)
    port = subprocess.check_output(['docker','port',mongo,'27017'],text=True).strip().split(':')[-1]
    for _ in range(60):
        if not subprocess.run(['docker','exec',mongo,'sh','-ec',
            'mongo --quiet -u qcheck -p "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin '
            '--eval "db.adminCommand({ping:1})"'],capture_output=True).returncode:
            break
        time.sleep(1)
    else:
        raise TimeoutError("Mongo not ready")
    env=dict(env, P1_MONGO=f'mongodb://qcheck:{secret}@127.0.0.1:{port}/quality_check?authSource=admin')
    probe(tmp,env,os.environ['QUALITY_CP'],'RepairProbe')
