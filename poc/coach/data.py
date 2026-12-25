"""Cuts the signals around every judged moment. The coach sees little of what follows; the checker sees 8 seconds of it."""
import json
from drives import *
KINDS = ['up', 'down', 'pull', 'press', 'brake', 'held', 'steady', 'roll']; LAB = {'fix': 0, 'good': 1, 'quiet': 2, 'unsure': 3}
SCALE = dict(speed=40, rpm=1500, pedal=40, clutch=1, brake=1, accel=2, bump=3, turn=3)
def load(after):
    W, F_, K, y, dr = [], [], [], [], []; full = {}
    for x in DRIVES:
        d = read(x); s = np.stack([d[k] / v for k, v in SCALE.items()]); r = np.clip(d['rpm'] / np.maximum(d['speed'], 4) / 60, 0, 3); full[x] = np.pad(np.vstack([s, r]), ((0, 0), (120, 120)), 'edge')
    for x, t, k, l in json.load(open(HERE + '/marks.json')):
        w = full[x][:, t + 120 - 100:t + 120 + after]; W.append(w); n = w.shape[1]
        parts = [w[:, a:b] for a, b in ((0, 50), (50, 80), (80, 95), (95, 100), (100, 100 + min(after, 15)))] + ([w[:, 115:140], w[:, 140:]] if after > 40 else [])
        F_.append(np.r_[np.concatenate([np.r_[p.mean(1), p.min(1), p.max(1), p[:, -1]] for p in parts]), np.eye(8)[KINDS.index(k)]])
        K.append(np.eye(8)[KINDS.index(k)]); y.append(LAB[l]); dr.append(x)
    return np.array(W), np.array(F_), np.array(K), np.array(y), np.array(dr)
