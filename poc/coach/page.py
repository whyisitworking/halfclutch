"""python3 page.py I "23 December, 00:05" out.html      a page of everything the coach would have said, to be judged"""
import sys
from coach import *
def told(d, m, why, g):
    t, k, _ = m; v, r, p, c, b = (d[x] for x in ('speed', 'rpm', 'pedal', 'clutch', 'brake')); K = lambda i: f'{v[min(max(i, 0), len(v)-1)]:.0f} km/h'; R = lambda x: f'{round(float(x) / 10) * 10:,}'
    gn = lambda x: nth.get(x, 'gear'); s = t
    if k in ('up', 'down'):
        while s > 0 and c[s - 1]: s -= 1
        return f'You changed {k} into {gn(g[0])} at {K(t)}. The engine came in at {R(r[t-1])} rpm; {gn(g[0])} needed about {R(RATIO.get(g[0], 0) * v[t])}. Its lowest just after was {R(r[t+3:t+15].min())}, with your foot up to {p[t:t+20].max():.0f}% down.'
    if k in ('pull', 'press'): return f'At {K(t)}{" in " + gn(g[0]) if g[0] else ""}, the engine was down to {R(r[max(t-8,0):t+12].min())} rpm with your foot {p[t-8:t+20].max():.0f}% down.'
    if k == 'brake':
        e = next((j for j in range(t, len(b)) if not b[j]), len(b) - 1); w = slice(max(t - 80, 0), t); x = f'In the 8 seconds before, you went from {v[w].min():.0f} up to {v[w].max():.0f} km/h with your foot up to {p[w].max():.0f}% down. ' if why in ('pullbrake', 'upbrake') else ''
        return x + f'You braked from {K(t)} to {v[t:e+10].min():.0f} km/h over {(e-t)/10:.1f} seconds{", while the phone felt the car turning" if why == "bend" else ""}.'
    if k == 'held': return 'You were standing still with the clutch down.'
    if k == 'steady': return f'20 seconds between {v[t-200:t].min():.0f} and {v[t-200:t].max():.0f} km/h, without the brake or clutch.'
    return f'Off all the pedals, in gear, from {K(t-50)}. 5 seconds later you were at {K(t)}.'
if __name__ == '__main__':
    d, ms, P, out = coach(sys.argv[1]); st = slice(0, len(d['speed']), 2); L = []
    for i, j, why, w in out:
        c = candidate(d, ms[i], ms, P[i]); L.append(dict(v='good' if P[i].argmax() == 1 else 'fix', t=round(ms[i][0] / 10, 1), d=round((j - ms[i][0]) / 10, 1), n='“' + w + '”', w=told(d, ms[i], why, c[1]), a='', also=[], y=why))
    L.sort(key=lambda m: m['t']); R = [dict(id=sys.argv[1], name=sys.argv[2], min=round(len(d['speed']) / 600), k=[round(float(x)) for x in d['speed'][st]], r=[int(x / 10) for x in d['rpm'][st]], p=[int(round(float(x))) for x in d['pedal'][st]], c=[int(a) | 2 * int(b) for a, b in zip(d['clutch'][st], d['brake'][st])], m=L)]
    H = open('page.html').read()
    def r(a, b):
        global H
        assert H.count(a) >= 1, a[:60]; H = H.replace(a, b)
    r('/*DATA*/', 'const R=' + json.dumps(R, ensure_ascii=False, separators=(',', ':')) + ';'); r('<title>Your eight other drives, marked</title>', '<title>What the new coach would say</title>')
    r('<h1>Your eight other drives, moment by moment</h1>', '<h1>What the new coach would have said</h1>')
    a = H.index('<p class="lead">'); z = H.index('</p>', a); good = sum(m['v'] == 'good' for m in L)
    H = H[:a] + f'<p class="lead">{sys.argv[2]}, {R[0]["min"]} minutes. These {len(L)} comments ({good} praise, {len(L) - good} corrections) came from the small model, not from me, and it had never seen this drive. The shaded strip in each chart runs from the moment itself to when it would start speaking. Mark what is wrong, then press “The rest are right”.' + H[z:]
    r('<span class="q"><b>?</b> Only you know</span><span class="h"><b>–</b> Stay quiet</span>', ''); r("['Right','Wrong','Don’t remember']", "['Right','Not needed','Didn’t happen','Don’t remember']"); r('cardiagEight', 'cardiagCoach' + sys.argv[1]); r("'My marks for the eight drives:\\n'", "'My marks for the new coach:\\n'")
    r('Anything a coach should have said that isn’t here, in any of the drives.', 'Anything the coach should have said that isn’t here.'); H = H.replace('<div class="pick" id="pick"', '<div class="pick" id="pick" hidden style="display:none"')
    open(sys.argv[3], 'w').write(H); print(len(L), 'comments', good, 'praise')
