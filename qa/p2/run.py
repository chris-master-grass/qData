"""Run in a disposable checkout from the root of qData using JDK 17, Maven and Docker."""
import os
from pathlib import Path
import subprocess
import sys

TARGETS = {
    "qdata-module-mc-biz": "MC_CP",
    "qdata-module-dg-biz": "DG_CP",
    "qdata-ai-server": "AI_CP",
    "qdata-service-quality": "QUALITY_CP",
}


def classpaths(lines):
    result = {}
    for line in lines:
        if "classpathElements = [" not in line and "testPath = [" not in line:
            continue
        entries = line.split(" = [", 1)[1].strip()[:-1].split(", ")
        if entries[0].endswith("/test-classes"):
            name = Path(entries[0]).parents[1].name
            if name in TARGETS:
                result[TARGETS[name]] = os.pathsep.join(entries)
    return result


def build(options):
    # Keep Maven debug output in memory only. Never publish settings or build logs.
    command = ["mvn", "-B", "-X", "-Dstyle.color=never", *options, "test-compile"]
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True) as proc:
        os.environ.update(classpaths(proc.stdout))
        if proc.wait():
            raise SystemExit("Build failed. Run Maven test-compile without debug to see errors.")


if __name__ == "__main__":
    if not all(os.getenv(name) for name in TARGETS.values()):
        build(["-pl", "qdata-server,qdata-service-quality", "-am"])
        build(["-f", "qdata-service-ai/pom.xml"])
    subprocess.run([sys.executable, "-B", "qa/p2/acceptance.py"], check=True)
    if "--dual-db" in sys.argv:
        subprocess.run([sys.executable, "-B", "qa/p2/check_records.py"], check=True)
