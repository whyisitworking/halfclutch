"""The design's own speaking rules, replayed on the nine drives. (after tune2.py)"""
from gate import *
def replay(th=.7, gap=20, same=120, only_still=True):
    n = dict(right=0, wrong=0, unsure=0); drop = dict(busy=0, soon=0, repeat=0, rolling=0); by = {}; waits = []; q = []
    for i, (x, t, k, _) in enumerate(rows):
        if P[i].argmax() != 0 or P[i, 0] < th: continue
        v = d[x]; N_ = len(v['speed']); ok = lambda j: not v['brake'][j] and not v['clutch'][j] and v['turn'][j] < 2.5
        if k == 'held':
            if only_still and v['speed'][min(t + 15, N_ - 1)] >= 1: drop['rolling'] += 1; continue
            at = t + 15 if t + 15 < N_ and v['clutch'][t + 15] else None
        elif k == 'brake':
            off = next((j for j in range(t, min(t + 60, N_)) if not v['brake'][j]), None); at = None if off is None else next((j for j in range(max(off, t + 15), min(off + 11, t + 61, N_)) if ok(j)), None)
        else: at = next((j for j in range(t + 15, min(t + 41, N_)) if ok(j)), None)
        if at is None: drop['busy'] += 1; by.setdefault(k, [0, 0])[1] += 1; continue
        q.append((x, at, -P[i, 0], k, i, t))
    last = {}; 
    for x, at, _, k, i, t in sorted(q):
        if at - last.get((x, ''), -9999) < gap * 10: drop['soon'] += 1; continue
        if at - last.get((x, k), -9999) < same * 10: drop['repeat'] += 1; continue
        last[(x, '')] = last[(x, k)] = at; waits.append((at - t) / 10); by.setdefault(k, [0, 0])[0] += 1; n['right' if Y[i] == 0 else 'unsure' if Y[i] == 3 else 'wrong'] += 1
    s = sum(n.values()); print(f'sure {th}, gap {gap}s, same {same}s: says {s} ({s/hrs:.0f}/h) {n} dropped {drop} | wait median {np.median(waits):.1f}s, 9 in 10 within {np.percentile(waits, 90):.1f}s | said/busy by kind {by}')
replay(); replay(same=0); replay(.6); replay(.5)
