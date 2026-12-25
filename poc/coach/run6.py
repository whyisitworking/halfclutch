"""Is the winner really better, or lucky? (after run5.py)"""
from run5 import *
A, P = pickle.load(open('cache/run5.pkl', 'rb'))
def simple(h):   # one small tree per kind of moment: the least a model could do
    p = np.zeros(((D == h).sum(), 3)); te = np.where(D == h)[0]
    for k in range(8):
        a = np.where((D != h) & (Y < 3) & (K[:, k] == 1))[0]; b = K[te, k] == 1; y = Y[a]; w = weights(y)
        def g(X, Yh, w, dep):
            c = (Yh * w[:, None]).sum(0) + .3; q = c / c.sum()
            if dep == 0 or len(X) < 8: return q
            best = (1e9, None)
            for j in range(X.shape[1]):
                for t in np.unique(np.quantile(X[:, j], np.linspace(.1, .9, 9))):
                    L = X[:, j] <= t
                    if 3 < L.sum() < len(X) - 3: u = (Yh[L] * w[L, None]).sum(0); v = (Yh[~L] * w[~L, None]).sum(0); s = u.sum() - (u**2).sum() / u.sum() + v.sum() - (v**2).sum() / v.sum(); best = min(best, (s, j, t), key=lambda z: z[0])
            if best[1] is None: return q
            _, j, t = best; L = X[:, j] <= t; return (j, t, g(X[L], Yh[L], w[L], dep - 1), g(X[~L], Yh[~L], w[~L], dep - 1))
        if b.any(): p[b] = walk(g(X[a], np.eye(3)[y], w, 3), X[te][b])
    return h, p
def few(a):
    n, h, r = a; o = np.random.default_rng(r * 20 + list(DRIVES).index(h)).choice([x for x in DRIVES if x != h], 4, replace=False); tr = np.where(np.isin(D, o) & (Y < 3))[0]; te = np.where(D == h)[0]; y = Y[tr]; w = weights(y)
    if n == 'boosted trees': p = Trees().fit(X[tr], y, w, r, 80).predict(X[te])
    elif n == 'random forest': p = Forest().fit(X[tr], y, w, r).predict(X[te])
    elif n == 'logistic regression': p = Linear().fit(X[tr], y, w, D[tr]).predict(X[te])
    elif n == 'Rocket': p = Rocket().fit(W[tr], K[tr], y, w, D[tr], r, 1000).predict(W[te], K[te])
    else: p = Neural().fit(W[tr], K[tr], y, w, r, epochs=40).predict(W[te], K[te])
    return a, te, p
if __name__ == '__main__':
    t0 = time.time(); one = np.zeros((len(Y), 3)); Q = {}
    with ProcessPoolExecutor(6) as ex:
        for h, p in ex.map(simple, DRIVES): one[D == h] = p
        for (n, h, r), te, p in ex.map(few, [(n, h, r) for n in ('boosted trees', 'random forest', 'logistic regression', 'Rocket', 'CNN') for h in DRIVES for r in range(2)]): Q.setdefault((n, r), np.zeros((len(Y), 3)))[te] = p
    A['one tiny tree per kind'] = one
    for c in (('boosted trees', 'CNN'), ('boosted trees', 'Rocket'), ('boosted trees', 'random forest'), ('boosted trees', 'random forest', 'Rocket', 'CNN')): A[' + '.join(c)] = np.mean([A[n] for n in c], 0)
    rows = json.load(open('marks.json')); blk = np.array([f'{x}{t//1200}' for x, t, _, _ in rows]); ub = np.unique(blk); where = {b: np.where(blk == b)[0] for b in ub}; rng = np.random.default_rng(0)
    bs = [np.concatenate([where[b] for b in rng.choice(ub, len(ub))]) for _ in range(400)]; base = np.array([ap(A['boosted trees'][i], Y[i]) for i in bs])
    print('score 0 to 1; "vs trees" is the 95% range of the difference, so a range crossing 0 means no real difference seen')
    for n in sorted(A, key=lambda n: -ap(A[n], Y)):
        p = A[n]; q = np.array([ap(p[i], Y[i]) for i in bs]) - base; lo, hi = np.percentile(q, [2.5, 97.5]); s = np.sort(p[:, :2].max(1) - p[:, 2])[-200]; say = (p[:, :2].max(1) - p[:, 2] >= s); c = p[:, :2].argmax(1); ok = say & (c == Y); un = say & (Y == 3)
        print(f'{n:50s} {ap(p, Y):.2f}  vs trees {lo:+.2f} to {hi:+.2f} | its 200 surest: right {ok.sum()}, wrong {200-ok.sum()-un.sum()}, unsure {un.sum()}')
    print('\nhalf the drives to learn from'); [print(f'  {n:20s} {np.mean([ap(Q[(n, r)], Y) for r in range(2)]):.2f} -> {np.mean([ap(p, Y) for (m, s), p in P.items() if m == n]):.2f} with all') for n in ('boosted trees', 'random forest', 'logistic regression', 'Rocket', 'CNN')]
    print('seconds', round(time.time() - t0))
