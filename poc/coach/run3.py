"""No feedback at all: does 'unusual for this driver' find mistakes? And how sure must the coach be before speaking?"""
from run1 import *
_, FC, K, Y, D = S['coach']; Z = (FC - FC.mean(0)) / (FC.std(0) + .3); nov = np.zeros(len(Y))
for h in DRIVES:
    for k in range(8):
        a = np.where((D == h) & (K[:, k] == 1))[0]; b = np.where((D != h) & (K[:, k] == 1))[0]
        if len(a) and len(b): d = np.sort(((Z[a][:, None] - Z[b][None])**2).mean(2), 1)[:, :5].mean(1); nov[a] = d
def auc(a, b): return (a[:, None] > b[None]).mean()
print('unusual = ? 0.50 means no better than a coin toss')
for i, k in enumerate(KINDS):
    j = K[:, i] == 1; f, g, q = (nov[j & (Y == c)] for c in (0, 1, 2)); print(f'  {k:7s}', *[f'{n} {auc(a, b):.2f}' for n, a, b in (('mistake vs ordinary', f, q), ('good vs ordinary', g, q), ('mistake vs good', f, g)) if len(a) > 4 and len(b) > 4])
P = pickle.load(open('cache/run1.pkl', 'rb'))[('coach', 'both')]; m = P.argmax(1)
print('\nhow sure before speaking'); hrs = 9564 / 3600
for th in (0, .5, .6, .7, .8, .9):
    s = (m < 2) & (P.max(1) >= th); ok = s & (m == Y); bad = s & (Y < 3) & ~ok; print(f'  {th:.1f}: speaks {s.sum()/hrs:3.0f} an hour, right {ok.sum()/max(ok.sum()+bad.sum(),1)*100:3.0f}%, wrong {bad.sum()/hrs:4.1f} an hour, says {ok.sum()/(Y<2).sum()*100:3.0f}%  | corrections only: right {(ok&(m==0)).sum()}, wrong {(bad&(m==0)).sum()}, unsure {(s&(m==0)&(Y==3)).sum()}')
print('\nwhere it disagrees most with my marks'); from moments import moments
T = {(x, t, k): s for x in DRIVES for t, k, s in moments(x)}; rows = json.load(open('marks.json')); dis = [(P[i, m[i]] - P[i, Y[i]], i) for i in range(len(Y)) if Y[i] < 3 and m[i] != Y[i]]
for d, i in sorted(dis)[::-1][:36]: x, t, k, l = rows[i]; print(f'  {x}{t//600:02d}:{t//10%60:02d} {k} mine={l} model={["fix","good","quiet"][m[i]]} {d:.2f} |', T[(x, t, k)])
