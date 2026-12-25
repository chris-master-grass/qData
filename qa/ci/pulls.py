"""Use labels on the target repository, never a branch name, as the role assignment."""
import json
import os
import sys
from check import git, check

if __name__=='__main__':
    base=git('rev-parse','HEAD')
    requested=int(os.environ['PR'])
    pulls={p['number']:p for page in json.load(open(sys.argv[1])) for p in page
           if p['base']['ref']==os.environ['TARGET']}
    if requested and (requested not in pulls or pulls[requested]['head']['sha']!=os.environ['HEAD_SHA']
                      or pulls[requested]['base']['sha']!=base):
        sys.exit('Candidate or target changed. Revalidate the latest merge.')
    for n,p in pulls.items():
        git('fetch','--no-tags','origin',f'refs/pull/{int(n)}/head')
        if git('rev-parse','FETCH_HEAD')!=p['head']['sha']:
            sys.exit('Concurrent changes detected')
    for n,p in pulls.items():
        if requested and requested!=n: continue
        roles={label['name'] for label in p['labels']} & {f'D{i}' for i in range(7)}
        if len(roles)!=1: sys.exit(f'PR {n} requires exactly one D0–D6 label')
        check(base,p['head']['sha'],roles.pop(),[q['head']['sha'] for m,q in pulls.items() if m!=n])

    # On target pushes, build both the new target and every newly merged candidate.
    candidates=[dict(number=0)]
    if not requested:
        candidates.extend(dict(number=int(n),sha=p['head']['sha']) for n,p in pulls.items())
    with open(os.environ['GITHUB_OUTPUT'],'a') as output:
        print('candidates='+json.dumps(candidates),file=output)
