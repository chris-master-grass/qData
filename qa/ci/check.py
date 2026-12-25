"""Read-only pull request scope check. Load this script and rules from the target commit."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import unicodedata


def expand(pattern):
    if pattern.startswith(("U/", "Q/", "QT/")):
        key, tail = pattern.split("/", 1)
        root = "qdata-ui/src" if key == "U" else (
            "qdata-service-quality/src/" + ("test" if key == "QT" else "main")
            + "/java/tech/qiantong/qdata/quality")
        pattern = root + "/" + tail
    match = re.match(r"([JTRM])\(([a-z]+)\)/", pattern)
    if match:
        kind, module = match.groups()
        root = f"qdata-module-{module}/qdata-module-{module}-biz/src/"
        if kind in "JT":
            root += ("main" if kind == "J" else "test") + f"/java/tech/qiantong/qdata/module/{module}/"
        else:
            root += "main/resources/" + ("mapper/" if kind == "M" else "")
        pattern = root + pattern[match.end():]
    pattern = pattern.replace("/L/", "/{controller/admin,convert,dal/dataobject,dal/mapper,service}/")
    group = re.search(r"\{([^{}]+)\}", pattern)
    if group:
        for item in group[1].split(","):
            yield from expand(pattern[:group.start()] + item + pattern[group.end():])
        return
    if not re.fullmatch(r"[a-zA-Z0-9_.*\-/]+", pattern):
        raise ValueError(f"无法识别规则 {pattern!r}")
    parts = re.split(r"(\*\*/|\*\*|\*)", pattern)
    wildcard = {"**/": "(?:.*/)?", "**": ".*", "*": "[^/]*"}
    yield "".join(wildcard.get(p, re.escape(p)) for p in parts)


def git(*args):
    return subprocess.check_output(['git', *args]).decode().strip('\n')


def changes(base, head):
    ancestor = git('merge-base', base, head)
    return set(git('diff','--name-only','--no-renames','-z',ancestor,head,'--').split('\0'))-{''}


def check(base, head, role, others):
    policy = json.loads(Path(__file__).with_name('owners.json').read_text())
    if role not in ['D0', *policy]:
        raise ValueError('Assign exactly one D0–D6 review label')
    def matches(file, patterns):
        return any(re.fullmatch(regex,file) for p in patterns for regex in expand(p))
    def normalize(path):
        return unicodedata.normalize('NFC',path).casefold()
    paths = changes(base, head)
    if not paths:
        raise ValueError('Empty candidate')
    touched = changes(head, base)
    for ref in others:
        touched.update(changes(base,ref))
    occupied = {normalize(p) for p in touched}
    for path in sorted(paths):
        owners = [key for key,rules in policy.items()
                  if matches(path,[p for p in rules if not p.startswith('!')])
                  and not matches(path,[p[1:] for p in rules if p.startswith('!')])]
        if (owners or ['D0']) != [role]:
            raise ValueError(f'{path!r} belongs to {owners or ["D0"]}')
        key = normalize(path)
        if any(key==x or key.startswith(x+'/') or x.startswith(key+'/') for x in occupied):
            raise ValueError(f'Overlapping changes to {path!r}')
        modes = {line.split()[0] for rev in (git('merge-base',base,head),head)
                 for line in git('ls-tree',rev,'--',':(literal)'+path).splitlines() if line}
        if len(modes)!=1 or not modes <= {'100644','100755'}:
            raise ValueError('Unexpected mode '+repr(path))
    print(role,len(paths),'files checked against',base)


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    for arg in ('base','head','role'): parser.add_argument(arg)
    parser.add_argument('others',nargs='*')
    check(**vars(parser.parse_args()))
