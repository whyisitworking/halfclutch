"""Arithmetic only: finds every moment worth judging. It does not say if it was good or bad."""
from drives import *
def runs(b): d = np.diff(np.r_[0, np.asarray(b, int), 0]); return list(zip(np.where(d == 1)[0], np.where(d == -1)[0]))
def moments(name):
    d = read(name); v, r, p, c, b = (d[k] for k in ('speed', 'rpm', 'pedal', 'clutch', 'brake')); n = len(v); out = []
    q = lambda x, i, j: x[max(i, 0):max(min(j, n), max(i, 0) + 1)]
    nxt = lambda x, i, lim: next((k for k in range(i, min(i + lim, n)) if x[k]), None)
    for s, e in runs(c):
        if e + 40 >= n or s < 20: continue
        g0, g1 = gear(d, s - 10, s), gear(d, e + 3, e + 13)
        if g0 and g1 and g0 != g1 and e - s <= 60:
            need = RATIO[g1] * v[e]; br = nxt(b, e, 60)
            out.append((e, 'up' if g1 > g0 else 'down', f"{g0}>{g1} {v[e]:.0f}k from{r[s]:.0f} low{q(r,s,e).min():.0f} let-up{r[e-1]:.0f} need{need:.0f} {(e-s)/HZ:.1f}s gasInClutch{q(p,s+2,e-1).max():.0f} then: gas{q(p,e,e+20).max():.0f} rpm{q(r,e+3,e+20).min():.0f}-{q(r,e+3,e+20).max():.0f} v{v[e]:.0f}>{v[e+20]:.0f}>{v[e+40]:.0f}{f' brake+{(br-e)/HZ:.1f}' if br else ''}"))
        elif 5 <= v[e] <= 32 and q(p, e, e + 15).max() >= 15:
            out.append((e + 5, 'pull', f"gear{g1 or chr(63)} {v[e]:.0f}k let-up{r[e-1]:.0f} lowest{q(r,e-3,e+15).min():.0f} gas{q(p,e,e+20).max():.0f} for{(q(p,e,e+50)>25).sum()/HZ:.1f}s rpm+2s{r[e+20]:.0f} v+2s{v[e+20]:.0f} v+4s{v[e+40]:.0f} before: v{v[s]:.0f} lowest{q(v,s,e).min():.0f} clutch{(e-s)/HZ:.0f}s"))
        if e - s >= 80:
            k = s + 80; still = (q(v, s, e) < 1).sum() / HZ
            out.append((k, 'held', f"clutch down {(e-s)/HZ:.0f}s, {still:.0f}s of it standing, v{v[s]:.0f}>{v[min(e,n-1)]:.0f} max{q(v,s,e).max():.0f} brake{q(b,s,e).mean()*100:.0f}%"))
    last = -99
    for s, e in runs(b):
        if v[s] < 20 or s - last < 30: last = e; continue
        last = e; lift = next((k for k in range(s, max(s - 150, 0), -1) if p[k] > 5), None); w = q(v, s, e + 20); top = q(v, s - 80, s)
        j = q(d['bump'], s + 5, s + 80); jk = int(j.argmax())
        out.append((s, 'brake', f"{v[s]:.0f}>{w.min():.0f}k in {(int(w.argmin()))/HZ:.0f}s hardest{-q(d['accel'],s,e+10).min():.1f} offGas{(s-lift)/HZ if lift else 15:.1f}s before8s: v{v[max(s-80,0)]:.0f} lowest{top.min():.0f} top{top.max():.0f} gas{q(p,s-80,s).max():.0f} rpm{q(r,s-80,s).max():.0f}; bump{j.max():.1f}@{(jk+5)/HZ:.1f}s turn{q(d['turn'],s,e).max():.1f}"))
    s = 20; hot = -99
    while s < n - 40:
        if p[s] >= 25 and p[s-1] < 25 and not c[s] and v[s] > 8 and r[s] < 1350 and s - hot > 40:
            g = gear(d, s - 5, s + 10); hot = s
            if g != 1: out.append((s + 8, 'press', f"gear{g or chr(63)} {v[s]:.0f}k rpm{r[s]:.0f} lowest{q(r,s,s+20).min():.0f} gas{q(p,s,s+20).max():.0f} for{(q(p,s,s+60)>25).sum()/HZ:.1f}s v+2s{v[s+20]:.0f} v+4s{v[s+40]:.0f}{' clutch+%.1f'%((nxt(c,s,40)-s)/HZ) if nxt(c,s,40) else ''}"))
        s += 1
    i = 0
    while i < n - 200:
        if v[i] > 18 and np.ptp(v[i:i+200]) <= 6 and not b[i:i+200].any() and not c[i:i+200].any():
            j = i + 200
            while j < n and np.ptp(v[i:j+1]) <= 6 and not b[j] and not c[j]: j += 1
            out.append((i + 200, 'steady', f"{(j-i)/HZ:.0f}s {v[i:j].min():.0f}-{v[i:j].max():.0f}k gear{gear(d,i,j)} gas {p[i:j].mean():.0f}±{p[i:j].std():.0f}")); i = j + 50
        else: i += 5
    for s, e in runs((p < 4) & (c == 0) & (b == 0) & (v > 20)):
        if e - s >= 50: out.append((s + 50, 'roll', f"{(e-s)/HZ:.0f}s {v[s]:.0f}>{v[min(e,n-1)]:.0f}k gear{gear(d,s,e)} {'then brake' if q(b,e,e+5).any() else ''}"))
    return sorted(out)
if __name__ == '__main__':
    from collections import Counter
    tot = Counter()
    for x in DRIVES:
        m = moments(x); tot.update(k for _, k, _ in m); print(x, len(m), dict(Counter(k for _, k, _ in m)))
    print(sum(tot.values()), dict(tot))
