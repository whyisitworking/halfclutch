"""Claude's marks for the actions of acts.py, read one by one from tell.py's lines (26 December 2026). Anything not named is 'quiet': fine, nothing to say."""
import json, tell
# a lift is never a mistake by itself: the braking after it has a dot of its own
S = dict(away=dict(good='0 1 4 8 13 16 20 24 26 27 31 32 34 36 37', unsure='10 11 18 19 35', fix=''),
 brake=dict(good='4 10 12 19 27 34 46 48 51 52 59 67 76 81 92 96 98', unsure='1 60 73 91 95 101 102', fix='23 56 58 105'),
 lift=dict(good='0 4 6 7 11 14 15 17 18 21 23 26 27 29 34 37 38 39 42 43 47 50 52 53 55 56 57 58 59 65 66 68 70 71 72 75 80 81 82 83 89 92 96 98 101 102 103 104 106 107 108 109 110 111 114 116 117 119 120 123', unsure='2 46 49 63 69 74 76 85 93', fix=''),
 gas=dict(good='1 5 11 16 17 30 36 44 49 53 54 57 60 61 62 64 65 70 75 86 89 99 109 133 134 144 145 146 154 161 169 205 219 231 249 252 261 263', unsure='20 84 100 137 153 159 165 170 171 202 203 210 254 257', fix='0 41 51 83 101 104 149 183 188 192 213 217 227'))
if __name__ == '__main__':
    from collections import Counter; rows = []
    for k, m in S.items():
        lab = {int(i): l for l, s in m.items() for i in s.split()}; rows += [[x, t, k, lab.get(i, 'quiet')] for i, (x, t, _) in enumerate(tell.lines(k))]
    print(len(rows), Counter((r[2], r[3]) for r in rows)); json.dump(rows, open('marks-more.json', 'w'))
