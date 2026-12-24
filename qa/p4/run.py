"""Run from a disposable checkout. Optional --dual-db reads the local DM8 and MySQL baselines."""
import importlib.util
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory

if __name__=='__main__':
    if not __debug__: raise SystemExit("Assertions required")
    if len(sys.argv)<2 or sys.argv[1].startswith("-"):
        raise SystemExit("python3 -B qa/p4/run.py OUTPUT_DIRECTORY [--dual-db]")
    spec=importlib.util.spec_from_file_location("compiler",Path("qa/p2/run.py"))
    compiler=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(compiler)
    compiler.TARGETS["qdata-server"]="SERVER_CP"
    if not all(os.getenv(key) for key in compiler.TARGETS.values()):
        compiler.build(["-pl","qdata-server,qdata-service-quality","-am"])
        compiler.build(["-f","qdata-service-ai/pom.xml"])
    out=Path(sys.argv[1]).resolve()
    out.mkdir(exist_ok=False)
    dual='--dual-db' in sys.argv
    if dual:
        subprocess.run([sys.executable,'-B','qa/p4/reconcile.py',out],check=True)
    with TemporaryDirectory() as tmp:
        cp=os.environ['SERVER_CP']
        subprocess.run(['javac','-proc:none','-cp',cp,'-d',tmp,'qa/p4/CatalogProbe.java','qa/p4/PreviewProbe.java'],check=True)
        subprocess.run(['java','-ea','-cp',tmp+os.pathsep+cp,'PreviewProbe'],check=True)
        data=Path(tmp)/'run.json'
        os.environ.update(P4_RUN='1',P4_CALLS=str(out/'calls.csv'),P4_REPORT=str(data),P4_BEST=str(out/'answer.json'),
            P3_DETAIL=str(out/'levels.xlsx'),P3_XLSX=str(out/'export.xlsx'))
        subprocess.run([sys.executable,'-B','qa/p3/run.py']+(['--dual-db'] if dual else []),check=True)
        subprocess.run(['node','qa/p4/report.mjs',data,out/'quality-7402.xlsx'],check=True)
