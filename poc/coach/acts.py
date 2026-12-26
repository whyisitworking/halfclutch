"""Every action, not only the ones worth words (D76): what live.find leaves out. Nothing looks ahead: an action at t is known by t + 14."""
import moments as MO
from drives import gear
NEW = ('gas', 'lift', 'away')
def joined(rs, gap):
    o = []
    for s, e in rs:
        if o and s - o[-1][1] < gap: o[-1][1] = e
        else: o.append([s, e])
    return o
def more(d, found):
    v, r, p, c, b = (d[k] for k in ('speed', 'rpm', 'pedal', 'clutch', 'brake')); n = len(v); out = []; runs = MO.runs; cl = runs(c)
    has = lambda ks, a, z: any(k in ks and a <= t <= z for t, k, _ in found)
    for s, e in cl:                                  # moving off
        if e + 14 < n and v[max(e - 30, 0):e + 1].min() < 3 and v[e + 14] >= 5 and not has(('up', 'down', 'pull'), e, e): out.append((e, 'away'))
    ups = [e for _, e in cl]
    for s, e in joined(runs((p >= 8) & (c == 0)), 15):   # the accelerator, in gear and not as part of a change
        if s + 14 < n and v[s] >= 3 and (p[s:s + 5] >= 8).all() and not c[s:s + 5].any() and not any(-15 <= u - s <= 10 for u in ups) and not has(('press',), s - 7, s + 3): out.append((s, 'gas'))
    for s, e in runs((p < 4) & (c == 0) & (b == 0) & (v >= 8)):   # the foot taken off it, in gear
        if e - s >= 20 and s >= 10 and p[s - 10:s].max() >= 8: out.append((s + 5, 'lift'))
    last = -99
    for s, e in runs(b):                             # braking at any speed
        if v[s] >= 5 and s - last >= 15 and not has(('brake',), s, s): out.append((s, 'brake'))
        last = e
    return [(int(t), k, '') for t, k in out if t + 15 < n]
if __name__ == '__main__':
    import live as L; from collections import Counter; tot = Counter()
    for x in L.DRIVES:
        d = L.hold(x); ms = L.first(d); m = more(d, ms); tot.update(k for _, k, _ in m); mv = (d['speed'] > 3).sum() / 600; print(x, f'{mv:.0f} min', len(ms), '+', len(m), dict(Counter(k for _, k, _ in m)), f'{(len(ms) + len(m)) / mv:.1f} a minute')
    print(sum(tot.values()), dict(tot))
