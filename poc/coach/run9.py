"""TabPFN against the trees, and small trees taught by it. (after run8.py)"""
from run5 import *
def mixes(h):
    rng = np.random.default_rng(7); pool = np.where(D != h)[0]; k = K.argmax(1); a = rng.choice(pool, 2500); b = np.array([rng.choice(pool[k[pool] == k[i]]) for i in a]); m = rng.uniform(.5, 1, (2500, 1)); return np.r_[m * X[a] + (1 - m) * X[b], X[pool[Y[pool] == 3]]]
T0 = pickle.load(open('cache/tab-0-ABCDEFGHI.pkl', 'rb')); T1 = {**pickle.load(open('cache/tab-1-ABCD.pkl', 'rb')), **pickle.load(open('cache/tab-1-EFGHI.pkl', 'rb'))}
def taught(a):
    who, h, s = a; tr = np.where((D != h) & (Y < 3))[0]; te = D == h; Z = mixes(h); q = T0[h][1] if who == 'TabPFN' else Trees().fit(X[tr], Y[tr], weights(Y[tr]), s + 10).predict(Z); w = weights(Y[tr])
    return a, Trees().fit(np.r_[X[tr], Z], np.r_[np.eye(3)[Y[tr]], q], np.r_[w, np.full(len(Z), .3)], s, 200).predict(X[te])
if __name__ == '__main__':
    t0 = time.time(); A, P = pickle.load(open('cache/run5.pkl', 'rb')); g = lambda T: np.concatenate([T[h][0] for h in DRIVES]); assert (D == np.concatenate([[h] * (D == h).sum() for h in DRIVES])).all()
    B = {'boosted trees': A['boosted trees'], 'TabPFN': (g(T0) + g(T1)) / 2, 'TabPFN + trees': (g(T0) + g(T1)) / 2 + A['boosted trees']}; print('TabPFN single runs', round(ap(g(T0), Y), 3), round(ap(g(T1), Y), 3))
    with ProcessPoolExecutor(8) as ex:
        for (who, h, s), p in ex.map(taught, [(w, h, s) for w in ('TabPFN', 'themselves') for h in DRIVES for s in range(3)]): B.setdefault('trees taught by ' + who, np.zeros((len(Y), 3)))[D == h] += p / 3
    rows = json.load(open('marks.json')); blk = np.array([f'{x}{t//1200}' for x, t, _, _ in rows]); ub = np.unique(blk); wh = {b: np.where(blk == b)[0] for b in ub}; rng = np.random.default_rng(0); bs = [np.concatenate([wh[b] for b in rng.choice(ub, len(ub))]) for _ in range(1000)]; base = np.array([ap(B['boosted trees'][i], Y[i]) for i in bs])
    for n, p in B.items():
        p = p / p.sum(1, keepdims=True); q = np.array([ap(p[i], Y[i]) for i in bs]) - base; s = np.sort(p[:, :2].max(1) - p[:, 2])[-200]; say = p[:, :2].max(1) - p[:, 2] >= s; c = p[:, :2].argmax(1); ok = (say & (c == Y)).sum(); un = (say & (Y == 3)).sum()
        print(f'{n:28s} {ap(p, Y):.3f} vs trees {np.percentile(q, 2.5):+.2f} to {np.percentile(q, 97.5):+.2f} | 200 surest: right {ok}, wrong {200 - ok - un}, unsure {un} | by drive', *[f'{h}{ap(p[D == h], Y[D == h]):.2f}' for h in DRIVES if h != 'G'])
    for n in ('boosted trees', 'TabPFN', 'trees taught by TabPFN'): report(n, B[n], Y)
    print('seconds', round(time.time() - t0))
