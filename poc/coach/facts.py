"""For the plan: when is each line's wording true, and how strong is a speed breaker? (after tune2.py)"""
from gate import *
fx = [i for i in range(len(rows)) if Y[i] == 0]; q = lambda x, a, b: x[max(a, 0):b]
low = {k: [] for k in ('up', 'pull', 'press')}
for i in range(len(rows)):
    x, t, k, l = rows[i]; v = d[x]
    if k in low: s = t - (5 if k == 'pull' else 8 if k == 'press' else 0); g = gear(v, s + 3, s + 15) if k != 'press' else gear(v, s - 5, s + 15); r = q(v['rpm'], s + 3, s + 15); low[k].append((l, g, r.min(), round(P[i, 0], 2)))
for k, L in low.items():
    print(k); [print(f'  {l:6s} n{len(a)} lowest rpm 10/50/90/max', np.percentile(a, [10, 50, 90, 100]).round()) for l in ('fix', 'good', 'quiet') if (a := [z[2] for z in L if z[0] == l])]
    print('  fix gears', {g: sum(z[1] == g and z[0] == 'fix' for z in L) for g in range(5)}, 'fix with low engine under', {c: sum(z[2] < c and z[0] == 'fix' for z in L) for c in (1100, 1200, 1300, 1400, 1500)})
def why(x, t):
    v = d[x]; return ('bend' if q(v['turn'], t - 5, t + 15).max() > 2.5 else 'upbrake' if any(r[0] == x and r[2] == 'up' and 0 <= t - r[1] <= 40 for r in rows) else 'pullbrake' if q(v['pedal'], t - 80, t).max() >= 40 else 'none')
from collections import Counter
print('brake reasons', {l: Counter(why(r[0], r[1]) for r in rows if r[2] == 'brake' and r[3] == l) for l in ('fix', 'quiet', 'unsure')})
mv = np.concatenate([v['bump'][v['speed'] > 10] for v in d.values()]); print('bump while moving 50/90/99/99.9', np.percentile(mv, [50, 90, 99, 99.9]).round(1))
for i in range(len(rows)):
    x, t, k, l = rows[i]
    if k == 'brake' and P[i].argmax() == 0 and P[i, 0] >= .7: v = d[x]; off = next((j for j in range(t, t + 60) if not v['brake'][min(j, len(v['brake']) - 1)]), t + 60); print(x, t, l, round(P[i, 0], 2), 'jolt 0.5 s to release+1 s:', round(float(q(v['bump'], t + 5, off + 10).max()), 1), why(x, t), end=' | ')
C, S_ = pickle.load(open('cache/tune.pkl', 'rb')); print('\nbest five overall:'); [print(' ', C[i], S_.mean(1)[i].round(3)) for i in np.argsort(-S_.mean(1))[:5]]
