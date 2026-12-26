"""One line of numbers for every moment live.py finds, to be judged by reading.  python3 read.py J up,down   or   python3 read.py like up (marked ones, for the yardstick)"""
import sys, json, numpy as np, live as L
from drives import gear
def line(d, ms, t, k):
    v, r, p, c, b, ac, bp, tu = (d[x] for x in ('speed', 'rpm', 'pedal', 'clutch', 'brake', 'accel', 'bump', 'turn')); n = len(v)
    q = lambda y, a, z: y[max(a, 0):max(min(z, n), max(a, 0) + 1)]; at = lambda y, i: y[min(max(i, 0), n - 1)]
    nxt = lambda y, a, lim: next(((z - a) / 10 for z in range(a, min(a + lim, n)) if y[z]), None); cl, br = nxt(c, t + 1, 80), nxt(b, t + 1, 80); tail = (f' c+{cl:.0f}' if cl is not None else '') + (f' b+{br:.0f}' if br is not None else '')
    if k in ('up', 'down'):
        s = t
        while s > 0 and c[s - 1]: s -= 1
        g = gear(d, t + 3, t + 13); need = L.RATIO.get(g, 0) * max(v[t], 5)
        return f"g{gear(d, s - 10, s)}>{g} v{at(v, s):.0f}>{v[t]:.0f}>{at(v, t + 30):.0f} r{at(r, s - 1):.0f}/{at(r, t - 1):.0f}want{need:.0f} lo{q(r, t + 3, t + 15).min():.0f} p{q(p, s - 15, s).max():.0f}/{q(p, t, t + 30).max():.0f} cl{(t - s) / 10:.1f} jerk{np.ptp(q(ac, t, t + 12)):.1f}" + tail
    if k in ('pull', 'press'):
        s = t if k == 'pull' else t + 2; g = gear(d, s + 3, s + 15) if k == 'pull' else gear(d, s - 5, s + 10)
        return f"g{g} v{at(v, s - 20):.0f}>{v[s]:.0f}>{at(v, s + 20):.0f}>{at(v, s + 50):.0f} lo{q(r, s - 3, s + 15).min():.0f}>{at(r, s + 20):.0f} p{at(p, s + 5):.0f},{at(p, s + 10):.0f} top{q(p, s, s + 30).max():.0f}" + tail
    if k == 'gas':
        e = next((z for z in range(t, n) if p[z] < 8), n - 1); return f"g{gear(d, t - 3, t + 8)} v{v[t]:.0f}>{at(v, t + 20):.0f}>{at(v, t + 50):.0f} lo{q(r, t, t + 15).min():.0f}>{at(r, t + 20):.0f} p{at(p, t + 5):.0f},{at(p, t + 15):.0f} top{q(p, t, t + 30).max():.0f} for{(e - t) / 10:.0f}" + tail
    if k == 'lift':
        s = t - 5; return f"g{gear(d, s - 5, s + 10)} v{v[s]:.0f}>{at(v, s + 20):.0f}>{at(v, s + 50):.0f} r{r[s]:.0f} p{at(p, s - 15):.0f},{at(p, s - 3):.0f} roll{(next((z for z in range(s, n) if p[z] >= 4 or c[z] or b[z]), n) - s) / 10:.0f}" + tail
    if k == 'away':
        s = t
        while s > 0 and c[s - 1]: s -= 1
        return f"cl{(t - s) / 10:.0f} v{at(v, t - 15):.0f},{v[t]:.0f}>{at(v, t + 15):.0f}>{at(v, t + 40):.0f} r{q(r, t - 20, t).min():.0f}-{q(r, t - 20, t).max():.0f} after{q(r, t, t + 15).min():.0f} p{q(p, t - 10, t + 1).max():.0f},{q(p, t, t + 15).max():.0f} acc{q(ac, t - 10, t + 15).max():.1f}" + tail
    if k == 'brake':
        e = next((z for z in range(t, n) if not b[z]), n - 1); lf = next((z for z in range(t, max(t - 100, 0), -1) if p[z] > 5), None); up = any(y == 'up' and 0 <= t - a <= 40 for a, y, *_ in ms)
        return f"v{at(v, t - 50):.0f},{v[t]:.0f}>{q(v, t, e + 8).min():.0f} {(e - t) / 10:.0f}s hard{-q(ac, t, e + 8).min():.1f} off{(t - lf) / 10 if lf else 10:.0f} gas{q(p, t - 80, t).max():.0f} rise{max(v[t] - q(v, t - 80, t).min(), 0):.0f} bump{q(bp, t - 5, e + 15).max():.0f} turn{q(tu, t - 5, t + 15).max():.1f}{' up' if up else ''}{' c' if c[t] else ''}"
    if k == 'held':
        s = t - 80; e = next((z for z in range(t, n) if not c[z]), n - 1); return f"for{(e - s) / 10:.0f} v{v[s]:.0f}>{at(v, s + 40):.0f}>{v[t]:.0f} still{(q(v, s, e) < 1).sum() / 10:.0f}s top{q(v, s, e).max():.0f} then{at(v, e + 30):.0f} brake{q(b, s, e).mean():.1f}"
    e = next((z for z in range(t, n) if b[z] or c[z]), n - 1)
    return f"g{gear(d, t - 20, t)} v{at(v, t - 200 if k == 'steady' else t - 50):.0f}>{v[t]:.0f}>{at(v, t + 30):.0f} r{r[t]:.0f} p{q(p, t - 200, t).min():.0f}-{q(p, t - 200, t).max():.0f}" + tail
if __name__ == '__main__':
    who, kinds = sys.argv[1], sys.argv[2].split(',')
    if who == 'like':
        old = [[x, t + {'press': L.PRESS - 8, 'pull': L.PULL - 5}.get(k, 0), k, l] for x, t, k, l in json.load(open('marks.json'))] + json.load(open('marks-more.json')); rng = np.random.default_rng(1); f = {}
        for k in kinds:
            print('##', k)
            for l in ('fix', 'good', 'quiet', 'unsure'):
                z = [m for m in old if m[2] == k and m[3] == l]
                for i in rng.permutation(len(z))[:6]:
                    x, t = z[i][:2]; f.setdefault(x, (lambda d: (d, L.find(d)))(L.hold(x))); print(l, line(*f[x], t, k))
    else:
        for x in who:
            d = L.hold(x); ms = L.find(d)
            for k in kinds:
                print('##', x, k)
                for i, (t, _, _) in enumerate([m for m in ms if m[1] == k]): print(i, line(d, ms, t, k))
