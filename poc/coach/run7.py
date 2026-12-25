"""Were the neural networks treated fairly? Give them the same summaries the trees get. (after run5.py)"""
from run5 import *
class Mix(nn.Module):
    raw = True
    def __init__(s, c, k, h=24): super().__init__(); s.n = Net(c, 8, h); s.f = nn.Sequential(nn.Linear(k, 48), nn.ReLU(), nn.Dropout(.4), nn.Linear(48, 48), nn.ReLU(), nn.Dropout(.3), nn.Linear(48, 3)); s.g = nn.Parameter(torch.tensor(1. if s.raw else 0.), requires_grad=s.raw)
    def forward(s, x, k): o = s.f(k); return o + s.g * s.n(x, k[:, -8:]) if s.raw else o
class Sums(Mix): raw = False
def job7(a):
    n, h, s = a; tr = np.where((D != h) & (Y < 3))[0]; te = np.where(D == h)[0]; m, d = X[tr].mean(0), X[tr].std(0) + .05; Z = np.clip((X - m) / d, -4, 4); Z[:, -8:] = K; p = Deep().fit({'network on summaries': Sums, 'network on both': Mix}[n], W[tr], Z[tr], Y[tr], weights(Y[tr]), s, epochs=60).predict(W[te], Z[te]); return a, te, p
if __name__ == '__main__':
    A, _ = pickle.load(open('cache/run5.pkl', 'rb')); R = {}
    with ProcessPoolExecutor(5) as ex:
        for (n, h, s), te, p in ex.map(job7, [(n, h, s) for n in ('network on summaries', 'network on both') for h in DRIVES for s in range(3)]): R.setdefault(n, np.zeros((len(Y), 3)))[te] += p / 3
    for n, p in R.items(): print(f'{n:24s} {ap(p, Y):.2f} | with boosted trees {ap(p + A["boosted trees"], Y):.2f}')
    print('boosted trees            %.2f' % ap(A['boosted trees'], Y)); print('trees + InceptionTime-like %.2f' % ap(A['boosted trees'] + A['InceptionTime-like'], Y))
    m = Trees().fit(X[Y < 3], Y[Y < 3], weights(Y[Y < 3])); cnt = lambda t: 1 + cnt(t[2]) + cnt(t[3]) if isinstance(t, tuple) else 0; print('questions in the whole tree model:', sum(cnt(t) for ts in m.t for t in ts), 'and at most', 3 * 3 * len(m.t), 'asked per moment')
