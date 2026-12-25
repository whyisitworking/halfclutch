"""Can a small model judge moments the way Claude did, in a drive it has never seen?"""
from data import *; from models import *; from concurrent.futures import ProcessPoolExecutor; import time, pickle
S = {'coach': load(15), 'checker': load(80)}
def weights(y): c = np.bincount(y, minlength=3); return (len(y) / 3 / np.maximum(c, 1))[y] ** .5
def fitpredict(who, model, tr, te, y, w, seed):
    W, X, K, _, _ = S[who]
    if model == 'trees': return Trees().fit(X[tr], y, w, seed).predict(X[te])
    return Neural().fit(W[tr], K[tr], y, w, seed).predict(W[te], K[te])
def job(a):
    who, model, hold, seed = a; _, _, _, y, d = S[who]; tr = np.where((d != hold) & (y < 3))[0]; te = np.where(d == hold)[0]
    return a, te, fitpredict(who, model, tr, te, y[tr], weights(y[tr]), seed)
def report(name, p, y, k=None):
    m = p.argmax(1); say = m < 2; ok = say & (m == y); un = say & (y == 3); bad = say & ~ok & ~un; opp = ((m == 0) & (y == 1)) | ((m == 1) & (y == 0))
    print(f"{name:26s} speaks {say.sum():3d}: right {ok.sum():3d}, wrong {bad.sum():3d} (opposite {opp.sum()}), I was unsure {un.sum():3d} | of what's right to say, says {ok.sum()/(y<2).sum()*100:3.0f}% | right {ok.sum()/max(ok.sum()+bad.sum(),1)*100:3.0f}%, or {ok.sum()/max(say.sum(),1)*100:.0f}% counting my unsure ones")
if __name__ == '__main__':
    t = time.time(); _, _, K, y, d = S['coach']; J = [(a, m, h, s) for a in S for m in ('trees', 'net') for h in DRIVES for s in range(3)]; P = {}
    with ProcessPoolExecutor(8) as ex:
        for (a, m, h, s), te, p in ex.map(job, J): P.setdefault((a, m), np.zeros((len(y), 3)))[te] += p / 3
    print('moments', len(y), 'fix', (y == 0).sum(), 'good', (y == 1).sum(), 'quiet', (y == 2).sum(), 'unsure', (y == 3).sum())
    rng = np.random.default_rng(0); sh = y.copy(); g = np.zeros((len(y), 3))
    for k in range(8):   # guessing: same mix as my marks for that kind of moment
        i = np.where(K[:, k] == 1)[0]; pr = np.bincount(np.minimum(y[i], 2), minlength=3) / len(i); g[i] = np.eye(3)[rng.choice(3, len(i), p=pr)]
    report('educated guessing', g, y)
    for k, p in P.items(): report(' '.join(k), p, y)
    for w in ('coach', 'checker'): P[(w, 'both')] = (P[(w, 'trees')] + P[(w, 'net')]) / 2; report(w + ' trees+net', P[(w, 'both')], y)
    print('\nby kind, coach trees+net'); p = P[('coach', 'both')]
    for i, k in enumerate(KINDS): j = K[:, i] == 1; report('  ' + k, p[j], y[j])
    pickle.dump(P, open('cache/run1.pkl', 'wb')); print('seconds', round(time.time() - t))
