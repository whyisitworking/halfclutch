"""Two small learners. Both give the chance of: fix, good, quiet."""
import numpy as np, torch, torch.nn as nn, torch.nn.functional as F
torch.set_num_threads(1)
# ---------- decision trees that learn their own questions ----------
def grow(B, g, h, depth, rng):
    n, f = B.shape; cols = rng.choice(f, max(f // 4, 1), replace=False); G, H = g.sum(), h.sum(); leaf = -G / (H + 2)
    if depth == 0 or n < 12: return leaf
    best = (1e-3, None)
    off = np.arange(len(cols)) * 16; idx = (B[:, cols] + off).ravel(); m = len(cols) * 16
    gl = np.bincount(idx, np.repeat(g, len(cols)), m).reshape(-1, 16).cumsum(1); hl = np.bincount(idx, np.repeat(h, len(cols)), m).reshape(-1, 16).cumsum(1)
    gain = gl**2 / (hl + 2) + (G - gl)**2 / (H - hl + 2) - G * G / (H + 2); gain[(hl < 1) | (H - hl < 1)] = 0
    j = np.unravel_index(gain.argmax(), gain.shape)
    if gain[j] < 1e-3: return leaf
    c = cols[j[0]]; L = B[:, c] <= j[1]
    return (c, j[1], grow(B[L], g[L], h[L], depth - 1, rng), grow(B[~L], g[~L], h[~L], depth - 1, rng))
def ask(t, B):
    if not isinstance(t, tuple): return np.full(len(B), t)
    L = B[:, t[0]] <= t[1]; r = np.empty(len(B)); r[L] = ask(t[2], B[L]); r[~L] = ask(t[3], B[~L]); return r
class Trees:
    def fit(s, X, y, w, seed=0, rounds=120):
        rng = np.random.default_rng(seed); s.q = np.quantile(X, np.linspace(0, 1, 17)[1:-1], axis=0); B = s.bins(X); s.t = []; z = np.zeros((len(y), 3)); Y = np.eye(3)[y] if y.ndim == 1 else y
        for _ in range(rounds):
            p = np.exp(z - z.max(1, keepdims=True)); p /= p.sum(1, keepdims=True); r = rng.random(len(y)) < .7
            ts = [grow(B[r], ((p[:, k] - Y[:, k]) * w)[r], (p[:, k] * (1 - p[:, k]) * w)[r], 3, rng) for k in range(3)]; s.t.append(ts)
            z += .1 * np.stack([ask(t, B) for t in ts], 1)
        return s
    def bins(s, X): return np.stack([np.searchsorted(s.q[:, j], X[:, j]) for j in range(X.shape[1])], 1)
    def predict(s, X):
        B = s.bins(X); z = sum(.1 * np.stack([ask(t, B) for t in ts], 1) for ts in s.t); p = np.exp(z - z.max(1, keepdims=True)); return p / p.sum(1, keepdims=True)
# ---------- a small neural network on the raw signals ----------
class Net(nn.Module):
    def __init__(s, c, kinds, h=24):
        super().__init__(); s.a = nn.Conv1d(c, h, 7, 2, 3); s.b = nn.Conv1d(h, h, 5, 2, 2); s.c = nn.Conv1d(h, h, 5, 2, 2); s.k = nn.Linear(kinds, h); s.o = nn.Sequential(nn.Dropout(.3), nn.Linear(h * 4, 32), nn.ReLU(), nn.Dropout(.3), nn.Linear(32, 3))
    def forward(s, x, k):
        x = F.relu(s.a(x)); x = F.relu(s.b(x)) ; x = F.relu(s.c(x)); return s.o(torch.cat([x.mean(2), x.amax(2), x[:, :, -1], s.k(k)], 1))
class Neural:
    def fit(s, W, K, y, w, seed=0, epochs=60):
        torch.manual_seed(seed); s.n = Net(W.shape[1], K.shape[1]); o = torch.optim.AdamW(s.n.parameters(), 3e-3, weight_decay=.02); W, K, w = (torch.tensor(a, dtype=torch.float32) for a in (W, K, w)); Y = torch.tensor(np.eye(3)[y] if y.ndim == 1 else y, dtype=torch.float32)
        sch = torch.optim.lr_scheduler.OneCycleLR(o, 6e-3, epochs * (len(y) // 32 + 1))
        for _ in range(epochs):
            for i in torch.randperm(len(y)).split(32):
                x = W[i] * (1 + .05 * torch.randn(len(i), W.shape[1], 1)) + .03 * torch.randn_like(W[i]); l = -(Y[i] * F.log_softmax(s.n(x, K[i]), 1)).sum(1); l = (l * w[i]).mean(); o.zero_grad(); l.backward(); o.step(); sch.step()
        s.n.eval(); return s
    def predict(s, W, K):
        with torch.no_grad(): return F.softmax(s.n(torch.tensor(W, dtype=torch.float32), torch.tensor(K, dtype=torch.float32)), 1).numpy()
