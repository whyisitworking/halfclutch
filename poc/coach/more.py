"""The other candidates. Default settings throughout; the only tuned number is picked inside the training drives."""
from models import *
def logistic(X, y, w, lam):
    X = torch.tensor(np.c_[X, np.ones(len(X))], dtype=torch.float64); Y = torch.tensor(np.eye(3)[y]); w = torch.tensor(w); W = torch.zeros(X.shape[1], 3, dtype=torch.float64, requires_grad=True); o = torch.optim.LBFGS([W], max_iter=80, line_search_fn='strong_wolfe')
    def f(): o.zero_grad(); l = -((Y * F.log_softmax(X @ W, 1)).sum(1) * w).mean() + lam * (W[:-1]**2).sum(); l.backward(); return l
    o.step(f); return W.detach().numpy()
def soft(z): p = np.exp(z - z.max(1, keepdims=True)); return p / p.sum(1, keepdims=True)
class Linear:
    """Logistic regression, strength picked by leaving training drives out."""
    lams = (.0003, .001, .003, .01, .03)
    def fit(s, X, y, w, d):
        s.m, s.s = X.mean(0), X.std(0) + 1e-2; Z = (X - s.m) / s.s; g = [x for x in np.unique(d)][::3]; best = []
        for l in s.lams:
            e = 0
            for h in g: a, b = d != h, d == h; p = soft(np.c_[Z[b], np.ones(b.sum())] @ logistic(Z[a], y[a], w[a], l)); e -= (np.log(p[np.arange(b.sum()), y[b]] + 1e-6) * w[b]).sum()
            best.append(e)
        s.W = logistic(Z, y, w, s.lams[int(np.argmin(best))]); return s
    def predict(s, X): return soft(np.c_[(X - s.m) / s.s, np.ones(len(X))] @ s.W)
def forest_tree(X, Y, w, rng, depth=0):
    c = (Y * w[:, None]).sum(0); p = c / c.sum()
    if len(X) < 6 or p.max() > .999 or depth > 14: return p
    best = (1e9, None)
    for j in rng.choice(X.shape[1], 18, replace=False):
        for t in X[rng.choice(len(X), 4), j]:
            L = X[:, j] <= t
            if 2 < L.sum() < len(X) - 2:
                a = (Y[L] * w[L, None]).sum(0); b = c - a; g = a.sum() - (a**2).sum() / a.sum() + b.sum() - (b**2).sum() / b.sum()
                if g < best[0]: best = (g, j, t, L)
    if best[1] is None: return p
    _, j, t, L = best; return (j, t, forest_tree(X[L], Y[L], w[L], rng, depth + 1), forest_tree(X[~L], Y[~L], w[~L], rng, depth + 1))
def walk(t, X):
    if not isinstance(t, tuple): return np.tile(t, (len(X), 1))
    L = X[:, t[0]] <= t[1]; r = np.empty((len(X), 3)); r[L] = walk(t[2], X[L]); r[~L] = walk(t[3], X[~L]); return r
class Forest:
    def fit(s, X, y, w, seed):
        rng = np.random.default_rng(seed); s.t = []
        for _ in range(100): i = rng.integers(0, len(y), len(y)); s.t.append(forest_tree(X[i], np.eye(3)[y[i]], w[i], rng))
        return s
    def predict(s, X): return np.mean([walk(t, X) for t in s.t], 0)
class Nearest:
    def fit(s, X, y, w): s.m, s.s = X.mean(0), X.std(0) + .1; s.X, s.y, s.w = (X - s.m) / s.s, np.eye(3)[y], w; return s
    def predict(s, X): d = (((X - s.m) / s.s)[:, None] - s.X[None]); d = (d**2).mean(2); k = np.exp(-d / np.sort(d, 1)[:, 7:8]) * s.w; return k @ s.y / k.sum(1, keepdims=True)
class Kernel:
    """A Gaussian process style classifier (kernel regression on the marks)."""
    def fit(s, X, y, w):
        s.m, s.s = X.mean(0), X.std(0) + .1; s.X = (X - s.m) / s.s; D = ((s.X[:, None] - s.X[None])**2).mean(2); s.g = np.median(D) / 2; s.a = np.linalg.solve(np.exp(-D / s.g) + np.diag(.3 / w), np.eye(3)[y] - 1 / 3); return s
    def predict(s, X): D = ((((X - s.m) / s.s)[:, None] - s.X[None])**2).mean(2); return soft(4 * np.exp(-D / s.g) @ s.a)
class Rocket:
    """MiniRocket's idea: many random filters, how often each one fires, then one linear layer."""
    def fit(s, W, K, y, w, d, seed, n=1500):
        rng = np.random.default_rng(seed); s.k = []; T = torch.tensor(W, dtype=torch.float32)
        for dil in (1, 2, 4, 8, 12):
            m = n // 5; k = np.zeros((m, W.shape[1], 9), np.float32)
            for i in range(m): c = rng.choice(W.shape[1], rng.integers(1, 4), replace=False); v = -np.ones(9); v[rng.choice(9, 3, replace=False)] = 2; k[i, c] = v * rng.choice([-1, 1], (len(c), 1))
            k = torch.tensor(k); o = F.conv1d(T, k, dilation=dil); b = torch.tensor(np.array([np.quantile(o[rng.integers(len(W)), i].numpy(), rng.uniform(.1, .9)) for i in range(m)], np.float32)); s.k.append((k, dil, b))
        s.l = Linear(); s.l.lams = (.003, .01, .03, .1); s.l.fit(s.feat(W, K), y, w, d); return s
    def feat(s, W, K):
        T = torch.tensor(W, dtype=torch.float32); r = []
        for k, dil, b in s.k: o = F.conv1d(T, k, dilation=dil) > b[None, :, None]; h = o.shape[2] // 2; r += [o.float().mean(2), o[:, :, h:].float().mean(2)]
        return np.c_[torch.cat(r, 1).numpy(), K]
    def predict(s, W, K): return s.l.predict(s.feat(W, K))
class GRUNet(nn.Module):
    def __init__(s, c, k, h=32): super().__init__(); s.r = nn.GRU(c, h, batch_first=True); s.k = nn.Linear(k, h); s.o = nn.Sequential(nn.Dropout(.3), nn.Linear(h * 3, 3))
    def forward(s, x, k): a, _ = s.r(x.transpose(1, 2)[:, ::2]); return s.o(torch.cat([a[:, -1], a.mean(1), s.k(k)], 1))
class Former(nn.Module):
    def __init__(s, c, k, h=32):
        super().__init__(); s.i = nn.Conv1d(c, h, 5, 5); s.p = nn.Parameter(torch.randn(1, 23, h) * .02); s.e = nn.TransformerEncoder(nn.TransformerEncoderLayer(h, 4, 64, .2, batch_first=True, norm_first=True), 2, enable_nested_tensor=False); s.k = nn.Linear(k, h); s.o = nn.Sequential(nn.LayerNorm(h), nn.Linear(h, 3))
    def forward(s, x, k): a = s.i(x).transpose(1, 2); return s.o(s.e(torch.cat([s.k(k)[:, None], a + s.p[:, :a.shape[1]]], 1))[:, 0])
class Incep(nn.Module):
    def __init__(s, c, k, h=12):
        super().__init__(); s.b = nn.ModuleList(); i = c
        for _ in range(3): s.b.append(nn.ModuleList([nn.Conv1d(i, h, q, padding=q // 2) for q in (5, 11, 21)] + [nn.BatchNorm1d(h * 3)])); i = h * 3
        s.k = nn.Linear(k, i); s.o = nn.Sequential(nn.Dropout(.3), nn.Linear(i * 2 + i, 3))
    def forward(s, x, k):
        for a, b, c, n in s.b: x = F.relu(n(torch.cat([a(x), b(x), c(x)], 1)))
        return s.o(torch.cat([x.mean(2), x[:, :, -10:].mean(2), s.k(k)], 1))
class Deep(Neural):
    def fit(s, kind, *a, **k):
        import models; old = models.Net; models.Net = kind
        try: return Neural.fit(s, *a, **k)
        finally: models.Net = old
