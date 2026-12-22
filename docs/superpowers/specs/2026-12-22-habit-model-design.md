# Habit model: design

Date: 2026-12-22. Status: **proposed, waiting for the user's approval.** Nothing is built.

Builds on branch `coach-points` (read at `9cb1c04` and `bb54a7c`; it is still moving), not on `cardiag-app` as it is today. That branch must be merged first. A fresh engineer checked this design against the code on 2026-12-22, and it was corrected from what they found.

## Intent

The coach has fixed rules. It knows what a mistake is, but not what is normal for this driver, which habit matters most, or what the driver has already heard many times. The habit model learns that from the driver's own drives, so the coach can correct the right thing and notice real improvement.

**The user's words:** learn my driving habits first. After a month: smoother driving, less clutch wear, better fuel economy, fewer early shifts that lug the engine, and other patterns drivers commonly have. Eventually it should pick up all sorts of patterns, both correcting and congratulating.

## Goals

- Learn how often each habit shows for this driver, in slow traffic and on flowing roads separately.
- Praise a drive that is clearly better than the driver's usual.
- Work on one habit at a time, chosen from what the drives show.
- Notice early upshifts that make the engine labour. Today's rule cannot (see "What the drives show").
- Notice downshifts where the revs were not matched and the clutch dragged the engine up to speed (added by the user, 2026-12-22). Nothing judges downshifts today.
- Learn from drives already recorded, as well as new ones.
- Prove on recorded drives that it is right before it says anything personal.

## Non-goals (this version)

- A neural network, or any trained model file.
- Finding new kinds of pattern, or asking the driver to rate moments. See "Later stages".
- Fuel figures. No fuel reading is confirmed, so the coach works on fuel-saving habits and never claims litres or money.
- Turning without the indicator. See "Indicators".
- Freely written sentences. Every sentence is still written by us (D47).

## Anti-goals (it fails if it does these, even if it works)

- **Treating a bad habit as fine because it is usual.** The fixed rules alone say what a mistake is. The model never loosens a rule.
- Praise for being merely usual, or for a change that is only chance.
- Saying aloud that a drive was worse than usual. That goes in the report, as a plain fact.
- Scores, grades, streaks or badges (from the coach's design).
- A personal claim before there is enough evidence for it.

## Constraints

- Read-only (D2): no new questions to the car.
- Offline, no internet permission. Everything stays on the phone.
- No numbers spoken while driving (D47).
- Only the car it knows (D40).
- Anything visible is drawn and approved before it is built (house rule).
- `samples/` is never edited. `captures/` may be used for tuning and is not committed.

## What the drives show

Measured on 2026-12-22 from the six real drives (about 78 minutes, all from 20 December). One is 24 seconds without moving, so five are useful. These counts come from a quick script that reads the values 10 times a second. The app's detectors will give somewhat different counts.

| Habit | 14.7 min | 7.5 min | 5.2 min | 10.0 min | 40.3 min | All |
|---|---|---|---|---|---|---|
| Upshift lands under 1,200 rpm with the pedal at 25% or more | 16 of 40 | 0 of 3 | 2 of 9 | 3 of 10 | 14 of 38 | 35 of 100 |
| Clutch held over 3 s while moving | 24 of 66 | 0 of 5 | 4 of 13 | 8 of 19 | 51 of 110 | 87 of 213 |
| Brake within 1.5 s of lifting off | 15 of 33 | 6 of 21 | 3 of 17 | 14 of 46 | 81 of 149 | 119 of 266 |
| Average speed while moving | 30 km/h | 35 km/h | 19 km/h | 20 km/h | 19 km/h | |

- **The straining rule was too strict to fire on any of these drives.** It needs effort above 70% under 1,200 rpm. With the clutch up at 10 km/h or more, effort under 1,200 rpm never passed about 60%.
- **`good-change` may praise a shift that lands too low.** It judges the revs when the clutch goes down (1,600–2,500 rpm), not where they land. The median upshift started near 1,800 rpm and landed near 1,175.
- Five drives from one day are not enough to know a usual. This table shows only that the habits happen often enough to learn.

- **Downshifts, from a second script at full message rate: about 39 plausible ones.** In 3 of them the revs were pulled up by 150 rpm or more within 0.4 s with the foot off the accelerator, which means the clutch did it. In 7, by 100 rpm or more. One of the 3 also shook the phone clearly (7.2 m/s², where about 2 is normal).
- **Two simpler signs of a bad downshift don't work.** Comparing the revs as the clutch signal clears fails, because the clutch has already bitten by then and the revs match. The phone's jolt alone fails too: a typical downshift shakes it no more than the road does.

"Too low" is a first guess. Effort has not been calibrated, and low revs on a light throttle are fine in a diesel. The driver's ear settles it (see "Proving it").

## How it works

```
the car ──> detectors ──> chances and findings ──> the coach speaks
            (rules)              │                      ▲
                                 ▼                      │
                          this drive's shares ──> usual, and the focus
                                 │                      ▲
                                 └── drive ends ──> habits.json
```

### 1. What is learned

One number per habit: its **share**, findings divided by chances. The detectors already count both. A habit is any rule with a `habit` name in `coach-rules.json`.

Four goals matter most, and only their rules can become the focus:

| Goal | Rules |
|---|---|
| No lugging | `low-landing` (new) |
| Less clutch wear | `riding-clutch`, `clutch-waiting`, `slipping-clutch` |
| Smoothness | `unmatched-downshift` (new), `rough-shift`, `sudden-lift`, `hard-braking`, `jerky-stop` |
| Fuel | `accel-then-brake`, `late-upshift`, `restless-pedal`, `slowing-on-power` |

A new `goal` field on the rule says which it serves. Goal rules without a `habit` name are given one.

### 2. Like with like

Each chance is counted as **slow** or **flowing**: the average speed over the last 3 minutes of moving, under 25 km/h or not. With less than 1 minute of moving so far, the chance isn't counted for learning. A chance belongs to the pace at the moment it closes.

### 3. The usual

For one habit at one pace, over the last 60 counted drives. A drive counts when it had 5 or more closed chances there and the engine ran 3 minutes or more.

- Weight of a drive: `n / (n + 10) × 0.93^age`. `n` is its chances and `age` is how many counted drives came after it. So one long drive can't dominate, and a drive's weight halves after about 10 newer ones.
- **Usual** `U` = the weighted average of the drives' shares.
- **Spread** `S` = the weighted standard deviation of those shares around the usual, never less than 0.08.
- **Ready** when there are 5 or more counted drives, on 3 or more different days, with 50 or more chances in all. Until then nothing personal is said about that habit at that pace.

### 4. Better or worse than usual

**One verdict per habit per drive, reached once, when the drive ends.** Checking after every chance gives luck many tries: in the reviewer's simulation of a driver who never changes, that made false claims on up to about half of long drives.

Only chances at a ready pace count, and there must be 20 or more, `N` in all. With `n` chances at each ready pace:

- **Expected share** = the sum of `n × U`, divided by `N`. So a drive that was mostly traffic is held against the usual for traffic.
- **Margin** = the larger of 0.10 and `1.5 × √(V)`, where `V` is the sum of `(n/N)² × S² + n × U × (1 − U) / N²` over the ready paces.

A share below expected by more than the margin is **better**. Above by more than the margin is **worse**. Anything else is **usual**.

Simulated for one pace, with made-up drives of 5 to 60 chances (20 or more in the drive judged):

| | Result |
|---|---|
| Habit unchanged, wrongly called better | 1–7% of drives |
| Habit unchanged, wrongly called worse | 2–10% |
| Habit halved, noticed on a single drive | 29–62% |

So it stays quiet more often than it errs, and a real improvement may take a few drives to be noticed. A habit with a usual near 0.10 or under can't earn "better"; the report's "went well" covers it.

### 5. The focus: one habit at a time

A habit's **overall usual** is the usual of its ready paces, weighted by their chances. At the start of a drive with no focus, the coach picks the goal rule with the highest overall usual, if it is 0.15 or more.

It keeps that focus until either:
- **mended:** over the last 5 drives that counted for it, the share is half or less of the overall usual it was chosen with; or
- 15 such drives have passed.

Then it picks another. The old one can't return for 10 drives.

What the focus changes in `CoachPolicy`:
- When several points could be said, the focus goes first, for faults and praise alike. The turn-taking between fault and praise stays.
- A fault that isn't the focus and has been said on 5 or more of the last 10 drives is said at most once a drive.
- Every other limit in `CoachPolicy` stays as it is on `coach-points`.

A lesson the driver picks replaces the focus for that drive. The focus works under "Everything" on the Coach page approved in D64. That page isn't built yet, so the focus waits for it. Nothing before step 5 of the order of work does.

### 6. The new rule: `low-landing`

- **Chance:** each upshift, by the same test `good-change` and `late-upshift` use (`AfterUpshift`), so all three agree on what an upshift is.
- **Finding:** the revs are under 1,200 when that test judges the shift, and the pedal reaches 25% or more within 2 s of the clutch coming up.
- **Watching first:** until the driver has confirmed it (see "Proving it"), it is only counted. It isn't spoken, isn't in the report, and has no effect on any other rule's praise.
- **Then:** spoken, `about: shift`. A shift that lands too low is no longer a good change, in speech or in the report's count. It also ends a `clean-stretch`, as any fault does.
- **Phrases:** "Hold this gear a little longer." / "A few more revs before you change up." / "Let it rev a bit more, then change."
- **Praise:** "Good, the engine sounds happier there." / "Nice, enough revs for the next gear."
- **Report:** "Changed up too early {n} of {chances} times". Reason: "pulling from very low revs strains the engine and gearbox".

"Changing up too early" was one of the six points left out of the approved list on 2026-12-22. It comes back because the user has since asked for it by name. `straining` stays as it is.

### 7. The new rule: `unmatched-downshift`

When the clutch comes up in a lower gear, the engine must turn faster. Either the driver raises the revs first with the accelerator (rev matching), or the clutch drags the engine up, which jerks the car and wears the clutch.

- **Chance:** a clutch press that starts at 10 km/h or more, lasts 7 s or less, never falls under 5 km/h, and ends in a lower gear: 0.9 s after the release, with the clutch still up, revs per km/h are 1.15 to 2.6 times what they were before the press. Above 2.6 is most likely a car rolling with the clutch not fully home, so it isn't counted.
- **Finding:** between 1.5 s before the release and 0.5 s after it, the revs rise 150 rpm or more within 0.4 s, end at 900 or more (so it isn't the engine catching its idle), and the accelerator is at 3% or less from 0.3 s before the rise to its end.
- **The jolt is kept with the finding but doesn't decide it.**
- **Watching first,** exactly as `low-landing`: only counted until the driver has confirmed it.
- **Then:** spoken, `about: shift`, goal smoothness. It may be said at a stop, because downshifts often come just before one.
- **Phrases:** "Changing down? A touch of accelerator before the clutch comes up." / "Raise the revs a little as you change down." / "Going down a gear, bring the clutch up more slowly."
- **Praise,** only after it has been corrected and three clean downshifts followed: "Smoother going down the gears. Nice." A single downshift isn't praised as rev matched, because the car's messages can't tell matching from simply accelerating away.
- **Report:** "The clutch pulled the engine up to speed on {n} of {chances} downshifts". Reason: "it jerks the car and wears the clutch".

**What it can miss:** a clutch let up very slowly hides the mismatch by slipping. That is smooth, so it isn't a fault here.

**How often:** about one downshift every two minutes in these drives, so only long drives reach the 20 chances a "better than usual" verdict needs. The rule itself works on any drive.

The gear-change lesson says today that the coach "judges upshifts, not downshifts". That sentence changes when this rule starts speaking, and the user reads the new text first.

## What the driver hears and sees

**Praise.** A "better" verdict comes at the end of a drive, so it is said once, at the first calm moment of the next drive, and only for one habit (the focus first, then the biggest improvement):

> "Your clutch work was better than usual last time."

This replaces `better-than-last` for a habit once any of its paces is ready. `better-than-last` looks again after every chance, so it is open to the same luck; until then it stays as it is.

**In the drive's report,** one line under the habit, only when it was clearly better or worse:

```
To improve
Clutch held while moving
Clutch held down for long spells 30 of 50 times
More than your usual, about 4 in 10
```

**On the Coach page,** under "Everything", the current focus:

```
Everything
Working on: clutch work
```

These places are Claude's proposal. They are drawn in the D64 style and approved before they are built.

## Where it is kept

`habits.json` in the app's files, through `AtomicJsonFile`. It holds one record per drive: when it started and ended, the car's key, and for each habit and pace its rule version, chances and findings; also which faults were said, and the focus. Up to 200 drives. It holds no VIN and is not part of a shared drive.

The usual is worked out from the records when a drive starts, never stored. That is a few hundred small sums, so it costs nothing noticeable in speed or battery.

Each rule gets a `version`. When a rule's limits or code change, the version goes up and older records of that rule are ignored.

**Learning from recorded drives. A recording always wins.** After each recording ends, and once for all the old ones, the phone runs it through the detectors without speaking. One record is made for each engine run in it. These replace any live record that overlaps, because the live coach stops when it is switched off or the app leaves the screen, and a recording doesn't. What the coach said, and the focus, are carried over from the live record. Otherwise live records are kept only for drives that weren't recorded.

- It runs on a worker thread, oldest first, never while a drive is being recorded or an adapter is connected, and can be interrupted.
- It runs again for all recordings when a rule's version changes.
- Deleting a recording keeps its record.
- If the file is damaged, it starts again from the recordings.

## Proving it

The model starts **watching only**: it keeps records and says nothing personal. A test in `:core` reads a folder of drives in time order and prints the results.

**For the model.** Only goal habits with 15 or more counted drives at a pace are tested, and at least 3 habits must qualify.
1. **It predicts.** Averaged over those habits, the usual is closer to the next drive's share than the last drive's share is.
2. **It isn't fooled by chance.** With the same drives in shuffled order, 100 times, at most 10% of verdicts are "better" and at most 10% are "worse".

If both hold, it is switched on for the habits that qualified, and for each later one when it reaches 15 drives. If either still fails at 30 drives, the model isn't shipped and `better-than-last` stays.

**For the two new rules,** which don't need the two above:

3. **The driver agrees about lugging.** On one quiet drive, a passenger presses Mark moment each time the driver says the engine feels laboured, 10 times or more. At least 7 of 10 marks must come within 10 s after a finding, and at least half of the findings must have a mark. If not, the 1,200 rpm and 25% limits are changed and tried again on the same recording, then confirmed on another drive.
4. **The rule tells a matched downshift from an unmatched one.** On the same drive, on an empty road, the driver does 8 downshifts from 3rd to 2nd at about 30 km/h: 4 with a touch of accelerator and 4 without, letting the clutch up at a normal pace and never forcing it. The passenger presses Mark moment before each and writes down which was which. At least 3 of the 4 unmatched must be found, and at most 1 of the 4 matched. If not, the limits are tuned on that recording and tried again on another drive.

**Automated tests:** the usual, spread and readiness on made-up drives with known answers; a sudden change of habit; one odd drive; a damaged file; an old rule version; both new rules on the three samples; a recording replacing the live records it overlaps; and that switching the model on changes no other rule's findings, except `good-change` and `clean-stretch` as described for the new rules.

## Order of work

1. After `coach-points` is merged: the `low-landing` and `unmatched-downshift` rules, only counted.
2. The records, and learning from recorded drives. Watching only.
3. The user drives normally and records. Varied trips help most: cold starts, traffic, highway. One drive, with a passenger, has the lugging marks and the downshift test.
4. The tests on those drives, and the limits tuned. Each new rule starts speaking here, once its own test passes.
5. After D64's drive report and Coach page are built: the report line, the focus line and the praise, drawn, approved, built and switched on.

## Indicators

No signal blinks like an indicator in any of the six drives. A steady "stalk moved" signal could still be there.

**The check:** parked, ignition on, recording: left for 10 s, right for 10 s, hazards for 10 s, with Mark moment pressed before each. If a bit follows them, turning without the indicator gets its own design, because the phone's motion sensor alone can't tell a turn from a bend in the road. If none does, the idea is dropped.

This blocks nothing here.

## Later stages

Each gets its own design, and only if the stage before it proved useful.

| Stage | Model | Needs first |
|---|---|---|
| Unusual moments: "good, bad or ignore?" after a drive | A simple measure of how unusual a moment is | A usual that has proved itself |
| Learn which moments matter to you | Boosted trees | A few hundred rated moments |
| Tell traffic, hills and turns apart | A small 1D convolutional network | Many varied drives with those labelled |

The raw recordings keep everything, so nothing extra has to be saved now for these.

## Approaches considered

- **A. A small statistical model on top of the rules. Chosen by the user on 2026-12-22, on Claude's recommendation.** It learns from few drives, every claim can be traced to counts, and it adds only small sums to the phone's work. It learns only habits we have named.
- **B. A small neural network or boosted trees now.** They could find subtler patterns. But 78 minutes without labels would teach them only to copy the rules.
- **C. Keep comparing with the last drive only.** Already built. But one drive in heavy traffic makes the next one look like an improvement.

## Claude's calls (correct any)

- Every figure above that isn't a measurement: 25 km/h, 5 drives, 3 days, 50 chances, 0.93, the margins and the rest. They are first guesses, to be tuned in step 4.
- The downshift limits: 150 rpm, 0.4 s, 3% and the gear ratios. With only 3 findings to go by, they are weaker guesses than the rest.
- One focus at a time.
- "Worse than usual" is written, never spoken.
- Drives that weren't recorded are learned from too, for as long as the coach was on and the app in front.
- Praise for a better drive comes at the start of the next one, so it is judged once, on the whole drive.
- Everyone who drives this car is learned as one driver.
- Only counts of habits are learned. The usual upshift revs stay a line in the report, as today.

## Left to the builder

- Class names and how the records reach `Coach` and `CoachPolicy`.
- How the worker thread is scheduled and interrupted.
- Exact report wording within the examples above.
- Where the test reads its folder of drives from.
