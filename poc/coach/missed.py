"""Why did it stay quiet on the moments the driver confirmed? And in all nine drives: what did it know but not say?"""
from coach import *
rows = json.load(open('marks.json')); from collections import Counter
d, ms, P, out = coach('I'); said = {i for i, *_ in out}; lab = [r[3] for r in rows if r[0] == 'I']
for name, a in [('too slow for 4th', 157), ('bend', 525), ('bend2', 1576), ('heavy 2nd', 797), ('heavy 2nd', 837), ('heavy 2nd', 878), ('heavy 2nd', 906), ('heavy 2nd', 1441), ('lift early', 1489), ('lift early', 1837), ('matched', 1498), ('matched', 1647), ('stab', 1926), ('hard pull 3rd', 1986), ('clean up', 2009), ('clean up', 2048), ('good up', 709), ('clutch', 2133), ('rolling clutch', 2180), ('rev parked', 2300)]:
    print(name, f'{a//60:02d}:{a%60:02d}'); [print('   ', 'SAID' if i in said else 'quiet', f'{t/10-a:+.0f}s', k, lab[i], P[i].round(2), 'line:', (candidate(d, (t, k, s), ms, P[i]) or ['none'])[0], s[:120]) for i, (t, k, s) in enumerate(ms) if a - 4 <= t / 10 <= a + 7]
T = Counter()
for x in DRIVES:
    d, ms, P, out = coach(x); lab = [r[3] for r in rows if r[0] == x]; said = {i for i, *_ in out}
    for i, (t, k, s) in enumerate(ms):
        if lab[i] not in ('fix', 'good'): continue
        w = {'fix': 0, 'good': 1}[lab[i]]; T[(lab[i], k, 'said' if i in said else 'not sure enough' if P[i, w] < (FIX, GOOD)[w] else 'sure, no true line' if candidate(d, ms[i], ms, P[i]) is None else 'sure, never free')] += 1
print(); [print(k, n) for k, n in sorted(T.items()) if k[2] != 'said']
