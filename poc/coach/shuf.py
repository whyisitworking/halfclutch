"""For the plan: the score when judgements are shuffled within each kind. (after tune2.py)"""
from tune import *
BEST = dict(rounds=120, rate=.05, depth=5, leaf=2., l2=2., cols=.15, rows=.7, rare=.5, bins=8, feats='rich')
import tune
kind = X[:, -8:].argmax(1)
def one(a):
    h, s = a; y = Y.copy(); rng = np.random.default_rng(s)
    if s: 
        for k in range(8): i = np.where((kind == k) & (Y < 3))[0]; y[i] = rng.permutation(y[i])
    tune.Y = y; te = np.where(D == h)[0]; return a, te, tune.run(np.where((D != h) & (Y < 3))[0], te, BEST, 0)
if __name__ == '__main__':
    R = {s: np.zeros((len(Y), 3)) for s in range(6)}
    with ProcessPoolExecutor(8) as ex:
        for (h, s), te, p in ex.map(one, [(h, s) for s in R for h in N]): R[s][te] = p
    print('real', round(ap(R[0], Y), 3), 'shuffled', [round(ap(R[s], Y), 3) for s in range(1, 6)])
