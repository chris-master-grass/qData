"""Run project JUnit 4 and 5 tests even on Maven installations using legacy Surefire."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

sys.path.insert(0, 'qa/p2')
import run as compiler

modules = ('att', 'dpp', 'ds', 'mc', 'system')
targets = {f'qdata-module-{name}-biz': 'TEST_'+name for name in modules}
targets['qdata-service-quality'] = 'QUALITY_CP'
compiler.TARGETS.update(targets)
compiler.TARGETS['qdata-server']='SERVER_CP'
compiler.build(['-pl', 'qdata-server,qdata-service-quality', '-am'])
compiler.build(['-f', 'qdata-service-ai/pom.xml'])

for module, key in targets.items():
    cp = os.environ[key]
    root = Path(cp.split(os.pathsep)[0])
    tests = ['--select-class='+'.'.join(path.relative_to(root).with_suffix('').parts)
             for path in sorted(root.rglob('*Test.class')) if '$' not in path.name]
    if not tests:
        raise SystemExit('Missing test classes in '+module)
    print('JUnit', module, flush=True)
    subprocess.run(['java', '-ea', '-cp', sys.argv[1]+os.pathsep+cp,
                    'org.junit.platform.console.ConsoleLauncher', 'execute', '--fail-if-no-tests',
                    '--disable-ansi-colors', '--details=summary', *tests], check=True)

for probe,key in [('OriginsProbe','SERVER_CP'),('ReferenceMappingProbe','QUALITY_CP')]:
    subprocess.run(['java','-ea','-cp',os.environ[key],'qa/release/'+probe+'.java'],check=True)

with tempfile.TemporaryDirectory() as tmp:
    cp = os.environ['AI_CP']
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',tmp,'qa/release/AnalysisProbe.java'],check=True)
    subprocess.run(['java','-ea','-cp',tmp+os.pathsep+cp,
                    'tech.qiantong.qdata.ai.core.service.impl.AnalysisProbe'],check=True)
