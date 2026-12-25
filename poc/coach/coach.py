"""The crude coach, end to end: a drive goes in, what it would say comes out.
python3 coach.py I            one of the nine drives, judged by a model that never saw it (after tune2.py)
python3 coach.py some.zip     a new drive, judged by a model taught on all nine"""
import sys, os, re, json, pickle, zipfile
import numpy as np
import drives, moments as MO, tune
from drives import read, gear, RATIO, DRIVES, HZ
from data import KINDS, SCALE
from concurrent.futures import ProcessPoolExecutor
FIX, GOOD = .5, .5
TOP = lambda: [tune.configs(48)[i] for i in np.argsort(-pickle.load(open('cache/tune.pkl', 'rb'))[1].mean(1))[:5]]
nth = {1: '1st', 2: '2nd', 3: '3rd', 4: '4th'}
SAY = {
 'early': ['Bit early for {g}. Hold {h} a little longer.', '{g} came too soon. Stay in {h} a bit longer.', 'You changed up early. Let {h} pull a little more.'],
 'gear': ["You're in {g}. Take {h}.", '{g} is too high here. Take {h}.', "The engine's struggling in {g}. Change down to {h}."],
 'struggle': ["The engine struggled there. Press more gently.", "That was too much accelerator for such low revs. Ease in.", "The engine was too slow for that. Let the revs build, then press."],
 'pullbrake': ['You sped up, then braked. Ease off sooner.', 'That speed went straight into the brakes. Ease off earlier.', 'Hard on the accelerator, then the brake. Look further ahead.'],
 'upbrake': ['You changed up, then braked. Look further ahead.', 'You changed up just before braking. Stay in the lower gear.', 'Up a gear, then the brake. Look ahead before you change up.'],
 'bend': ['You braked in the bend. Slow down before it.', "That was braking in the bend. Brake earlier, while you're straight.", 'Brake before the bend, then roll through it.'],
 'wait': ['Long wait. Take neutral and rest your foot.', 'Still waiting? Take neutral and let the clutch up.', 'The clutch is still down. Neutral is easier on it.'],
 'goodup': ['Good change. The engine likes that.', 'Nice timing on {g}.', 'Clean change up.'],
 'match': ['Lovely, you matched the revs.', 'Smooth change down. The revs were just right.', 'Nice, the revs met {g} perfectly.'],
 'steady': ['Nice and steady. Keep that.', 'Good calm foot.', 'Lovely, one steady speed.'],
 'roll': ["Nice, let it roll. That's nearly free.", 'Good, rolling in gear costs you nothing.', "That's it, let the engine slow you."],
 'goodbrake': ['Smooth braking.', 'Nice and early on the brake.', 'That was a gentle slow-down.']}
def candidate(d, m, ms, p):
    """(reason, gears, first tick, last tick, may it be said at tick j) or None if no line would be true."""
    t, k, _ = m; n = len(d['speed']); v, r, c, b, pd = (d[x] for x in ('speed', 'rpm', 'clutch', 'brake', 'pedal'))
    free = lambda j: not b[j] and not c[j] and d['turn'][j] < 2.5; low = lambda a, z: r[max(a, 0):z].min(); fix = p[0] >= FIX and p.argmax() == 0; good = p[1] >= GOOD and p.argmax() == 1
    if not (fix or good): return None
    if k in ('up', 'down'):
        g = gear(d, t + 3, t + 13); s = t
        while s > 0 and c[s - 1]: s -= 1
        if fix and k == 'up' and g >= 3 and low(t + 3, t + 15) < 1300: return 'early', (g, g - 1), t + 15, t + 40, free
        if good and k == 'up' and low(t + 3, t + 15) >= 1250: return 'goodup', (g, g - 1), t + 15, t + 40, free
        if good and k == 'down' and abs(r[t - 1] / max(v[t], 5) / RATIO.get(g, 1e-9) - 1) < .15: return 'match', (g, g), t + 15, t + 40, free
    if fix and k in ('pull', 'press'):
        s = t - (5 if k == 'pull' else 8); g = gear(d, s + 3, s + 15) if k == 'pull' else gear(d, s - 5, s + 10)
        if low(s - 3, s + 15) < 1300: return ('gear', (g, g - 1), t + 15, t + 40, lambda j: free(j) and gear(d, j - 8, j + 1) == g) if g >= 3 else ('struggle', (g, g), t + 15, t + 40, free)
    if k == 'brake':
        off = next((j for j in range(t, min(t + 60, n)) if not b[j]), None)
        if off is None: return None
        w = slice(max(t - 80, 0), t); calm = lambda j: free(j) and d['bump'][t + 5:j + 1].max() < 3.5; z = (max(off, t + 15), min(off + 10, t + 60), calm)
        if good and -d['accel'][t:off + 5].min() < 1.8 and v[t] - v[t:off + 10].min() >= 6: return ('goodbrake', (0, 0), *z)
        if fix and d['turn'][max(t - 5, 0):t + 15].max() > 2.5: return ('bend', (0, 0), *z)
        if fix and any(q == 'up' and 0 <= t - a <= 40 for a, q, _ in ms): return ('upbrake', (0, 0), *z)
        if fix and pd[w].max() >= 40 and np.ptp(v[w]) >= 5: return ('pullbrake', (0, 0), *z)
    if fix and k == 'held': return 'wait', (0, 0), t + 15, t + 120, lambda j: c[t:j + 1].all() and v[max(j - 50, 0):j + 1].max() < 1   # a long wait: standing for 5 s
    if good and k == 'steady': return 'steady', (0, 0), t + 1, t + 40, free
    if good and k == 'roll': return 'roll', (0, 0), t + 1, t + 40, lambda j: free(j) and pd[j] < 4
def comments(d, ms, P):
    """Tick by tick, like the phone would. The only limit: it can't talk over itself (4 s)."""
    n = len(d['speed']); L = [(i, c) for i, m in enumerate(ms) for c in [candidate(d, m, ms, P[i])] if c]; out = []; used = set(); turn = {}; last = -99
    for j in range(n):
        if j - last < 40: continue
        r = [(P[i].max(), i, c) for i, c in L if i not in used and c[2] <= j <= min(c[3], n - 1) and c[4](j)]
        if r:
            _, i, c = max(r, key=lambda z: z[0]); used.add(i); last = j; w = turn.get(c[0], 0); turn[c[0]] = w + 1
            out.append((i, j, c[0], SAY[c[0]][w % 3].format(g=nth.get(c[1][0], ''), h=nth.get(c[1][1], ''))))
    return out
def _fit(a): c, s, W, X = a; k = len(tune.Y); tune.W, tune.X = W, X; tune.FE = {'plain': X, 'rich': tune.rich()}; return tune.run(np.where(tune.Y < 3)[0], np.arange(k, len(X)), c, s)
def judge_new(d, ms):
    s = np.stack([d[k] / v for k, v in SCALE.items()]); f = np.pad(np.vstack([s, np.clip(d['rpm'] / np.maximum(d['speed'], 4) / 60, 0, 3)]), ((0, 0), (120, 120)), 'edge')
    W = np.array([f[:, t + 20:t + 135] for t, _, _ in ms]); K = np.eye(8)[[KINDS.index(k) for _, k, _ in ms]]
    X = np.array([np.r_[np.concatenate([np.r_[p.mean(1), p.min(1), p.max(1), p[:, -1]] for p in (w[:, a:b] for a, b in ((0, 50), (50, 80), (80, 95), (95, 100), (100, 115)))]), k] for w, k in zip(W, K)])
    assert X.shape[1] == tune.X.shape[1], (X.shape, tune.X.shape); W, X = np.concatenate([tune.W, W]), np.concatenate([tune.X, X])
    with ProcessPoolExecutor(8) as ex: return np.mean(list(ex.map(_fit, [(c, s, W, X) for c in TOP() for s in range(3)])), 0)
def coach(where):
    """-> signals, moments, chances, comments"""
    if where in DRIVES: d = read(where); ms = MO.moments(where); P = pickle.load(open('cache/tune2.pkl', 'rb'))['tuned (five best averaged)'][np.concatenate([[x == where] * len(MO.moments(x)) for x in DRIVES])]
    else:
        DRIVES['new'] = where; real = drives._files
        drives._files = lambda w: (__import__('io').TextIOWrapper(zipfile.ZipFile(w).open('raw.log')), __import__('io').TextIOWrapper(zipfile.ZipFile(w).open('motion.csv'))) if w.endswith('.zip') else real(w)
        c = 'cache/new.npz'; os.path.exists(c) and os.remove(c); d = read('new'); ms = MO.moments('new'); DRIVES.pop('new'); P = judge_new(d, ms)
    return d, ms, P, comments(d, ms, P)
if __name__ == '__main__':
    from collections import Counter
    if sys.argv[1] == 'all':
        rows = json.load(open('marks.json')); T = Counter(); H = 0
        for x in list(DRIVES):
            d, ms, P, out = coach(x); lab = [r[3] for r in rows if r[0] == x]; H += len(d['speed']) / 36000
            for i, j, why, w in out:
                want = 'good' if why in ('goodup', 'match', 'steady', 'roll', 'goodbrake') else 'fix'; ok = 'right' if lab[i] == want else 'unsure' if lab[i] == 'unsure' else 'WRONG'; T[(why, ok)] += 1; T[('all', ok)] += 1
                if ok == 'WRONG': print(x, f'{ms[i][0]//600:02d}:{ms[i][0]/10%60:04.1f}', lab[i], P[i].round(2), w, '|', ms[i][2][:150])
        for w in [*SAY, 'all']: print(f'{w:10s}', {o: T[(w, o)] for o in ('right', 'unsure', 'WRONG')})
        print('an hour:', round(sum(T[('all', o)] for o in ('right', 'unsure', 'WRONG')) / H))
    else:
        d, ms, P, out = coach(sys.argv[1])
        for i, j, why, w in out: print(f'{j//600:02d}:{j/10%60:04.1f}', f'+{(j-ms[i][0])/10:.1f}s', w, '|', ms[i][1], ms[i][2][:110])
        print(len(out), 'comments in', round(len(d['speed']) / 600), 'min')
