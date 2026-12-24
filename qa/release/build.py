"""Derive the actual application classpaths without persisting Maven debug settings."""
import os
from pathlib import Path
import subprocess

TARGETS={'qdata-server':'QA_MAIN_CP','qdata-service-quality':'QA_QUALITY_CP','qdata-ai-server':'QA_AI_CP'}

def scan(lines):
    for line in lines:
        if 'compilePath = [' not in line and 'classpathElements = [' not in line: continue
        files=line.split(' = [',1)[1].strip()[:-1].split(', ')
        if not files[0].endswith('/target/classes'): continue
        key=TARGETS.get(Path(files[0]).parents[1].name)
        if key: os.environ[key]=os.pathsep.join(files)

def compile_apps():
    if all(os.getenv(key) for key in TARGETS.values()): return
    for options in (['-pl','qdata-server,qdata-service-quality','-am'],['-f','qdata-service-ai/pom.xml']):
        with subprocess.Popen(['mvn','-B','-X','-Dstyle.color=never',*options,'test-compile'],
                              stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True) as proc:
            scan(proc.stdout)
            if proc.wait(): raise SystemExit('Build failed. Inspect test-compile without debug output.')
