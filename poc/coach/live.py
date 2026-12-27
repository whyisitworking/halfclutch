"""The coach as a phone can run it: nothing looks ahead. Teaches the trees on signals read that way and writes them for the app,
with every moment of the sample drives and its verdict, for the app's tests to match.  python3 live.py [without, e.g. I]"""
import struct, sys
from coach import *
import moments as MO, data, tune, acts
KINDS = KINDS[:8] + ['gas', 'lift', 'away']   # the last three: actions that were not looked for at first (D76)
AFTER = 15; PEDAL = .3906; HERE = drives.HERE
import csv, os, gzip, time
PRESS, PULL = int(os.environ.get('PRESS', -2)), int(os.environ.get('PULL', 0))   # where these two moments stand after the foot goes down, in ticks: the sooner, the sooner it speaks
def hold(name):
    """The signals as the app hears them: ten times a second, each the newest there was (the pedals as they stood at the newest
    engine message, the phone's motion its newest row), and the speed the mean of the last half second. Tick 0 is the drive's start."""
    c = f'{HERE}/cache/{name}-live.npz'
    if os.path.exists(c): return dict(np.load(c))
    raw, mo = drives._files(DRIVES[name]); a = []; pedals = None; m = []
    for line in raw:
        i = line.find(' '); k = line[i+1:i+5]
        if k == 't329': z = bytes.fromhex(line[i+6:i+22]); pedals = (z[6], z[3] >> 7 & 1, z[4] >> 1 & 1)
        if k == 't316' and pedals: z = bytes.fromhex(line[i+6:i+22]); a.append((int(line[:i]), z[6], z[2] + 256 * z[3], *pedals))
    for r in csv.reader(mo):
        try: m.append([np.float32(x) for x in r[:7]] if all(r[:7]) else 1 / 0)
        except (ValueError, ZeroDivisionError): pass
    a = np.array(a); m = np.array(m, float); n = a[-1, 0] // 100; t = np.arange(n) * 100
    at = lambda q: np.clip(np.searchsorted(a[:, 0], q, side='right') - 1, 0, None)
    s = a[at(np.arange(n * 5) * 20), 1]; s = np.cumsum(np.r_[np.full(25, s[0]), s]); v = (s[25:] - s[:-25])[::5] / 25
    x = a[at(t)]; d = dict(speed=v, rpm=x[:, 2] * .25, pedal=(x[:, 3].astype(np.float32) * np.float32(PEDAL)).astype(float), clutch=x[:, 4].astype(float), brake=x[:, 5].astype(float))
    acc = np.zeros(n); acc[10:] = (v[10:] - v[:-10]) / 3.6; d['accel'] = acc; A = m[:, 1:4]; g = np.empty_like(A); g[0] = A[0]
    for i in range(1, len(A)): g[i] = g[i-1] + .03 * (A[i] - g[i-1])
    G = np.linalg.norm(g, axis=1); u = g / G[:, None]; k = np.searchsorted(m[:, 0], t, side='right') - 1; ok = k >= 0; k = np.clip(k, 0, None)
    d['bump'] = np.where(ok, np.abs((A * u).sum(1) - G)[k], 0); d['turn'] = np.where(ok, np.abs((m[:, 4:7] * u).sum(1))[k], 0) * v / 3.6
    np.savez(c, **d); return d
def find(d): a = first(d); return sorted(a + acts.more(d, a), key=lambda m: m[:2])
def first(d):
    """moments.py without looking ahead: a moment at t is known by t + 14."""
    v, r, p, c, b = (d[k] for k in ('speed', 'rpm', 'pedal', 'clutch', 'brake')); n = len(v); out = []; runs = MO.runs
    for s, e in runs(c):
        if s < 20: continue
        if e + 14 < n:
            g0, g1 = gear(d, s - 10, s), gear(d, e + 3, e + 13)
            if g0 and g1 and g0 != g1 and e - s <= 60: out.append((e, 'up' if g1 > g0 else 'down'))
            elif 5 <= v[e] <= 32 and p[e:e + 15].max() >= 15: out.append((e + PULL, 'pull'))
        if e - s >= 80: out.append((s + 80, 'held'))
    last = -99
    for s, e in runs(b):
        if v[s] >= 20 and s - last >= 30: out.append((s, 'brake'))
        last = e
    hot = -99
    for s in range(20, n - 10):
        if p[s] >= 25 and p[s-1] < 25 and not c[s] and v[s] > 8 and r[s] < 1350 and s - hot > 40:
            hot = s
            if gear(d, s - 5, s + 10) != 1: out.append((s + PRESS, 'press'))
    i = 0
    while i + 200 <= n:
        if v[i] > 18 and np.ptp(v[i:i+200]) <= 6 and not b[i:i+200].any() and not c[i:i+200].any():
            j = i + 200
            while j < n and np.ptp(v[i:j+1]) <= 6 and not b[j] and not c[j]: j += 1
            out.append((i + 200, 'steady')); i = j + 50
        else: i += 5
    out += [(s + 50, 'roll') for s, e in runs((p < 4) & (c == 0) & (b == 0) & (v > 20)) if e - s >= 50]
    return [(t, k, '') for t, k in sorted(out) if t + AFTER < n]
def marks():
    """Every moment Claude judged: [drive, tick, kind, verdict]."""
    return sorted([[x, t + {'press': PRESS - 8, 'pull': PULL - 5}.get(k, 0), k, l] for x, t, k, l in json.load(open('marks.json'))] + json.load(open('marks-more.json')) + json.load(open('marks-dec26.json')) + json.load(open('marks-dec27.json')), key=lambda r: r[0])
def cut(d, j): return {k: v[:j + 1] for k, v in d.items()}
def candidate(d, m, ms, p, j):
    """What to say about m at tick j, from what is known at j: (reason, gears, words may be said now), or None."""
    t, k, _ = m; v, r, c, b, pd = (d[x] for x in ('speed', 'rpm', 'clutch', 'brake', 'pedal')); fix = p[0] >= FIX and p.argmax() == 0; good = p[1] >= GOOD and p.argmax() == 1
    if not (fix or good): return None
    free = not b[j] and not c[j] and d['turn'][j] < 2.5; low = lambda a, z: r[max(a, 0):min(z, j + 1)].min(); soon = j <= t + 40 and free
    if k in ('up', 'down'):
        g = gear(d, t + 3, t + 13); s = t
        while s > 0 and c[s - 1]: s -= 1
        if fix and k == 'up' and g >= 3 and low(t + 3, t + 15) < 1300: return 'early', (g, g - 1), soon
        if good and k == 'up' and low(t + 3, t + 15) >= 1250: return 'goodup', (g, g - 1), soon
        if good and k == 'down' and abs(r[t - 1] / max(v[t], 5) / RATIO.get(g, 1e-9) - 1) < .15: return 'match', (g, g), soon
    if fix and k in ('pull', 'press'):
        s = t - (PULL if k == 'pull' else PRESS); g = gear(d, s + 3, s + 15) if k == 'pull' else gear(d, s - 5, s + 10)
        if low(s - 3, s + 15) < 1300: return ('gear', (g, g - 1), soon and gear(d, j - 8, j + 1) == g) if g >= 3 else ('struggle', (g, g), soon)
    if k == 'brake':
        off = next((i for i in range(t, min(t + 60, j + 1)) if not b[i]), None)
        if off is None or j > min(off + 10, t + 60): return None
        w = slice(max(t - 80, 0), t); say = free and d['bump'][t + 5:j + 1].max() < 3.5
        if good and -d['accel'][t:min(off + 5, j + 1)].min() < 1.8 and v[t] - v[t:j + 1].min() >= 6: return 'goodbrake', (0, 0), say
        if fix and d['turn'][max(t - 5, 0):t + 15].max() > 2.5: return 'bend', (0, 0), say
        if fix and any(q == 'up' and 0 <= t - a <= 40 for a, q, _ in ms): return 'upbrake', (0, 0), say
        if fix and pd[w].max() >= 40 and np.ptp(v[w]) >= 5: return 'pullbrake', (0, 0), say
    if fix and k == 'held': return 'wait', (0, 0), bool(j <= t + 120 and c[t:j + 1].all() and v[max(j - 50, 0):j + 1].max() < 1)
    if good and k == 'steady': return 'steady', (0, 0), soon
    if good and k == 'roll': return 'roll', (0, 0), bool(soon and pd[j] < 4)
def comments(d, ms, P, start=0):
    n = len(d['speed']); used = set(); turn = {}; last = -99; out = []; judged = [i for i in range(len(ms)) if P[i][0] >= FIX or P[i][1] >= GOOD]
    for j in range(start, n):
        if j - last < 40: continue
        r = [(P[i].max(), -i, c) for i in judged if i not in used and ms[i][0] + AFTER <= j <= ms[i][0] + 121 for c in [candidate(d, ms[i], ms, P[i], j)] if c and c[2]]
        if r:
            _, i, c = max(r, key=lambda z: z[:2]); used.add(-i); last = j; w = turn.get(c[0], 0); turn[c[0]] = w + 1
            out.append((-i, j, c[0], SAY[c[0]][w % 3].format(g=nth.get(c[1][0], ''), h=nth.get(c[1][1], ''))))
    return out
def cuts(d, ms):
    s = np.stack([d[k] / v for k, v in SCALE.items()]); f = np.pad(np.vstack([s, np.clip(d['rpm'] / np.maximum(d['speed'], 4) / 60, 0, 3)]), ((0, 0), (120, 120)), 'edge')
    W = np.array([f[:, t + 20:t + 135] for t, _, _ in ms]); K = np.eye(len(KINDS))[[KINDS.index(k) for _, k, _ in ms]]
    return W, np.array([np.r_[np.concatenate([np.r_[p.mean(1), p.min(1), p.max(1), p[:, -1]] for p in (w[:, a:b] for a, b in ((0, 50), (50, 80), (80, 95), (95, 100), (100, 115)))]), k] for w, k in zip(W, K)])

def teach(tr):
    """The five best settings, three times each, as trees that ask about real values: (feature, limit, yes, no) or a leaf's number."""
    tune.W, tune.X = cuts_all(); global F; F = tune.rich().astype(np.float32); S = pickle.load(open('cache/tune.pkl', 'rb'))[1]
    best = [tune.configs(48)[i] for i in np.argsort(-(S[:, 'ABCDEFGHI'.index(LEFT)] if LEFT and LEFT in 'ABCDEFGHI' else S.mean(1)))[:5]]
    with ProcessPoolExecutor(8, initializer=_give, initargs=(F, tr, Y)) as ex: return list(ex.map(_grow, [(c, s) for c in best for s in range(3)]))
def _give(f, t, y): global F, TR, Y; F, TR, Y = f, t, y
def _grow(a):
    c, seed = a; q = np.quantile(F[TR].astype(float), np.linspace(0, 1, c['bins'] + 1)[1:-1], axis=0).astype(np.float32); B = np.stack([np.searchsorted(q[:, j], F[TR][:, j]) for j in range(F.shape[1])], 1)
    y = Y[TR]; n = np.bincount(y, minlength=3); w = (len(y) / 3 / n)[y]**c['rare']; w /= w.mean(); rng = np.random.default_rng(seed); z = np.zeros((len(y), 3)); E = np.eye(3)[y]; out = []
    real = lambda t: (int(t[0]), float(q[t[1], t[0]]), real(t[2]), real(t[3])) if isinstance(t, tuple) else float(np.float32(t * c['rate']))
    for _ in range(c['rounds']):
        p = np.exp(z - z.max(1, keepdims=True)); p /= p.sum(1, keepdims=True); r = rng.random(len(y)) < c['rows']
        ts = [tune.grow2(B[r], ((p[:, k] - E[:, k]) * w)[r], (p[:, k] * (1 - p[:, k]) * w)[r], c['depth'], rng, c) for k in range(3)]
        z += c['rate'] * np.stack([tune.ask(t, B) for t in ts], 1); out += [real(t) for t in ts]
    return out
def ask(t, X):
    if not isinstance(t, tuple): return np.full(len(X), t)
    L = X[:, t[0]] <= np.float32(t[1]); r = np.empty(len(X)); r[L] = ask(t[2], X[L]); r[~L] = ask(t[3], X[~L]); return r
def judge(M, X):
    P = 0
    for m in M:
        o = np.zeros((len(X), 3))
        for i, t in enumerate(m): o[:, i % 3] += ask(t, X)
        p = np.exp(o - o.max(1, keepdims=True)); P = P + p / p.sum(1, keepdims=True)
    return P / len(M)
def features(d, ms): tune.W, tune.X = cuts(d, ms); return tune.rich().astype(np.float32)
def cuts_all():
    z = [cuts(hold(x), [(t, k, '') for y, t, k, *_ in ROWS if y == x]) for x in NAMES]; return np.concatenate([a for a, _ in z]), np.concatenate([b for _, b in z])
def write(M, path):
    """b'CTR1', features, models; each model: its trees' count; each tree in order, yes side first: a feature (or -1) and a limit (or a leaf's number)."""
    o = [b'CTR1', struct.pack('>HH', F.shape[1], len(M))]
    def put(t):
        if isinstance(t, tuple): o.append(struct.pack('>hf', t[0], t[1])); put(t[2]); put(t[3])
        else: o.append(struct.pack('>hf', -1, t))
    for m in M: o.append(struct.pack('>H', len(m))); [put(t) for t in m]
    with open(path, 'wb') as f: f.write(gzip.compress(b''.join(o), 9, mtime=0))
if __name__ == '__main__':
    from collections import Counter
    t0 = time.time(); NAMES = list(DRIVES); ROWS = marks(); Y = np.array([data.LAB[r[3]] for r in ROWS]); D = np.array([r[0] for r in ROWS]); LEFT = sys.argv[1] if len(sys.argv) > 1 else ''
    M = teach(np.where((D != LEFT) & (Y < 3))[0]); print('taught in', round(time.time() - t0), 's')
    if LEFT:
        d = hold(LEFT); ms = find(d); P = judge(M, features(d, ms)); out = comments(d, ms, P); lab = {(t, k): l for x, t, k, l in ROWS if x == LEFT}; T = Counter()
        for i, j, why, w in out:
            t, k, _ = ms[i]; l = next((lab[(t + o, k)] for o in (0, -1, 1, -2, 2, -3, 3, -4, 4, -5, 5) if (t + o, k) in lab), 'not marked'); want = 'good' if why in ('goodup', 'match', 'steady', 'roll', 'goodbrake') else 'fix'
            T['right' if l == want else l] += 1; print(f'{j//600:02d}:{j/10%60:04.1f} +{(j-t)/10:.1f}s {l:10s} {why:9s} {w}')
        print(len(ms), 'moments;', len(out), 'comments:', dict(T)); json.dump([[int(j) * 100, int(ms[i][0]) * 100, why, w] for i, j, why, w in out], open(f'cache/said-{LEFT}.json', 'w'))
    if 'TRY' in os.environ: sys.exit()   # only a look: the app keeps what it has
    app = '../../cardiag-app/core/src/'; write(M, app + 'main/resources/coach-trees.bin.gz'); print('bytes', os.path.getsize(app + 'main/resources/coach-trees.bin.gz'))
    lines = []   # what the coach finds and how it judges it on the sample drives, for the app's test; the words are the app's own (D76)
    for x in 'ABC':
        d = hold(x); ms = find(d); P = judge(M, features(d, ms))
        lines += [f'drive {DRIVES[x]}'] + [f'm {t * 100} {k} {p[0]:.4f} {p[1]:.4f}' for (t, k, _), p in zip(ms, P)]
    open(app + 'test/resources/coach-says.txt', 'w').write('\n'.join(lines) + '\n'); print(len(lines), 'lines;', round(time.time() - t0), 's')
