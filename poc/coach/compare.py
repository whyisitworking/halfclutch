"""The coach with and without the newest marks, on the same moments, each drive judged by trees that never saw it (eval.py old, then eval.py).
Whole drives are drawn again and again to see how much of a difference could be luck."""
import pickle, numpy as np
from eval import Y, D, NEWER
P = {w: pickle.load(open(f'cache/eval-{w}.pkl', 'rb')) for w in ('old', 'new')}
def ap(p, y):
    o = np.argsort(-p, kind='stable'); h = y[o]; return (np.cumsum(h) / np.arange(1, len(h) + 1))[h].mean() if h.any() else np.nan
def score(p, m):
    y, q = Y[m], p[m]; s = y < 3; a = q.argmax(1); red, green = a == 0, a == 1
    return np.array([np.mean([ap(q[s, 0], y[s] == 0), ap(q[s, 1], y[s] == 1)]), (a[s] == y[s]).mean(), (red & (y == 0)).sum() / max((y == 0).sum(), 1), (red & (y == 0)).sum() / max(red.sum(), 1),
                     (green & (y == 1)).sum() / max((y == 1).sum(), 1), (green & (y == 1)).sum() / max(green.sum(), 1), (red & (y == 1)).sum() + (green & (y == 0)).sum()])
NAMES = ['ranking score', 'right when sure', 'mistakes caught', 'reds that are mistakes', 'good found', 'greens that are good', 'opposite (count)']
rng = np.random.default_rng(0)
for title, m in (('A to K', ~NEWER), ('L to P', NEWER), ('all', NEWER | True)):
    ds = np.unique(D[m]); idx = {x: np.where(D == x)[0] for x in ds}; a, b = score(P['old'], np.where(m)[0]), score(P['new'], np.where(m)[0]); B = []
    for _ in range(400):
        i = np.concatenate([idx[x] for x in rng.choice(ds, len(ds))]); B.append(score(P['new'], i) - score(P['old'], i))
    lo, hi = np.nanpercentile(B, [5, 95], axis=0); print(f'\n{title}: {m.sum()} moments, {len(ds)} drives\n{"":24s}{"before":>8s}{"after":>8s}   change, 90% of the time between')
    for n, x, y, l, h in zip(NAMES, a, b, lo, hi): print(f'{n:24s}{x:8.3f}{y:8.3f}   {y - x:+.3f}  ({l:+.3f} to {h:+.3f})')
