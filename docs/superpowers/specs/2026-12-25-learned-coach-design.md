# The learned coach: design

Date: 2026-12-25. Status: **approved by the user (2026-12-25). Nothing here is built yet.** It carries out D65 and replaces how the coach of D47 judges.

**Changed by the user (2026-12-25), after approval:** the core first, as crude as needed; it may speak often, so the limits on how often it talks and "corrections only" are off until the end. The order of work is now [the plan's](../plans/2026-12-25-teach-and-exam.md).

Items marked **(my call)** were not decided by the user. They are proposals to correct.

## Intent

The first coach failed: it spoke about things that weren't happening, late, and without saying which moment it meant. Claude's coaching of the same drive was "perfectly spot on". This design puts that judgement into the app, as a small model that runs on the phone.

It is for a beginner, who learns only if the words come while they can still feel what the car did. The user, an experienced driver, tests it first.

## Goals

1. Say something true about the moment that just happened, and name that moment.
2. Say it within about 2 seconds of the moment, and never more than 4, or not at all. Braking is the exception: it is still going on, so its line waits for the brake to come up.
3. Stay quiet the rest of the time.
4. Get better with each drive, without rewriting the app.
5. Work with no internet, on a midrange phone.

## Non-goals (this version)

- Conversation, or sentences made up by an AI. Every line is written by us.
- An online AI (D65).
- The phone changing its own model. In the experiment, learning without feedback did not help.
- Other cars. The coach stays off in a car the app doesn't know, as today.
- Rebuilding lessons on the new model (see "What happens to the old coach").

## Anti-goals

- Correcting something that didn't happen. This is the worst failure, worse than missing a mistake.
- Limits picked by hand to decide whether something was a *mistake*.
- Scores, streaks or nagging.
- Needing a touch or a look while driving.

## What the experiment showed

From `poc/coach/`, on nine drives, one car, one driver; details in [TIMELINE.md](../../TIMELINE.md), 2026-12-25. Each drive was judged by a model that had never seen it.

- Boosted trees, tuned, score 0.855. TabPFN, far larger, scores 0.87, and the difference can't be told from luck.
- **Corrections only, at least 70 % sure, under the speaking rules below** (`poc/coach/gate3.py`): 43 comments in 2.7 hours, about 16 an hour. 36 matched Claude's judgement, 5 were ones Claude was unsure of, 2 were wrong, both borderline (a press in 3rd at 28 km/h, a 12 s wait). Half would come 1.5 s after the moment, nine in ten within 3.2 s. *(Measured again on 2026-12-25 while planning, with every line's truth checked when it is spoken; the approved text said 47, 38, 6 and 3.)*
- **Praise is weaker:** at 80 % sure, 61 comments, 45 right, 4 clearly wrong, 12 unsure.
- More drives help most: 0.69 with four, 0.81 with eight (before tuning).

Two cautions. These figures measure agreement with Claude's judgements, not whether the user agrees. And the 70 % was picked after seeing the results, so it must be proved on new drives.

## Approaches

| Way | For | Against |
|---|---|---|
| **A. Arithmetic finds the moments, learned trees judge them (chosen)** | Best score that fits a phone; needs few examples; tiny | Notices only the kinds of moment we list |
| B. A neural network listens to the raw signals all the time | Could notice things nobody listed | Found 10 to 13 of 77 marks; the best network given listed moments still scored below the trees; needs far more drives |
| C. TabPFN, or trees taught by it | Highest score | Too heavy for the phone; trees taught by it barely changed what would be said, and its licence sets the model's name |

An online AI and hand-written rules were ruled out by the user (D65). The user agreed to a design after seeing A's results.

## How it works

```
car messages ─┐
              ├─> signals, 10 a second ─> moment finder ─> model ─> may it speak now? ─> voice
phone motion ─┘                                              └────> kept with the drive
```

### 1. Signals

Ten times a second: speed, engine speed, accelerator, clutch, brake, how fast the car is gaining or losing speed, bumps, and turning. The app keeps the last 12 seconds. *(Effort was listed here too, but the experiment's model never used it.)* All of it is arithmetic on what the coach already hears.

The app and the training must calculate these identically. If they differ, the coach will do well in tests and badly in the car.

### 2. Moment finder

It notices that something happened. It never says whether it was good or bad.

| Moment | Noticed when |
|---|---|
| Change up, change down | the clutch comes up in another gear |
| Pull-away | the clutch comes up at low speed in the same gear, with the accelerator pressed |
| Press | the accelerator goes down at low engine speed |
| Brake | the brake goes on above 20 km/h |
| Clutch held | the clutch has been down for 8 s |
| Steady | 20 s at nearly one speed, with no clutch or brake |
| Roll | 5 s rolling in gear with no pedals |

The gear comes from engine speed divided by road speed. The car's ratios go into its profile, `verna.json`.

These are the experiment's definitions. The numbers decide what gets *looked at*, not what is a mistake. The experiment's finder reads a finished recording; the app's must do the same as the drive happens, using nothing later than 1.5 s after the moment.

### 3. Model

For each moment it gives three chances that add up to 1: **fix**, **good**, **nothing to say**. It is several sets of small decision trees, averaged. The settings are chosen as in the experiment: always on drives other than the one being scored.

It is one file in the app, holding the trees, the list of signals it expects, its version, and how sure it must be before speaking. The app refuses a file whose signal list doesn't match its own; the coach then stays off and says so. The code that reads it is plain Kotlin in `:core`, with no new library.

### 4. What it says

The model decides **whether** to speak. Facts decide **which** line: the kind of moment, the gear, and what came just before.

**A line is said only if its own words are true.** The app checks each line's facts first: "early for 3rd" needs the change to have been into 3rd and the engine to have been low after it. In the experiment, 4 of the 34 changes up that Claude marked as mistakes were really "changed up, then braked", at healthy engine speeds; without this check, two of them would have been called "early". If no line is true, it says nothing. A line about now, like "You're in 3rd", is checked again at the moment it is spoken, because the driver may have changed gear while it waited. *(Added while planning, 2026-12-25.)*

Each correction in the training examples also gets its reason. When several reasons for a brake are true, the first in this order is used: braked in a bend; changed up, then braked; pulled hard, then braked.

| Reason | Line (more wordings to be written) |
|---|---|
| Changed up too early | "Bit early for 3rd. Hold 2nd a little longer." |
| Pulled away, or pressed hard, in 3rd or 4th with the engine low | "You're in 3rd. Take 2nd." |
| The same in 2nd, or when the gear can't be told yet | "The engine's struggling. Press more gently." **(my call:** it never says "take 1st" while rolling**)** |
| Pulled hard, then braked | "You sped up, then braked. Ease off sooner." |
| Changed up, then braked | "You changed up, then braked. Look further ahead." |
| Braked in a bend | "You braked in the bend. Slow down before it." |
| Clutch held at a standstill | "Long wait. Take neutral and rest your foot." |

Each reason gets at least three wordings, used in turn. Only gears 1 to 4 can be told today, because no recorded drive clearly shows a higher one; above that, no line names a gear. Praise lines are written when praise is switched on. The user approves every line before it ships.

### 5. When it speaks

- **Corrections only at first,** when at least 70 % sure. Praise comes later, once it passes the same exam.
- **Timing.** Most moments can be judged 1.5 s after they happen. The line then has up to 2.5 s to find a chance; after that it is dropped and only kept for after the drive. A line about braking may wait until 1 s after the brake is released, but never past 6 s from when braking began. **(my call)**
- **Never** while braking, with the clutch down, in a bend, or while the driver is recording a voice note. The clutch line at a standstill is the exception, since the clutch and usually the brake are down then. **(my call)**
- **Two of D47's limits go:** waiting for the car to be steady, and staying quiet when the engine works hard. They made the old coach late, and they would silence "take 2nd", which only helps while the engine is struggling. **(my call)**
- **A speed breaker or pothole cancels a braking line.** If the phone feels a strong jolt while the line is waiting, the driver had a reason to brake, and nothing is said. How strong is set from the recorded drives (3.5 m/s², while planning). **(my call)**
- **At most one line every 20 s,** and the same reason at most once every 2 minutes. If two are ready, the surer one wins. **(my call)**
- If the phone's motion isn't available, bends can't be told, so nothing is judged. **(my call)**

### 6. "That was wrong"

This was the only way of learning by itself that helped in the experiment.

- **While driving:** nothing is ever needed. For 10 s after a line, a tap on its words marks it wrong. That is for a passenger, or for a stop.
- **After the drive:** the drive's page in History lists what the coach said, with the time, a small chart of that moment, and **Right**, **Wrong**, **Don't remember**.
- No answer means no answer. It is never counted as "right".
- The coach also speaks on drives that aren't recorded, but answers are kept only for recorded ones. **(my call)**

The screens are drawn and approved before they are built (house rule).

### 7. What is kept

Each recorded drive gets one more file, `coach-moments.jsonl`: every moment found, its three chances, the model's version, what was said or why it stayed quiet, and the user's answer. It holds no VIN and goes into the drive's share, which is how it reaches the training.

## Teaching it with new drives

A new folder, `teach/`, rewritten cleanly from the experiment; `poc/coach/` stays throwaway. It runs on the Mac and needs only Python and numpy.

1. The user shares a drive from History, as today.
2. **It is an exam first.** The current model judges it before learning from it, because a drive can be unseen only once.
3. Claude judges its moments. The user's answers win over Claude's judgement. Voice notes can't help yet: their sound stays on the phone and is left out of shares (open question 1). Until then, the user tells Claude in words, or answers on the page.
4. The model is retrained on every drive, old and new. This takes minutes at most.
5. The new model replaces the old only if it does at least as well on drives neither has learned from: its corrections are no more often wrong, and its score is no lower. For this, both ways of training are run with the newest drives left out. "Wrong" goes by the user's answers where there are any, and Claude's elsewhere.
6. It reaches the phone in an app update. Installing always needs the user's OK. Opening a model file directly on the phone can come later.

Each judgement records who made it: Claude, or the user. Today only 24 highlights are confirmed by the user.

**When a mark is wrong:** it is corrected, never deleted, and the model is retrained.

## Proving it before it speaks

Each gate must pass before the next begins.

**Gate 1: the exam, on the Mac, before the user hears it.** Two new drives of at least 30 minutes, recorded after this design, with the app as it is now. The user gets a page like the one from 23 December, the same day, showing what the coach would have said. It passes if:
- the user calls at least 9 in 10 of the corrections they remember right;
- none is about something that didn't happen;
- there are at least 20 answered corrections, or a third drive is added.

If it fails, the drives become training examples and two more are needed.

**Gate 2: the app computes what the training computed.** On the three drives in `samples/`, the app finds the same moments as the training code, and its chances agree to within 0.01. When the ten-a-second clock starts up to 0.1 s earlier or later, as it will in the car, at least 98 % of the moments must still be found and at least 95 % of the spoken lines stay the same.

**Gate 3: in the car.** One drive with the user, corrections aloud. Measured: the time from moment to voice, how many lines were dropped, and what the user marked wrong. It passes if half the lines come within 2 s and nine in ten within 4 s, leaving out braking lines, and the user wants it left on.

**Before anyone else gets it: a midrange phone.** Judging one moment must take under 20 ms and the voice must start within 0.5 s. Which phone is still to be chosen. Only the voice has been timed so far, on the user's fast phone (37–67 ms). If the voice is too slow, the lines are recorded in advance; there are few enough.

## What happens to the old coach

- **Its fixed rules stop speaking** as soon as the new coach is in, and its old praise and reminders go too, including the ones about a cold engine and resting the turbo. **(my call)** Those can return as plain car-care reminders if the user misses them.
- **Lessons stay as they are for now,** with their own rules, and still work. During a lesson, only the lesson speaks. Moving them onto the new model is the next design, since D58 and D63 make a lesson the coach's focus. **(my call)**
- The voice, the speech gate's "one phrase at a time", and the coach's on/off stay. Rare and Often go, as in the approved drawings (D64): the coach is on or off.
- The report after a drive uses the new moments: the habit that came up most, and the list to answer.

## Order of work

1. `teach/`: signals, moment finder, training, exam page. Judgements carried over from the experiment, each correction with its reason.
2. Two new drives for the exam, with today's app; ideally one with some driving above 4th gear. Then Gate 1.
3. In `:core`: signals, moment finder, model reader. Gate 2.
4. Drawings of the drive's list and the tap, for approval.
5. Speaking, keeping the moments, the list in History; the old rules go quiet.
6. Gate 3.

Steps 1 and 2 decide whether 3 to 6 happen at all.

## Risks

- **It copies Claude's mistakes.** A reviewer found real errors in Claude's earlier marks. The user's answers are the correction; Gate 1 is judged by the user, not by Claude.
- **One car, one driver.** A beginner makes mistakes this driver never does, so it won't notice them until it learns from beginners. It should not be sold or given to others before that.
- **It can't see the road.** It can't know why the driver braked. In the experiment it wrongly corrected 1 of 23 hard brakes that were followed by a bump.
- **The clutch and brake signals are still "likely",** not confirmed by the parked pedal test. That test should be done before Gate 3.
- **Clutch held while rolling** is marked both as a mistake (confirmed by the user) and as fine (Claude's). Until the user settles it, it is not corrected.

## Open questions for the user

1. **May a drive's share include the voice notes, when the user ticks it?** Today the sound never leaves the phone. Without it, words spoken into Mark moment can't teach the coach; only the time of the mark can.
2. **Rolling in slow traffic with the clutch down for 10 seconds:** a mistake, or fine? The user confirmed it as a mistake for 23 December; Claude marked the same thing as fine on 20 December.
3. **About 16 corrections an hour:** right for a beginner, or too many?

None of them blocks the start.

## Constraints that stay

Read-only towards the car (D2, D52). No internet and no location permission. `samples/` is never edited, captures never enter git, the VIN is never printed. The app stays at 120 Hz.
