"""Is it cheating? Shuffled judgements must ruin it; hiding the later signals must not change the moments or what the coach sees."""
from run1 import *
import moments as M, drives
_, FC, K, Y, D = S['coach']
def one(h):
    rng = np.random.default_rng(1); y = Y.copy()
    for k in range(8): i = np.where((K[:, k] == 1) & (Y < 3))[0]; y[i] = rng.permutation(y[i])
    tr = np.where((D != h) & (Y < 3))[0]; return h, Trees().fit(FC[tr], y[tr], weights(y[tr]), 0, 80).predict(FC[D == h])
if __name__ == '__main__':
    P = np.zeros((len(Y), 3))
    with ProcessPoolExecutor(5) as ex:
        for h, p in ex.map(one, DRIVES): P[D == h] = p
    report('judgements shuffled', P, Y)
    full = read('H'); late = 0; n = 0; ref = M.moments('H'); real = M.read
    for t, k, _ in ref[::6]:   # cut the recording 1.5 s after each moment, pad with a frozen last value
        if t + 60 > len(full['speed']): continue
        cut = {a: np.r_[v[:t + 15], np.full(len(v) - t - 15, v[t + 14])] for a, v in full.items()}; M.read = lambda x: cut
        n += 1; ok = any(a == t and b == k for a, b, _ in M.moments('H')); late += not ok
        if not ok: print('  needs later signals:', t / 10, k)
    M.read = real; print(f'moments found with nothing after 1.5 s: {n - late} of {n}')
    R = pickle.load(open('cache/run1.pkl', 'rb')); T = [(x, t, k, s) for x in DRIVES for t, k, s in moments_all()] if 0 else [(x, t, k, s) for x in DRIVES for t, k, s in M.moments(x)]
    b = [i for i, (x, t, k, s) in enumerate(T) if k == 'brake' and Y[i] == 2 and float(s.split('hardest')[1].split()[0]) >= 1.7 and 1.5 < float(s.split('@')[1].split('s')[0]) and float(s.split('bump')[1].split('@')[0]) >= 2]
    for w in ('coach', 'checker'): print(f'hard braking then a bump, wrongly corrected by {w}:', int((R[(w, 'both')][b].argmax(1) == 0).sum()), 'of', len(b))
