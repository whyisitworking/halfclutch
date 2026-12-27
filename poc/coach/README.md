# Coach experiment (throwaway)

Can a tiny model on the phone judge driving moments the way Claude does? Plain Python, not part of the app, not built with it.
It reads the drives in `captures/` (never in git), so it runs only on this computer. Needs numpy and torch.

```bash
python3 run1.py
```

| File | What it does |
|---|---|
| `drives.py` | Reads a drive into plain lists, 10 values a second |
| `moments.py` | Arithmetic only: finds every gear change, press, brake and so on. Judges nothing |
| `marks.json` | Claude's judgement of each moment: fix, good, quiet, unsure |
| `data.py` | Cuts the signals around each moment, for the coach (up to 1.5 s after) and the checker (8 s after) |
| `models.py` | The two learners: decision trees and a small neural network |
| `run1.py` | Coach and checker, each tested on a drive it never saw |
| `run2.py` | Few judged drives: can the coach or the checker judge the rest? |
| `run3.py` | No feedback: is "unusual" the same as "wrong"? How sure before speaking? (after `run1.py`) |
| `run4.py` | Spoiled judgements, and learning from "that was wrong" |
| `more.py`, `run5.py` | Eight more types of model, compared with the first two |
| `run6.py`, `run7.py` | Is the winner really better? Were the networks treated fairly? (after `run5.py`) |
| `run8.py`, `run9.py` | TabPFN against the trees, and small trees taught by it (after `run5.py`) |
| `tune.py`, `tune2.py`, `tune3.py` | Tune the trees' settings, score them on unseen drives, check it isn't only averaging (`python3 tune.py go` first; `tune2.py` also needs `run8.py`) |
| **`coach.py`** | The coach end to end: `python3 coach.py I`, `python3 coach.py drive.zip`, or `all` to compare with Claude's judgements (after `tune2.py`) |
| **`live.py`** | The coach as the app runs it, never looking ahead: teaches the trees and writes `coach-trees.bin.gz` and the test file `coach-says.txt` into the app. `python3 live.py I` leaves the 23 December drive out and shows what it says there (after `tune.py go`); with a drive left out, use `TRY=1`, or the app gets those trees. The app ships the ones taught on every judged drive. `PRESS` and `PULL` set how long after a press or a pull it judges (tenths of a second, −2 and 0 since D71); `TRY=1` only looks and writes nothing into the app |
| `acts.py` | Finds everything the driver does, close together: every press, lift and moving off as well (D76) |
| `mark2.py`, `marks-more.json` | Claude's judgement of 540 of those, over the first 950 in `marks.json` |
| `read.py`, `mark3.py`, `marks-dec26.json` | One line of numbers for each moment of the two drives of 26 December, and Claude's judgement of all 893 |
| `mark4.py`, `marks-dec27.json` | Claude's judgement of the 770 moments of the five drives of the night to 27 December |
| `tell.py` | One line of numbers for each of those, from which Claude judged them |
| `eval.py`, `report.py`, `compare.py` | Each drive judged by trees that never saw it, without the newest marks (`python3 eval.py old`) and with them (`python3 eval.py`); then `report.py` counts them, and `compare.py` says how much of the difference could be luck |
| `curve.py`, `sooner.py` | What each extra drive adds, whether a neural network catches up with the trees, and what judging sooner costs. Run them again when there are new marks |
| `tonight.py` | What the app's own trees say on newly shared drives, and with `all` also what they noticed but kept quiet about |
| `page.py`, `page.html` | A page of what it would say, for the user to judge |
| `bars.py`, `missed.py` | How sure before speaking? Why did it stay quiet? |
| `check.py` | Is it cheating? (after `run1.py`) |
| `gate.py`, `gate2.py`, `gate3.py`, `facts.py`, `shuf.py` | For the design and its plan: how often and how soon it may speak, when a line is true, and what guessing scores (after `tune2.py`) |

`run8.py` needs TabPFN 10.5.0 in `cache/tabpfn/env` and its version 2 classifier weights as `cache/tabpfn/v2.ckpt`. Run it with the network blocked:

```bash
sandbox-exec -p '(version 1)(allow default)(deny network*)' ./cache/tabpfn/env/bin/python run8.py judge 0 mps ABCDEFGHI 1
```

Then the same with `judge 1 cpu ABCD 0` and `judge 1 cpu EFGHI 0`. Everything downloaded is in `cache/`, which git ignores and which can be deleted.

Results: [docs/TIMELINE.md](../../docs/TIMELINE.md), 2026-12-25.
