# Sample drives

Real recordings from the user's Hyundai Verna 1.6 CRDi, made with Cardiag on 2026-12-20 by listening only. Use them for demos, tests and decoding. **Never edit them**: the files are write-protected, and `shasum -a 256 -c SHA256SUMS` proves they are whole. They hold broadcast traffic only, with no diagnostic replies and no VIN.

| Folder | Length | Distance | What is in it |
|---|---|---|---|
| `1797705265871` | 14.7 min | about 7.3 km | Driving; hardest pull at 1:48 (3,512 rpm); 68 km/h at 5:30; 13 marks; key off at 14:21 |
| `1797707105762` | 7.5 min | about 2.6 km | Driving, then about 3 minutes of warm idle |
| `1797708944534` | 5.2 min | about 1 km | Coolant warms from 76 to 88 °C; key off at 4:52 |

Each folder has `drive.json`, `raw-0.log.gz` (`<ms> <SLCAN line>`, as `tools/canlog.py` writes), `marks.jsonl` and `motion.csv`. What the bytes mean so far is in `docs/TIMELINE.md`, 2026-12-20.
