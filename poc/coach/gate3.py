"""For the plan: the speaking rules tick by tick, with each line's truth checked when it is spoken. (after tune2.py)"""
from gate import *
def lowest(v, a, b): return v['rpm'][max(a, 0):b].min()
def cand(i, now=True):
    """(reason, first tick, last tick, ok(tick)) or why it stays quiet."""
    x, t, k, _ = rows[i]; v = d[x]; N_ = len(v['speed']); free = lambda j: not v['brake'][j] and not v['clutch'][j] and v['turn'][j] < 2.5
    if k == 'up':
        g = gear(v, t + 3, t + 13); return ('early', t + 15, t + 40, free) if g >= 3 and lowest(v, t + 3, t + 15) < 1300 else 'untrue'
    if k in ('pull', 'press'):
        s = t - (5 if k == 'pull' else 8); g = gear(v, s + 3, s + 15) if k == 'pull' else gear(v, s - 5, s + 10)
        if lowest(v, s - 3, s + 15) >= 1300: return 'untrue'
        if g >= 3: return ('gear', t + 15, t + 40, lambda j: free(j) and (not now or gear(v, j - 8, j + 1) == g))
        return ('struggle', t + 15, t + 40, lambda j: free(j) and (not now or v['rpm'][j] < 1300))
    if k == 'brake':
        off = next((j for j in range(t, min(t + 60, N_)) if not v['brake'][j]), None)
        if off is None: return 'busy'
        up = any(r[0] == x and r[2] == 'up' and 0 <= t - r[1] <= 40 for r in rows)
        w = 'bend' if v['turn'][max(t - 5, 0):t + 15].max() > 2.5 else 'upbrake' if up else 'pullbrake' if v['pedal'][max(t - 80, 0):t].max() >= 40 and v['speed'][max(t-80,0):t].max() - v['speed'][max(t-80,0):t].min() >= 5 else None
        return (w, max(off, t + 15), min(off + 10, t + 60), lambda j: free(j) and v['bump'][t + 5:j + 1].max() < 3.5) if w else 'untrue'
    if k == 'held': return ('wait', t + 15, t + 40, lambda j: v['clutch'][j] and v['speed'][j] < 1)
    return 'untrue'
def replay(now, th=.7):
    from collections import Counter
    out = Counter(); by = {}; no = Counter(); W_ = []
    for x in DRIVES:
        N_ = len(d[x]['speed']); L = [(i, c) for i in range(len(rows)) if rows[i][0] == x and P[i].argmax() == 0 and P[i, 0] >= th for c in [cand(i, now)]]
        no.update((rows[i][2] + ' ' + c) for i, c in L if isinstance(c, str)); L = [(i, c) for i, c in L if not isinstance(c, str)]; last = -999; lr = {}; used = set()
        for j in range(N_):
            if j - last < 200: continue
            r = [(P[i, 0], i, c) for i, c in L if i not in used and c[1] <= j <= min(c[2], N_ - 1) and j - lr.get(c[0], -9999) >= 1200 and c[3](j)]
            if r: _, i, c = max(r, key=lambda z: z[0]); used.add(i); last = lr[c[0]] = j; lab = ['right', 'wrong', 'wrong', 'unsure'][Y[i]]; out[lab] += 1; by.setdefault(c[0], Counter())[lab] += 1; W_.append((j - rows[i][1]) / 10)
        no['never free, too soon, repeat or no longer true'] += len(L) - len(used)
    print('checked when spoken' if now else 'checked when judged', dict(out), f'{sum(out.values())/hrs:.0f}/h', 'quiet:', dict(no), '\n  ', {k: dict(v) for k, v in by.items()}, 'wait 50/90', np.percentile(W_, [50, 90]))
replay(False); replay(True)
