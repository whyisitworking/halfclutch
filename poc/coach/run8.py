"""TabPFN v2 (a large pre-trained model, 29 MB), run on this computer with the network blocked. (after run5.py; see README)"""
from run5 import *; from tabpfn import TabPFNClassifier; import warnings; warnings.filterwarnings('ignore')
def tab(X, y, seed=0, dev='cpu', n=4): return TabPFNClassifier(model_path=HERE + '/cache/tabpfn/v2.ckpt', device=dev, n_estimators=n, random_state=seed).fit(X, y)
def full(m, X): p = np.zeros((len(X), 3)); p[:, m.classes_] = m.predict_proba(X); return p
if __name__ == '__main__' and sys.argv[1] == 'time':
    import urllib.request
    try: urllib.request.urlopen('https://pypi.org', timeout=5); print('NETWORK IS OPEN')
    except Exception as e: print('network blocked:', type(e).__name__)
    torch.set_num_threads(4); h = 'H'; tr = np.where((D != h) & (Y < 3))[0]; te = np.where(D == h)[0]
    for dev in ('cpu', 'mps'):
        t = time.time(); p = full(tab(X[tr], Y[tr], 0, dev), X[te]); print(dev, 'seconds', round(time.time() - t, 1), 'score on H', round(ap(p, Y[te]), 2), 'trees', round(ap(pickle.load(open('cache/run5.pkl', 'rb'))[0]['boosted trees'][te], Y[te]), 2))
def mixes(tr, h):
    """Made-up moments between two real ones of the same kind, plus the ones I was unsure of. Never from the drive being tested."""
    rng = np.random.default_rng(7); pool = np.where(D != h)[0]; k = K.argmax(1); a = rng.choice(pool, 2500); b = np.array([rng.choice(pool[k[pool] == k[i]]) for i in a]); m = rng.uniform(.5, 1, (2500, 1)); return np.r_[m * X[a] + (1 - m) * X[b], X[pool[Y[pool] == 3]]]
if __name__ == '__main__' and sys.argv[1] == 'judge':   # judge <seed> <device> <drives> <with made-up moments?>
    s, dev, ds, syn = int(sys.argv[2]), sys.argv[3], sys.argv[4], sys.argv[5] == '1'; torch.set_num_threads(2); t = time.time(); out = {}
    for h in ds:
        tr = np.where((D != h) & (Y < 3))[0]; m = tab(X[tr], Y[tr], s, dev); out[h] = (full(m, X[D == h]), full(m, mixes(tr, h)) if syn else None)
    pickle.dump(out, open(f'cache/tab-{s}-{ds}.pkl', 'wb')); print(sys.argv[2:], 'seconds', round(time.time() - t))
