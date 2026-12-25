"""For the design: how sure, how often, and how soon can it speak? (after tune2.py)"""
from tune import *
P = pickle.load(open('cache/tune2.pkl', 'rb'))['tuned (five best averaged)']; rows = json.load(open('marks.json')); d = {x: read(x) for x in DRIVES}; hrs = sum(len(v['speed']) for v in d.values()) / 36000
def free(x, t, lim):
    """Seconds after the moment until it may speak: 1.5 s to decide, then no brake, clutch or bend."""
    v = d[x]
    for i in range(t + 15, min(t + 15 + lim, len(v['speed']))):
        if not v['brake'][i] and not v['clutch'][i] and v['turn'][i] < 2.5: return (i - t) / 10
def show(lab, th, bar=20, lim=25):
    n = dict(right=0, wrong=0, unsure=0); late = held = near = 0; last = ('', -999)
    for i in np.lexsort(([r[1] for r in rows], [r[0] for r in rows])):
        x, t, k, _ = rows[i]
        if P[i].argmax() != lab or P[i, lab] < th: continue
        w = free(x, t, lim)
        if w is None: held += 1; continue
        if last[0] == x and t - last[1] < bar * 10: near += 1; continue
        last = (x, t); n['right' if Y[i] == lab else 'unsure' if Y[i] == 3 else 'wrong'] += 1
    s = sum(n.values()); print(f"  {['corrections','praise'][lab]:11s} sure {th:.2f}: says {s} ({s/hrs:.0f}/h) {n} | clearly wrong {n['wrong']/hrs:.1f}/h | right or arguable {100-n['wrong']/max(s,1)*100:.0f}% strictly right {n['right']/max(s,1)*100:.0f}% | dropped: no safe chance {held}, too soon {near}")
if __name__ == '__main__':
    print('hours', round(hrs, 2)); [show(l, th) for l in (0, 1) for th in (.4, .5, .6, .7, .8)]
    print('how long it may wait for a safe chance, corrections at 0.6'); [show(0, .6, lim=l) for l in (5, 25, 45, 85)]
    print('by kind, sure 0.6:'); [print(f"  {k:7s}", *[f"{['fix','good'][l]}: right {((P[:,l]>=.6)&(Y==l)&(K[:,j]==1)).sum()} wrong {((P[:,l]>=.6)&(Y!=l)&(Y<3)&(K[:,j]==1)).sum()} unsure {((P[:,l]>=.6)&(Y==3)&(K[:,j]==1)).sum()} of {((Y==l)&(K[:,j]==1)).sum()} |" for l in (0, 1)]) for j, k in enumerate(KINDS)]
    br = [i for i in range(len(rows)) if rows[i][2] == 'brake']; print('fix on a brake: in a bend', sum(d[rows[i][0]]['turn'][max(rows[i][1]-5,0):rows[i][1]+15].max() > 2.5 for i in br if Y[i] == 0), 'after a hard pull', sum(d[rows[i][0]]['pedal'][max(rows[i][1]-80,0):rows[i][1]].max() >= 40 for i in br if Y[i] == 0), 'within 4 s of changing up', sum(any(r[0] == rows[i][0] and r[2] == 'up' and 0 <= rows[i][1] - r[1] <= 40 for r in rows) for i in br if Y[i] == 0), 'of', sum(Y[i] == 0 for i in br))
