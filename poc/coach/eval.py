"""Each drive judged by trees that never saw it.  python3 eval.py [old]: 'old' teaches without the marks of the five drives of the night to 27 December, so on those five it is the coach as it was."""
import sys, live as L, numpy as np, json, pickle, time
from live import *
from collections import Counter
L.NAMES = NAMES = list(DRIVES)
L.ROWS = ROWS = marks(); NEWER = np.array([r[0] in 'LMNOP' for r in ROWS]); L.Y = Y = np.array([data.LAB[r[3]] for r in ROWS]); D = np.array([r[0] for r in ROWS]); K = np.array([r[2] for r in ROWS])
if __name__ == '__main__':
    full = cuts_all(); L.cuts_all = lambda: full; P = np.zeros((len(Y), 3)); t0 = time.time(); old = 'old' in sys.argv
    for x in NAMES:
        L.LEFT = x; m = (D != x) & (Y < 3)
        if old: m &= ~NEWER
        M = L.teach(np.where(m)[0]); P[D == x] = L.judge(M, L.F[D == x])
    pickle.dump(P, open('cache/eval-%s.pkl' % ('old' if old else 'new'), 'wb')); print(round(time.time() - t0), 's')
