"""Tunes the boosted trees without fooling itself: settings for a drive are chosen only on the other drives. (after run5.py)"""
from run5 import *
DEF = dict(rounds=120, rate=.1, depth=3, leaf=1., l2=2., cols=.25, rows=.7, rare=.5, bins=16, feats='plain')
OPT = dict(rounds=(60, 120, 250, 450), rate=(.03, .05, .1, .2), depth=(1, 2, 3, 4, 5), leaf=(.5, 1., 2., 4.), l2=(.5, 2., 6., 15.), cols=(.08, .15, .25, .5), rows=(.5, .7, .9), rare=(0., .5, 1.), bins=(8, 16, 32), feats=('plain', 'rich'))
def rich():
    """Plain summaries plus finer slices, changes between slices, and how long since each pedal was used."""
    n = W.shape[2]; s = [W[:, :, a:a + 5].mean(2) for a in range(70, n, 5)]; o = [np.stack(s, 2).reshape(len(W), -1), (np.stack(s[1:], 2) - np.stack(s[:-1], 2)).reshape(len(W), -1)]
    since = lambda b: np.where(b.any(1), np.argmax(b[:, ::-1], 1), n)[:, None]; pd, cl, br, sp, rp = W[:, 2], W[:, 3], W[:, 4], W[:, 0], W[:, 1]
    o += [since(pd > .12), since(pd > .6), since(cl > .5), since(cl < .5), since(br > .5), since(br < .5)] + [(pd[:, -k:] > q).mean(1)[:, None] for k in (15, 40, 80) for q in (.12, .6, 1.)]
    o += [np.where(cl > .5, 9, rp)[:, -30:].min(1)[:, None], (sp[:, -80:].max(1) - sp[:, -80])[:, None], (sp[:, -80:].max(1) - sp[:, -1])[:, None], cl[:, -80:].mean(1)[:, None], br[:, -80:].mean(1)[:, None]]
    return np.concatenate([X] + o, 1)
FE = {'plain': X, 'rich': rich()}
def grow2(B, g, h, dep, rng, c):
    G, H = g.sum(), h.sum(); leaf = -G / (H + c['l2'])
    if dep == 0 or len(g) < 6: return leaf
    f = B.shape[1]; co = rng.choice(f, max(int(f * c['cols']), 1), replace=False); nb = c['bins']; m = len(co) * nb; idx = (B[:, co] + np.arange(len(co)) * nb).ravel()
    gl = np.bincount(idx, np.repeat(g, len(co)), m).reshape(-1, nb).cumsum(1); hl = np.bincount(idx, np.repeat(h, len(co)), m).reshape(-1, nb).cumsum(1)
    ga = gl**2 / (hl + c['l2']) + (G - gl)**2 / (H - hl + c['l2']) - G * G / (H + c['l2']); ga[(hl < c['leaf']) | (H - hl < c['leaf'])] = 0; j = np.unravel_index(ga.argmax(), ga.shape)
    if ga[j] < 1e-3: return leaf
    k = co[j[0]]; L = B[:, k] <= j[1]; return (k, j[1], grow2(B[L], g[L], h[L], dep - 1, rng, c), grow2(B[~L], g[~L], h[~L], dep - 1, rng, c))
def run(tr, te, c, seed=0):
    F_ = FE[c['feats']]; q = np.quantile(F_[tr], np.linspace(0, 1, c['bins'] + 1)[1:-1], axis=0); b = lambda Z: np.stack([np.searchsorted(q[:, j], Z[:, j]) for j in range(Z.shape[1])], 1)
    B, T, y = b(F_[tr]), b(F_[te]), Y[tr]; n = np.bincount(y, minlength=3); w = (len(y) / 3 / n)[y]**c['rare']; w /= w.mean(); rng = np.random.default_rng(seed); z = np.zeros((len(y), 3)); o = np.zeros((len(te), 3)); E = np.eye(3)[y]
    for _ in range(c['rounds']):
        p = np.exp(z - z.max(1, keepdims=True)); p /= p.sum(1, keepdims=True); r = rng.random(len(y)) < c['rows']; ts = [grow2(B[r], ((p[:, k] - E[:, k]) * w)[r], (p[:, k] * (1 - p[:, k]) * w)[r], c['depth'], rng, c) for k in range(3)]
        z += c['rate'] * np.stack([ask(t, B) for t in ts], 1); o += c['rate'] * np.stack([ask(t, T) for t in ts], 1)
    p = np.exp(o - o.max(1, keepdims=True)); return p / p.sum(1, keepdims=True)
def configs(n):
    rng = np.random.default_rng(3); C = [DEF, {**DEF, 'feats': 'rich'}]
    while len(C) < n:
        c = {k: v[rng.integers(len(v))] for k, v in OPT.items()}
        if 6 <= c['rounds'] * c['rate'] <= 25: C.append(c)
    return C
N = [x for x in DRIVES if x in 'ABCDEFGHI']   # the drives in marks.json, which this tunes on
def inner(a): i, g, h = a; tr = np.where((D != g) & (D != h) & (Y < 3))[0]; te = np.where((D == g) | (D == h))[0]; return a, te, run(tr, te, configs(48)[i])
def outer(a): i, h, s = a; te = np.where(D == h)[0]; return a, te, run(np.where((D != h) & (Y < 3))[0], te, configs(48)[i], s)
if __name__ == '__main__':
    t = time.time(); C = configs(48); I = {}
    if sys.argv[1] == 'time':
        for c in (C[0], C[1], max(C, key=lambda c: c['rounds'] * c['depth'])): t = time.time(); run(np.where((D != 'H') & (Y < 3))[0], np.where(D == 'H')[0], c); print(c, round(time.time() - t, 2), 's')
        sys.exit()
    with ProcessPoolExecutor(9) as ex:
        for (i, g, h), te, p in ex.map(inner, [(i, g, h) for i in range(len(C)) for a, g in enumerate(N) for h in N[a + 1:]], chunksize=6): I[(i, g, h)] = (te, p)
    S = np.zeros((len(C), 9))   # S[i, o] = how config i does on the other 8 drives when drive o is kept out of everything
    for i in range(len(C)):
        for o, h in enumerate(N):
            P = np.zeros((len(Y), 3)); m = D != h
            for g in N:
                if g != h: te, p = I[(i, *sorted((g, h)))]; P[te[D[te] == g]] = p[D[te] == g]
            S[i, o] = ap(P[m], Y[m])
    pickle.dump((C, S), open('cache/tune.pkl', 'wb')); print('seconds', round(time.time() - t))
