"""One line of numbers for each new action, to be judged by reading."""
import sys, numpy as np, live as L, acts, moments as MO
from drives import gear
def lines(kind):
    i = 0
    for x in L.DRIVES:
        d = L.hold(x); ms = L.first(d); v, r, p, c, b = (d[k] for k in ('speed', 'rpm', 'pedal', 'clutch', 'brake')); n = len(v)
        q = lambda y, a, z: y[max(a, 0):max(min(z, n), max(a, 0) + 1)]; nxt = lambda y, a, lim: next(((k - a) / 10 for k in range(a, min(a + lim, n)) if y[k]), None)
        for t, k, _ in acts.more(d, ms):
            if k != kind: continue
            j = f'{i} '; i += 1; cl, br = nxt(c, t + 1, 80), nxt(b, t + 1, 80); tail = (f' c+{cl}' if cl else '') + (f' b+{br}' if br else '')
            if k == 'gas':
                e = next((z for z in range(t, n) if p[z] < 8), n - 1); y = q(p, t, t + 30); up = int(y.argmax()); yield x, t, j + f"g{gear(d,t-3,t+8)} v{v[t]:.0f}>{v[min(t+20,n-1)]:.0f}>{v[min(t+50,n-1)]:.0f} r{r[t]:.0f} lo{q(r,t,t+15).min():.0f} p{q(p,t+5,t+6)[0]:.0f},{q(p,t+15,t+16)[0]:.0f} top{y.max():.0f}@{up/10} for{(e-t)/10:.0f}s" + tail
            if k == 'lift':
                s = t - 5; yield x, t, j + f"g{gear(d,s-5,s+10)} v{v[s]:.0f}>{v[min(s+20,n-1)]:.0f}>{v[min(s+50,n-1)]:.0f} r{r[s]:.0f} p{q(p,s-15,s-14)[0]:.0f},{q(p,s-8,s-7)[0]:.0f},{q(p,s-3,s-2)[0]:.0f} roll{(next((z for z in range(s,n) if p[z]>=4 or c[z] or b[z]),n)-s)/10:.0f}s" + tail
            if k == 'away':
                s = t
                while s > 0 and c[s-1]: s -= 1
                yield x, t, j + f"clutch{(t-s)/10:.0f}s v{q(v,t-15,t-14)[0]:.0f},{v[t]:.0f}>{v[min(t+15,n-1)]:.0f}>{v[min(t+40,n-1)]:.0f} r before lo{q(r,t-20,t).min():.0f} hi{q(r,t-20,t).max():.0f} after lo{q(r,t,t+15).min():.0f} p{q(p,t-10,t+1).max():.0f},{q(p,t,t+15).max():.0f} acc{q(d['accel'],t-10,t+15).max():.1f}" + tail
            if k == 'brake':
                e = next((z for z in range(t, n) if not b[z]), n - 1); lift = next((z for z in range(t, max(t - 100, 0), -1) if p[z] > 5), None)
                yield x, t, j + f"v{q(v,t-50,t-49)[0]:.0f},{v[t]:.0f}>{q(v,t,e+8).min():.0f} for{(e-t)/10:.1f}s hard{-q(d['accel'],t,e+8).min():.1f} last{-q(d['accel'],e-4,e+4).min():.1f} off{(t-lift)/10 if lift else 10:.1f}s g5s{q(p,t-50,t).max():.0f} bump{q(d['bump'],t-5,e+15).max():.1f} turn{q(d['turn'],t,e+1).max():.1f}{' c' if c[t] else ''}"
if __name__ == '__main__':
    o = ''
    for x, t, s in lines(sys.argv[1]):
        if x != o: print('#', x); o = x
        print(s)
