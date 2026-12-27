# Feedback of 27 December 2026: still too quiet

The user, after driving with the plainer coach (the build of 23:22, Feedback mode): "I still wasn't satisfied with the number of comments in feedback mode. I expected more."

## The five drives, replayed through the corrected coach

| Drive | Moving | Things seen | Comments | A minute | Longest silence while moving |
|---|---|---|---|---|---|
| 26 Dec, 11:30 pm | 3 min | 36 | 3 | 0.9 | 93 s |
| 26 Dec, 11:38 pm | 3 min | 40 | 6 | 1.8 | 65 s |
| 26 Dec, 11:51 pm | 36 min | 280 | 59 | 1.6 | 116 s |
| 27 Dec, 1:31 am | 11 min | 107 | 24 | 2.2 | 73 s |
| 27 Dec, 2:23 am | 28 min | 249 | 65 | 2.3 | 86 s |

What the user heard differs a little: the build in the car had not had the review's fixes, and the app does not log what it said.

**Why it is quiet:** it speaks only of what the trees call good or bad. Yellow, 515 of the 712 things seen, gets no words. Being less strict would not change that much.

## Two ways to say more

[Samples with sound](../design/coach-how-much-2026-12-27.html). Tried by arithmetic, not built.

| | Two evening drives of 26 Dec | These five |
|---|---|---|
| 1. As it is | 2.5 a minute | 1.9 |
| 2. Small corrections too | 4.1 | 3.5 |
| 3. Also a word for what was fine | 5.5 | 4.9 |

**The small corrections against Claude's marks** on the eleven judged drives, wherever the arithmetic holds:

| Line | Times | Moment judged good | To fix |
|---|---|---|---|
| "Neutral, if you're waiting." | 124 | 0% | 34% |
| "Clutch later. Let the engine slow you." | 116 | 12% | 9% |
| "Slower on the pedal." | 116 | 4% | 20% |
| "Brake a little softer." | 41 | 0% | 22% |
| The five about gas and clutch while changing or moving off | 61 | 3% | 2% |
| "Let the revs drop, then clutch up." | 3 | 1 of 3 | 0 |

The rest were judged fine or unsure. So they seldom correct what was done well. The one about the clutch is the weakest and the most frequent, and waits for the user's word.

## Built (D79)

| Drives | Before, a minute | Now | Longest silence while moving |
|---|---|---|---|
| The two evening drives of 26 Dec | 2.5 | 2.6 | 3 min |
| The five after them | 1.9 | 1.9 | 2 min 28 s |

Far less than the 4.1 and 3.5 tried by arithmetic. A review showed that most of the difference was not so: "clutch later" blamed what the clutch lesson teaches, "less gas" read the revs of the gear before, and "brake softer" was said while the driver still had to brake.

**What is left is little, because the driving is gentle.** Of 356 brakings on the seven drives, about 280 never reached 1.5 m/s². Of about 370 presses of the accelerator that were neither good nor bad, 285 were not sudden.

**Limits, from the eleven judged drives:** a press of more than 22% in half a second (30% when the foot comes back after a change up: of 110 sudden ones there, none was marked good), a braking that peaked between 2.0 and 3.5 m/s² (of 39, none good).

## Taught again on all 16 drives (the same day)

Claude read the 770 moments of the five drives and judged them before looking at what the coach had made of them: 56 to fix, 98 good, 502 fine, 114 unsure (`poc/coach/mark4.py`). With the eleven earlier drives, 3,153.

Each drive scored by trees that never saw it, without the five drives' marks and with them (`eval.py old`, `eval.py`, `compare.py`):

| | Without | With | 90% of the time between |
|---|---|---|---|
| The five: right, where Claude was sure | 83.1% | 85.5% | +1.6 to +3.1 |
| The five: mistakes caught | 35 of 56 | 38 of 56 | 0 to +9 points |
| All 16: right, where Claude was sure | 81.4% | 82.4% | +0.1 to +2.0 |
| All 16: mistakes caught | 194 of 275 | 204 of 275 | +1 to +6 points |
| All 16: called a mistake, but fine | 48 | 54 | |
| All 16: called good, and good | 257 of 519 | 270 of 533 | |
| Braking mistakes caught | 30 of 65 | 42 of 65 | |
| Braking called a mistake, but fine | 5 | 15 | |
| Early changes up caught | 49 of 52 | 45 of 52 | |

Always saying "fine" is right on 76.5% of the sure moments of the five drives.

**What the app would have said on the five drives,** by its own rules, never having seen the drive: 163 comments instead of 157. Of the corrections of mistakes, 25 of 43 were of marked mistakes instead of 22 of 45, and 4 of things that were fine instead of 7. The rest were of moments Claude was unsure of. How much it says is about the same: this makes it righter, not more talkative.

**To keep in mind:** the marks are all Claude's, of one driver in one car, and part of the gain on the five drives may be that they were judged in one sitting. The five drives are only five.
