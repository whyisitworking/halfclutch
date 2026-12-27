"""Reads the recorded drives. Everything becomes plain lists of numbers, 10 per second."""
import csv, gzip, io, os, zipfile
import numpy as np
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '../..')) + '/captures/phone-drives/'
HERE = os.path.dirname(os.path.abspath(__file__))
HZ = 10
# name: (folder or zip, minutes)
DRIVES = {'A': '1797705265871', 'B': '1797707105762', 'C': '1797708944534', 'D': '1797757771006', 'E': '1797766759849',
          'F': 'zip:12.52', 'G': 'zip:13.42', 'H': 'zip:23.30', 'I': 'zip:00.05',
          'J': 'zip:19.23.33', 'K': 'zip:21.15.12',   # 26 December 2026
          'L': 'zip:26 23.30.08', 'M': 'zip:26 23.38.35', 'N': 'zip:26 23.51.38', 'O': 'zip:27 01.31.21', 'P': 'zip:27 02.23.18'}   # the night after

def _files(where):
    if not where.startswith('zip:'):
        d = ROOT + where + '/'
        return gzip.open(d + 'raw-0.log.gz', 'rt'), open(d + 'motion.csv')
    folder = ROOT + ('shared-2026-12-27/' if ' ' in where else 'shared-2026-12-26/' if where.count('.') == 2 else 'shared-2026-12-23/')
    name = [f for f in os.listdir(folder) if f.endswith('.zip') and where[4:] in f]
    assert len(name) == 1, name
    z = zipfile.ZipFile(folder + name[0])
    return io.TextIOWrapper(z.open('raw.log')), io.TextIOWrapper(z.open('motion.csv'))

def read(name):
    cache = f'{HERE}/cache/{name}.npz'
    if os.path.exists(cache): return dict(np.load(cache))
    raw, motion = _files(DRIVES[name]); a = []; b = []
    for line in raw:
        i = line.find(' '); k = line[i+1:i+5]
        if k == 't316': a.append((int(line[:i]), *bytes.fromhex(line[i+6:i+22])))
        if k == 't329': b.append((int(line[:i]), *bytes.fromhex(line[i+6:i+22])))
    a = np.array(a); b = np.array(b); m = []
    for r in csv.reader(motion):
        try: m.append([float(x) for x in r[:7]])
        except ValueError: pass
    m = np.array(m); t = np.arange(0, a[-1, 0], 1000 // HZ)
    at = lambda tt, v: v[np.clip(np.searchsorted(tt, t, side='right') - 1, 0, len(v) - 1)]
    # the average of the last half second, so nothing looks into the future
    fine = np.arange(0, a[-1, 0], 20); s = a[np.clip(np.searchsorted(a[:, 0], fine, side='right') - 1, 0, None), 7].astype(float)
    speed = np.convolve(s, np.ones(25) / 25, 'full')[:len(s)][::5][:len(t)]
    d = dict(speed=speed, rpm=at(a[:, 0], (a[:, 3] + 256 * a[:, 4]) * .25), effort=at(a[:, 0], a[:, 2] * .390625),
             pedal=at(b[:, 0], b[:, 7] * .3906), clutch=at(b[:, 0], (b[:, 4] >> 7) & 1).astype(float), brake=at(b[:, 0], (b[:, 5] >> 1) & 1).astype(float))
    acc = np.zeros(len(t)); acc[HZ:] = (speed[HZ:] - speed[:-HZ]) / 3.6; d['accel'] = acc
    # split the phone's motion into up-and-down (bumps) and turning
    A = m[:, 1:4]; g = np.empty_like(A); g[0] = A[0]
    for i in range(1, len(A)): g[i] = g[i-1] + .03 * (A[i] - g[i-1])
    G = np.linalg.norm(g, axis=1); u = g / G[:, None]
    d['bump'] = np.interp(t, m[:, 0], np.abs((A * u).sum(1) - G)); d['turn'] = np.interp(t, m[:, 0], np.abs((m[:, 4:7] * u).sum(1))) * speed / 3.6
    os.makedirs(HERE + '/cache', exist_ok=True); np.savez(cache, **d); return d

RATIO = {1: 126, 2: 68, 3: 39, 4: 27.5}           # engine speed per km/h in each gear
def gear(d, i, j):
    k = [d['rpm'][x] / d['speed'][x] for x in range(max(i, 0), min(j, len(d['speed']))) if d['speed'][x] > 7 and not d['clutch'][x]]
    if len(k) < 2: return 0
    r = np.median(k); return next((g for g, lo, hi in ((1, 95, 160), (2, 57, 84), (3, 34, 45), (4, 24, 31)) if lo < r < hi), 0)
