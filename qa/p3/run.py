"""Run in an independent checkout with JDK 17 and Docker. --dual-db needs the configured read-only clients."""
import os
from pathlib import Path
import subprocess
import sys
import importlib.util

def run(script):
    subprocess.run([sys.executable,'-B',script],check=True)


if __name__ == '__main__':
    if not __debug__:
        raise SystemExit("Assertions required")
    root=Path('qa/p3').resolve()
    spec=importlib.util.spec_from_file_location("p2compile",root.parent/'p2/run.py')
    compiler=importlib.util.module_from_spec(spec)
    spec.loader.exec_module(compiler)
    compiler.TARGETS["qdata-server"]="SERVER_CP"
    run("qa/p3/gate.py")
    if not all(os.getenv(name) for name in compiler.TARGETS.values()):
        compiler.build(["-pl","qdata-server,qdata-service-quality","-am"])
        compiler.build(["-f","qdata-service-ai/pom.xml"])
    os.environ.update(P3_RUN="1",PYTHONPATH=str(root))
    run("qa/p2/acceptance.py")
    history = subprocess.run(["java","-ea","-cp",os.environ["AI_CP"],"qa/p3/HistoryProbe.java"],
                             text=True,capture_output=True)
    if history.returncode:
        raise RuntimeError("HistoryProbe failed")
    print(next(line for line in history.stdout.splitlines() if line.startswith("History OK")))
    if "--dual-db" in sys.argv:
        run("qa/p3/check_quality.py")
