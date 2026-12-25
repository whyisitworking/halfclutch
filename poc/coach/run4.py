"""20% of the judgements spoiled on purpose: can two models find each other's bad examples? And learning drive by drive from 'that was wrong'."""
from run1 import *
from run2 import ap
_, FC, _, Y, D = S['coach']; FK = S['checker'][1]; N = list(DRIVES)
def noisy(a):
    h, r = a; rng = np.random.default_rng(r); y = Y.copy(); f = rng.random(len(y)) < .2; y[f] = (y[f] + rng.integers(1, 3, f.sum())) % 3; tr = np.where((D != h) & (Y < 3))[0]; te = np.where(D == h)[0]; o = {}
    fit = lambda X, i, v=y: Trees().fit(X[i], v[i], weights(v[i]), r, 80); o['clean'] = fit(FC, tr, Y).predict(FC[te]); o['spoiled, one model'] = fit(FC, tr).predict(FC[te])
    half = rng.permutation(tr); A, B = half[::2], half[1::2]; pr = np.zeros((len(y), 3)); pr[B] = fit(FC, A).predict(FC[B]); pr[A] = fit(FK, B).predict(FK[A]); keep = tr[pr[tr, y[tr]] > .2]
    o['spoiled, each cleans the other'] = fit(FC, keep).predict(FC[te]); return a, te, o, (f[tr].sum(), (f[tr] & ~np.isin(tr, keep)).sum(), len(tr) - len(keep))
def online(r):
    rng = np.random.default_rng(r); order = [x for x in rng.permutation(N)]; start = order[:2]; res = {}
    for mode in ('never learns', 'told right or wrong when it speaks', 'also told what it missed'):
        have = np.where(np.isin(D, start) & (Y < 3))[0]; soft = np.eye(3)[Y[have]]; m = Trees().fit(FC[have], Y[have], weights(Y[have]), r, 80); tot = np.zeros(4)
        for n, x in enumerate(order[2:]):
            i = np.where((D == x) & (Y < 3))[0]; a = m.predict(FC[i]).argmax(1)
            if n >= 3: tot += [((a < 2) & (a == Y[i])).sum(), ((a < 2) & (a != Y[i])).sum(), (Y[i] < 2).sum(), 1]
            if mode == 'never learns': continue
            # 'wrong' only rules out what it said; it does not say what was right. 'Missed' adds the moments it should have spoken about.
            new = i[(a < 2) | ((mode[0] == 'a') & (Y[i] < 2))]; g = m.predict(FC[new]); say = g.argmax(1); e = np.eye(3)[Y[new]]; bad = (say < 2) & (say != Y[new])
            u = g.copy(); u[np.arange(len(new)), say] = 0; u /= u.sum(1, keepdims=True); e[bad] = u[bad]
            soft = np.r_[soft, e]; have = np.r_[have, new]; m = Trees().fit(FC[have], soft, weights(soft.argmax(1)), r, 80)
        res[mode] = tot
    return res
if __name__ == '__main__':
    t = time.time()
    with ProcessPoolExecutor(4) as ex:
        R = {}; C = []
        for (h, r), te, o, c in ex.map(noisy, [(h, r) for r in range(3) for h in N]):
            C.append(c)
            for k, p in o.items(): R.setdefault(k, {}).setdefault(r, np.zeros((len(Y), 3)))[te] = p
        for k, v in R.items(): print(f'{k:32s} score', *[f'{ap(p, Y):.2f}' for p in v.values()])
        c = np.array(C).sum(0); print(f'of the spoiled ones, removed {c[1]/c[0]*100:.0f}%; of what it removed, {c[1]/c[2]*100:.0f}% was really spoiled')
        Q = list(ex.map(online, range(8)))
    for m in Q[0]: s = sum(q[m] for q in Q); print(f'{m:36s} right {s[0]/(s[0]+s[1])*100:.0f}%, says {s[0]/s[2]*100:.0f}%')
    print('seconds', round(time.time() - t))
