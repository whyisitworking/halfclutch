import coach as C, json, sys
from collections import Counter
from drives import DRIVES
rows=json.load(open('marks.json')); D={}
for x in DRIVES: d,ms,P,_=C.coach(x); D[x]=(d,ms,P,[r[3] for r in rows if r[0]==x])
G=('goodup','match','steady','roll','goodbrake'); H=sum(len(v[0]['speed']) for v in D.values())/36000; want=Counter(r[3] for r in rows)
for f,g in ((.6,.7),(.6,.6),(.5,.6),(.5,.5),(.4,.5),(.34,.34)):
    C.FIX,C.GOOD=f,g; T=Counter()
    for d,ms,P,l in D.values():
        for i,j,w,_ in C.comments(d,ms,P): k='good' if w in G else 'fix'; T[(k,'right' if l[i]==k else 'unsure' if l[i]=='unsure' else 'opposite' if l[i]!='quiet' else 'needless')]+=1
    print(f'bar {f}/{g}:',f'{sum(T.values())/H:.0f}/h',*[f"{k}: {[T[(k,o)] for o in ('right','unsure','needless','opposite')]} says {T[(k,'right')]/want[k]*100:.0f}%" for k in ('fix','good')],sep=' | ')
