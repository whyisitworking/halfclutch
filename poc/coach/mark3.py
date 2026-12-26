"""Claude's marks for the two drives of 26 December 2026, read one by one from read.py's lines. Anything not named is 'quiet': fine, nothing to say. Writes marks-dec26.json."""
import json, live as L
S = {
 'J': dict(
  up=dict(good='2 3 4 7 15 16 20 22 27', fix='6 17 19', unsure='1 18 23'),
  down=dict(good='9', fix='', unsure='2 4 6 11 14'),
  pull=dict(good='', fix='8 27 28 34 42', unsure='1 3 4 5 11 13 21 36'),
  away=dict(good='4 7 11 18 20', fix='', unsure='31 33'),
  held=dict(good='', fix='0 1 2 7 9 14 15 16 17 21 22 24 26 27 31 37 41', unsure='5 6 8 11 13 18 23 29 34 35 40'),
  steady=dict(good='1 4', fix='', unsure=''), roll=dict(good='0 2', fix='', unsure='1'),
  press=dict(good='', fix='1 11 12 13 15 17 36 39 40 41 44 45 47', unsure='0 2 3 6 8 16 19 21 27 28 29 30 46 53'),
  gas=dict(good='4 10 17 19 21 23 38 41 57 59', fix='14 15 46 52', unsure='16 48 49 51 54 56 60 61'),
  lift=dict(good='12 16 20 21 22 27 28 30 31', fix='', unsure='1 4 7 19'),
  brake=dict(good='10 11 27 38 52 55 61 74 84 90 118 122 126 142', fix='13 68 69 91 116', unsure='5 26 33 36 45 66 67 70 78 83 85 89 99 130')),
 'K': dict(
  up=dict(good='8 9 10 19 20 32 39 41', fix='15 30 35 36 38 40', unsure='5 6 17 24 25 27 34 37'),
  down=dict(good='2 17', fix='', unsure='0 6 8'),
  pull=dict(good='', fix='22 23 24 25', unsure='2 15 20 21 27 35'),
  away=dict(good='6 7 9 19', fix='', unsure='12'),
  held=dict(good='', fix='0 5 6 9 12 16 17 19', unsure='7 8'),
  steady=dict(good='0 8 9', fix='', unsure='4 7'), roll=dict(good='1 2 3', fix='', unsure=''),
  press=dict(good='', fix='7 17 22 28 31 34', unsure='5 6 10 14 20 21 29 30 32 37'),
  gas=dict(good='2 3 4 6 9 14 15 16 34 40 44 49 52 53 55', fix='8', unsure=''),
  lift=dict(good='1 3 4 14 23 24 25 27 28 31 32 33 34', fix='', unsure='16 17'),
  brake=dict(good='0 2 4 9 10 16 19 23 37 52 53 60 65 66 70 71 77 90 91 98', fix='8 12 18', unsure='7 14 43 48 61 67 75 80 81 83 86 87'))}
if __name__ == '__main__':
    from collections import Counter; rows = []
    for x, m in S.items():
        ms = L.find(L.hold(x)); assert {k for _, k, _ in ms} <= set(m), set(k for _, k, _ in ms) - set(m)
        for k, ls in m.items():
            q = [t for t, y, _ in ms if y == k]; lab = {int(i): l for l, s in ls.items() for i in s.split()}
            assert sum(len(s.split()) for s in ls.values()) == len(lab) and max(lab, default=0) < len(q), (x, k)
            rows += [[x, int(t), k, lab.get(i, 'quiet')] for i, t in enumerate(q)]
    print(len(rows), Counter(r[3] for r in rows)); json.dump(rows, open('marks-dec26.json', 'w'))
