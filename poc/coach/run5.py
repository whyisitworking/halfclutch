"""Every candidate, the same drives, the same marks, one drive left out each time."""
from data import *; from more import *; from run1 import weights, report; from run2 import ap; from concurrent.futures import ProcessPoolExecutor; import time, pickle, sys
W, X, K, Y, D = load(15); NAMES = ['boosted trees', 'random forest', 'logistic regression', 'nearest examples', 'kernel (GP-like)', 'Rocket', 'CNN', 'InceptionTime-like', 'GRU', 'tiny transformer']
def job(a):
    n, h, s = a; tr = np.where((D != h) & (Y < 3))[0]; te = np.where(D == h)[0]; y = Y[tr]; w = weights(y); t = time.time()
    if n == 'boosted trees': m = Trees().fit(X[tr], y, w, s, 120); p = m.predict(X[te])
    elif n == 'random forest': p = Forest().fit(X[tr], y, w, s).predict(X[te])
    elif n == 'logistic regression': p = Linear().fit(X[tr], y, w, D[tr]).predict(X[te])
    elif n == 'nearest examples': p = Nearest().fit(X[tr], y, w).predict(X[te])
    elif n == 'kernel (GP-like)': p = Kernel().fit(X[tr], y, w).predict(X[te])
    elif n == 'Rocket': p = Rocket().fit(W[tr], K[tr], y, w, D[tr], s).predict(W[te], K[te])
    else: p = Deep().fit({'CNN': Net, 'InceptionTime-like': Incep, 'GRU': GRUNet, 'tiny transformer': Former}[n], W[tr], K[tr], y, w, s, epochs=40).predict(W[te], K[te])
    return a, te, p, time.time() - t
if __name__ == '__main__':
    t = time.time(); P = {}; C = {}; same = ('logistic regression', 'nearest examples', 'kernel (GP-like)')
    with ProcessPoolExecutor(8) as ex:
        for (n, h, s), te, p, c in ex.map(job, [(n, h, s) for n in NAMES for h in DRIVES for s in range(1 if n in same else 3)]): P.setdefault((n, s), np.zeros((len(Y), 3)))[te] = p; C[n] = C.get(n, 0) + c
    A = {n: np.mean([p for (m, s), p in P.items() if m == n], 0) for n in NAMES}; pickle.dump((A, P), open('cache/run5.pkl', 'wb'))
    for n in NAMES: print(f'{n:20s} single runs', *[f'{ap(p, Y):.2f}' for (m, s), p in P.items() if m == n], f'| averaged {ap(A[n], Y):.2f} | {C[n]:.0f} cpu s')
    print('seconds', round(time.time() - t))
