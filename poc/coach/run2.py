"""Few judged drives, the rest unjudged. Who should judge the rest: the coach itself, the checker, or both when they agree?"""
from run1 import *
_, FC, _, Y, D = S['coach']; FK = S['checker'][1]; N = list(DRIVES)
def ap(p, y):
    r = []
    for c in (0, 1): j = y < 3; o = np.argsort(-p[j, c]); h = (y[j] == c)[o]; r.append((h.cumsum() / np.arange(1, len(h) + 1))[h].mean())
    return np.mean(r)
def job(a):
    hold, rep, k = a; rng = np.random.default_rng(rep * 50 + N.index(hold)); L = rng.choice([x for x in N if x != hold and x != 'G'], k, replace=False)
    lab = np.where(np.isin(D, L) & (Y < 3))[0]; un = np.where(~np.isin(D, [*L, hold]))[0]; te = np.where(D == hold)[0]; al = np.where((D != hold) & (Y < 3))[0]; f = lambda X, i, y: Trees().fit(X[i], y, weights(y), rep, 80)
    c = f(FC, lab, Y[lab]); h = f(FK, lab, Y[lab]); pc, ph = c.predict(FC[un]), h.predict(FK[un]); out = {'judged drives only': c.predict(FC[te])}
    for nm, p, ok in (('+ coach judges the rest itself', pc, pc.max(1) > .6), ('+ checker judges the rest', ph, ph.max(1) > .6), ('+ both, only where they agree', (pc + ph) / 2, (pc.argmax(1) == ph.argmax(1)) & ((pc + ph).max(1) > 1.2))):
        i = np.r_[lab, un[ok]]; out[nm] = f(FC, i, np.r_[Y[lab], p[ok].argmax(1)]).predict(FC[te])
    out['+ Claude judges the rest'] = f(FC, al, Y[al]).predict(FC[te]) ; return a, te, out
if __name__ == '__main__':
    t = time.time(); R = {}
    with ProcessPoolExecutor(5) as ex:
        for (h, r, k), te, o in ex.map(job, [(h, r, k) for k in (2, 4) for r in range(3) for h in N]):
            for m, p in o.items(): R.setdefault((k, m), {}).setdefault(r, np.zeros((len(Y), 3)))[te] = p
    for (k, m), v in R.items():
        q = []
        for p in v.values(): a = p.argmax(1); s = a < 2; ok = (s & (a == Y)).sum(); q.append((ap(p, Y), ok / (Y < 2).sum(), ok / max((s & (Y < 3)).sum(), 1)))
        q = np.array(q); print(f"{k} judged drives, {m:32s} score {q[:,0].mean():.2f} (runs {q[:,0].min():.2f}-{q[:,0].max():.2f}) says {q[:,1].mean()*100:.0f}% right {q[:,2].mean()*100:.0f}%")
    print('seconds', round(time.time() - t))
