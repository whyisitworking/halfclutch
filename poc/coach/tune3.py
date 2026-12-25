"""Is the gain from the settings, or only from averaging more models? (after tune2.py)"""
from tune import *
def cnt(t): return 1 + cnt(t[2]) + cnt(t[3]) if isinstance(t, tuple) else 0
if __name__ == '__main__':
    B = pickle.load(open('cache/tune2.pkl', 'rb')); R = {}
    with ProcessPoolExecutor(9) as ex:
        for (i, h, s), te, p in ex.map(outer, [(i, h, s) for i in (0, 1) for h in N for s in range(15)]): R.setdefault((i, s), np.zeros((len(Y), 3)))[te] = p
    for i, n in ((0, 'default'), (1, 'default, richer signals')):
        one = [ap(R[(i, s)], Y) for s in range(15)]; r = [((p := R[(i, s)].argmax(1)) < 2) & (Y < 3) for s in range(15)]; ok = [(R[(i, s)].argmax(1)[q] == Y[q]).mean() * 100 for s, q in zip(range(15), r)]
        B[n + ' x15'] = np.mean([R[(i, s)] for s in range(15)], 0); print(f'{n}: one model {min(one):.3f}-{max(one):.3f}, right {min(ok):.0f}-{max(ok):.0f}% by luck of the seed; 15 averaged {ap(B[n + " x15"], Y):.3f}')
    rows = json.load(open('marks.json')); blk = np.array([f'{x}{q//1200}' for x, q, _, _ in rows]); ub = np.unique(blk); wh = {b: np.where(blk == b)[0] for b in ub}; rng = np.random.default_rng(0); bs = [np.concatenate([wh[b] for b in rng.choice(ub, len(ub))]) for _ in range(1000)]; t = 'tuned (five best averaged)'
    for n in ('default x15', 'default, richer signals x15'): print('tuned minus', n, '%+.3f to %+.3f' % tuple(np.percentile([ap(B[t][i], Y[i]) - ap(B[n][i], Y[i]) for i in bs], [2.5, 97.5])))
    report('default x15', B['default x15'], Y); report(t, B[t], Y)
