"""What the app's own trees say on newly shared drives, and what they noticed but kept to themselves.
python3 tonight.py <folder of shared zips> [all]"""
import sys, os, io, zipfile, gzip, struct
import drives
real = drives._files
drives._files = lambda w: tuple(io.TextIOWrapper(zipfile.ZipFile(w).open(f)) for f in ('raw.log', 'motion.csv')) if w.endswith('.zip') else real(w)
import live as L, moments as MO
import numpy as np
def trees(path='../../cardiag-app/core/src/main/resources/coach-trees.bin.gz'):
    b = gzip.open(path).read(); p = 8; assert b[:4] == b'CTR1'; _, n = struct.unpack('>HH', b[4:8]); out = []
    def tree():
        nonlocal p
        f, x = struct.unpack('>hf', b[p:p + 6]); p += 6
        return x if f < 0 else (f, x, tree(), tree())
    for _ in range(n):
        k, = struct.unpack('>H', b[p:p + 2]); p += 2; out.append([tree() for _ in range(k)])
    assert p == len(b); return out
def look(zip_path, name):
    L.DRIVES[name] = zip_path; d = L.hold(name); ms = L.find(d); P = L.judge(TREES, L.features(d, ms)); said = L.comments(d, ms, P, 152); L.DRIVES.pop(name); return d, ms, P, said
TREES = trees()
if __name__ == '__main__':
    for f in sorted(x for x in os.listdir(sys.argv[1]) if x.endswith('.zip')):
        n = f[:-4].split()[-1]; d, ms, P, said = look(sys.argv[1] + '/' + f, n); S = {i: (j, why, w) for i, j, why, w in said}
        print(f'\n## {f}: {len(d["speed"]) / 600:.1f} min, moving {(d["speed"] > 3).mean() * 100:.0f}%, top {d["speed"].max():.0f} km/h, {len(ms)} moments, {len(said)} comments')
        for i, (t, k, _) in enumerate(ms):
            if i not in S and len(sys.argv) < 3: continue
            j, why, w = S.get(i, (0, '', '')); v, r, pd = d['speed'], d['rpm'], d['pedal']; a, z = max(t - 10, 0), t + 15
            print(f'{t//600:02d}:{t/10%60:04.1f} {k:6s} fix{P[i][0]:.2f} good{P[i][1]:.2f} g{drives.gear(d, a, t)}>{drives.gear(d, t + 3, t + 13)} v{v[a]:.0f}>{v[t]:.0f}>{v[z]:.0f} rpm{r[a:z].min():.0f}-{r[a:z].max():.0f} gas{pd[a:z].max():.0f}', f'| SAID +{(j - t) / 10:.1f}s {w}' if w else '')
