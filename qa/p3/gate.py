"""D0 review checks and branch rehearsal. Worktree operations run only inside a temporary repository."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SCOPE = Path(__file__).resolve().parents[3] / "01_过程文件/qdata_scope.py"
D1 = "qdata-ui/src/views/sys/dashboard/metrics.js"
D3 = "qdata-ui/src/views/da/quality/qualityTask/components/rule/referenceRule.vue"


def menu_ids(scripts):
    """Read explicit menu IDs in incremental INSERT ... VALUES statements. Reject unparseable definitions."""
    occupied = {}
    for name, sql in scripts.items():
        for stmt in re.finditer(r'\binsert\s+(?:ignore\s+)?into\s+(?:\w+\.)?(?:system|sys)_menu\b([^;]*)', sql.replace(chr(96),''), re.I):
            body = re.fullmatch(r'\s*\(([^()]*)\)\s*values\s*(.+)',stmt[1],re.I|re.S)
            if not body:
                raise ValueError("menu statement needs review")
            cols = [s.strip().lower() for s in body[1].split(",")]
            if 'menu_id' not in cols:
                raise ValueError("no explicit menu ID")
            pos = cols.index("menu_id")
            values = re.sub(r"'(?:''|[^'])*'", "''", body[2])
            rows = re.findall(r'\(([^()]*)\)', values)
            if not rows or re.sub(r'\([^()]*\)', '', values).strip(" \t\r\n,"):
                raise ValueError("unsupported menu expression")
            for row in rows:
                cells = row.split(",")
                if len(cells)!=len(cols):
                    raise ValueError("menu columns differ")
                key = int(cells[pos].strip().strip("'"))
                if key in occupied:
                    raise ValueError(f"menu {key} already used by {occupied[key]}")
                occupied[key]=name
    return occupied


def rehearsal(repo):
    def git(*cmd):
        return subprocess.check_output(["git","-C",repo,*cmd],text=True,stderr=subprocess.PIPE).strip()

    def commit(branch, path, text):
        git("switch","-c",branch,"base")
        file=repo/path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text)
        git("add",path)
        git("commit","-qm",branch)

    def check(role,branch,ok=True,other=None):
        command=[sys.executable,"-B",str(SCOPE),str(repo),"main",role,branch]
        if other:
            command.extend(["--other",other])
        result=subprocess.run(command,capture_output=True,text=True)
        assert result.returncode==(0 if ok else 1),result.stdout
        print("scope",role,branch,git("rev-parse","--short","main"),"accepted" if ok else "blocked")

    def build():
        return subprocess.run(["node","--input-type=module","--check"],input=(repo/D1).read_text(),
                              text=True,capture_output=True).returncode==0

    git("init","-b","main")
    git("config","user.name","Integration QA")
    git("config","user.email","integration@example.invalid")
    git("commit","--allow-empty","-qm","baseline")
    git("tag","base")
    commit("dashboard",D1,Path(D1).read_text())
    commit("quality",D3,Path(D3).read_text())
    commit("overlap",D1,Path(D1).read_text()+"\n")
    commit("broken",D1,"export const broken = ;")
    check("D3","dashboard",False)
    check("D1","dashboard",False,"overlap")
    check("D1","broken")
    assert not build()
    print("build blocked invalid JS")
    git("switch","main")
    check("D1","dashboard",True,"quality")
    check("D3","quality",True,"dashboard")
    for branch,role in [("dashboard","D1"),("quality","D3")]:
        check(role,branch)
        git("merge","--no-commit","--no-ff",branch)
        assert build()
        if branch=="quality":
            assert (repo/D3).read_bytes()==Path(D3).read_bytes()
        git("commit","-qm","integrate "+branch)
        print("integrated",branch,git("rev-parse","--short","main"))
    check("D1","overlap",False)
    assert git("status","--porcelain")==""


if __name__=="__main__":
    if not __debug__:
        raise SystemExit("Assertions required")
    with tempfile.TemporaryDirectory() as tmp:
        rehearsal(Path(tmp))
    sql="INSERT INTO system_menu(menu_id,menu_name) VALUES(6812,'版本对比'),(6813,'站点质量');"
    assert len(menu_ids({"a":sql}))==2
    try:
        menu_ids({"a":sql,"b":"INSERT INTO system_menu(menu_name,menu_id) VALUES('水位日报',6812);"})
    except ValueError as error:
        assert "6812" in str(error)
        print("blocked duplicate",error)
    else:
        raise AssertionError("duplicate menu accepted")
    print("batch menu changes",menu_ids({str(p):p.read_text() for p in Path('sql/changes').glob('*/mysql/20261224_P1_*_0*.sql')}))
