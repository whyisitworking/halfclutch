"""Claude's marks for the five drives of the night of 26 to 27 December 2026, read one by one from read.py's lines. Anything not named is 'quiet': fine, nothing to say. Writes marks-dec27.json."""
import json, live as L
def m(good='', fix='', unsure=''): return dict(good=good, fix=fix, unsure=unsure)
S = {
 'L': dict(up=m(), pull=m(), away=m('0'), held=m('', '2', '1'), press=m('', '2', '0 1'), gas=m('', '0'), lift=m('0', '', '1'), brake=m('4 6', '', '8')),
 'M': dict(up=m(), down=m(), pull=m(), away=m('', '', '2'), held=m('', '0 1'), press=m('', '1 3'), gas=m('', '5'), lift=m('1'), brake=m('7', '4', '0 9 11')),
 'N': dict(
  up=m('5 28 34 37', '7 30', '6 8 9 10 11 29 38'), down=m('0 1 6', '', '2 3 4 7 13 18 19'),
  pull=m('', '15', '3 10 14 16 20 24'), away=m('0 1 4 8 9 11 14', '', '2 3 10'), held=m('', '2 3', '1 4 6'),
  steady=m('0 1 2 3 4 7 9 10 12 13 15 19 21'), press=m('', '19', '8 10 11 16 20 26 29'), gas=m('6 19'), lift=m('0 4 8 13 15', '', '6 14'),
  brake=m('12 17 20 31 45 46 52 53 57 64', '2 13 24 32 33 35 49 63', '6 25 34 40 48 56 60')),
 'O': dict(up=m('', '4', '2 5 6'), down=m(), pull=m('', '', '4 5'), away=m('0 1 2 3 4'), held=m('', '5 6 10 11', '0 1 2 8 9'), steady=m('0 2 3'), roll=m('', '', '0'),
  press=m('', '4', '6'), gas=m('0'), lift=m('1 6'), brake=m('1 5 12 18 20', '13 30', '15')),
 'P': dict(
  up=m('13 21 29 32 36', '9 23 25 27 31 33', '2 3 8 15 16 17 19 28'), down=m('5 11 12 13', '', '2 3 4 14 15 16'),
  pull=m('', '10 17', '0 7 11 14 19 21 23'), away=m('1 2 4 5 6', '', '7 8 9'), held=m('', '0', '3 6 8'),
  steady=m('1 3 5 10 12 13 14 18'), roll=m('0', '', '2'), press=m('', '1 8 16 24 29', '7 12 17 20 30 31 32 33'),
  gas=m('34', '18 38', '6 36'), lift=m('2 6 8 9 13', '', '12 14 15'),
  brake=m('6 12 15', '9 14 20 26 36 39 40 42 45', '0 18 19 24 33 37 41 43 48'))}
if __name__ == '__main__':
    from collections import Counter; rows = []
    for x, k_ in S.items():
        ms = L.find(L.hold(x)); assert {k for _, k, _ in ms} <= set(k_), (x, {k for _, k, _ in ms} - set(k_))
        for k, ls in k_.items():
            q = [t for t, y, _ in ms if y == k]; lab = {int(i): l for l, s in ls.items() for i in s.split()}
            assert sum(len(s.split()) for s in ls.values()) == len(lab) and max(lab, default=0) < len(q), (x, k)
            rows += [[x, int(t), k, lab.get(i, 'quiet')] for i, t in enumerate(q)]
    print(len(rows), Counter(r[3] for r in rows)); json.dump(rows, open('marks-dec27.json', 'w'))
