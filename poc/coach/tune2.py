"""Scores the tuned trees on drives that had no part in choosing the settings. (after tune.py)"""
from tune import *
if __name__ == '__main__':
    t = time.time(); C, S = pickle.load(open('cache/tune.pkl', 'rb')); m = S.mean(1); best = S.argmax(0); top5 = [np.argsort(-S[:, o])[:5] for o in range(9)]
    print('settings tried: default %.3f, worst %.3f, middle %.3f, best %.3f (scores while choosing)' % (m[0], m.min(), np.median(m), m.max()))
    for i in np.argsort(-m)[:5]: print(f'  {m[i]:.3f}', C[i])
    print('what each setting does on average:'); [print(f'  {k:7s}', *[f'{v}: {np.mean([m[i] for i in range(len(C)) if C[i][k] == v]):.3f}' for v in OPT[k]]) for k in OPT]
    jobs = {(int(i), h, s) for o, h in enumerate(N) for i in {0, 1, best[o], *top5[o]} for s in range(3)}
    with ProcessPoolExecutor(9) as ex: R = {a: (te, p) for a, te, p in ex.map(outer, sorted(jobs))}
    def make(pick): P = np.zeros((len(Y), 3)); [P.__setitem__(R[(int(i), h, s)][0], P[R[(int(i), h, s)][0]] + R[(int(i), h, s)][1]) for o, h in enumerate(N) for i in pick(o) for s in range(3)]; return P / P.sum(1, keepdims=True)
    B = {'default settings': make(lambda o: [0]), 'default, richer signals': make(lambda o: [1]), 'tuned (best for the others)': make(lambda o: [best[o]]), 'tuned (five best averaged)': make(lambda o: top5[o])}
    T0 = pickle.load(open('cache/tab-0-ABCDEFGHI.pkl', 'rb')); B['TabPFN, for comparison'] = np.concatenate([T0[h][0] for h in N])
    rows = json.load(open('marks.json')); blk = np.array([f'{x}{q//1200}' for x, q, _, _ in rows]); ub = np.unique(blk); wh = {b: np.where(blk == b)[0] for b in ub}; rng = np.random.default_rng(0); bs = [np.concatenate([wh[b] for b in rng.choice(ub, len(ub))]) for _ in range(1000)]; base = np.array([ap(B['default settings'][i], Y[i]) for i in bs])
    print('\non the drive left out:'); [print(f'{n:28s} {ap(p, Y):.3f} vs default', '%+.3f to %+.3f' % tuple(np.percentile(np.array([ap(p[i], Y[i]) for i in bs]) - base, [2.5, 97.5]))) for n, p in B.items()]
    [report(n, p, Y) for n, p in B.items()]; pickle.dump(B, open('cache/tune2.pkl', 'wb')); print('chosen per drive:', best, 'seconds', round(time.time() - t))
