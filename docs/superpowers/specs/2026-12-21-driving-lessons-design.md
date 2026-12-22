# Driving lessons: design

Date: 2026-12-21. Status: shape agreed with the user in conversation (learn, practise, review); screens approved from drawings. Not built. No D-entry yet. *(Out of date: recorded as D48 and built; see below.)* It builds on the driving coach: [2026-12-21-driving-coach-design.md](2026-12-21-driving-coach-design.md). Read that first. Its constraints, signals, rules and voice limits all apply here.

**Status (2026-12-22):** built (D48) and merged into `cardiag-app` on 2026-12-22; installed on the phone; not yet tried on a drive. Notes in *italics* after a sentence mark what changed; the original text is kept.
- **Built:** the six lessons in `lessons.json`, four lesson-only rules, the fading schedule, one kept record per lesson, five example clips (warm-up has none), the lessons list and a lesson's page, Listen, the review sheet, and the live-screen changes (sentence above the button, the line fading at top and bottom).
- **Changed since:** D53 (Lessons is an entry in the row of actions, not a top-bar book icon), D56 (one review sheet with the rest of the drive inside it; "Stop the lesson" on a lesson's page; an example returns to its lesson), D61 (a chance counts as clean when it closes).
- **Decided, not built:** D58 folds Lessons into Coach, with a lesson as the coach's focus and one Stop. D59 plays a lesson's example in History's player.
- **Not done:** the user's read of the six Learn texts as an expert. Pedal-jab and cold-effort are still to be tuned on lesson drives (D48).

## Intent

The coach notices habits during any drive. A lesson teaches one skill on purpose:
- It explains the skill while you are parked.
- It watches only that skill on one drive.
- It tells you afterwards how that went compared with last time.

The user wants lessons in throttle control, brake control, fuel economy and more, each as an individual lesson. The user is the first learner and a very experienced driver, so the lessons must hold up to an expert's scrutiny.

## Goals

- Individual lessons, each about one skill, each in three parts: **learn, practise, review** (the user's).
- Rich spoken explanation, for which Phonon 31M runs on the phone (the user's; see the coach spec's voice section).
- A way to see whether you are getting better at a skill.
- Lessons can be added later, in the same way as the coach's rules.

## Non-goals

- Road skills: lane discipline, distance, mirrors, junctions. The car can't see the road.
- Hill starts and engine braking on a slope. The phone has no air-pressure sensor and the slope isn't known. *(Note, 2026-12-22: the app logs air pressure when a phone has the sensor (`MotionLog`, `TYPE_PRESSURE`); slope is still not worked out from it.)* They can come later if a way is found.
- A curriculum, levels or a course you must finish in order.
- Spoken text written freshly by a language model. Every sentence is written by us; the review fills in measured numbers.

## Anti-goals

- Grades, stars, badges, streaks, "lesson complete" fanfare or reminders to come back.
- Long talking while the car moves. Practise speech stays as short as the coach's.
- A number that sounds like fuel used. There is no fuel reading, so fuel economy is taught as habits.
- Comparing the driver with anyone else.

## The three parts

**1. Learn (parked).** A short page for the skill, read aloud by the model and written on screen:
- what it is;
- why it matters for this car, a manual diesel;
- what good looks like in the car's own terms (revs, effort, pedals);
- what the coach will listen for on the drive.

It shows one or two real moments, played on the engine screen from the sample drives (real drives of this car), e.g. a smooth pull-away against a jerky one. *(Built as one example per lesson. D59 decides it will play in History's player instead; not built.)* It is about one to two minutes when spoken. It can be skipped and read instead of heard.

**2. Practise (a drive).**
- The lesson is chosen before setting off. It lasts that one drive.
- The coach speaks only about this skill, and stays silent about everything else. The other rules still go into the normal summary.
- The voice limits of the coach spec all still hold: speak only when steady, never while braking, cornering, changing gear or pulling hard, phrases short and without numbers.
- **During a lesson, events the coach normally keeps for later may be spoken** once the car is steady again: hard braking, accelerating then braking, clutch in early before a stop, rough gear changes (the user's, 2026-12-21). This holds only for the lesson's own skill, and the usual quiet-moment limits still apply. Outside lessons they stay "after" rules.
- Unlike Rare, practise also says when something was done well, because immediate feedback helps while learning.
- **Feedback fades** as the drive goes on and the skill holds (Claude's call, from the guidance research: feedback that is always there helps during practice but is relied on afterwards). Roughly: early, it may speak after each clear event, at most once a minute. After three clean events in a row, it waits for a mistake or speaks at most every five minutes.
- It works with the small window over maps, as the coach does.

**3. Review (parked, after the drive).**
- Spoken and written: this skill's two or three measures for this drive, each next to the last practice of the same lesson.
- One sentence on what changed, and one suggestion for next time.
- No score.
- If the drive gave too few chances to judge (e.g. a highway drive for a clutch lesson), it says so instead of judging.

## The first six lessons

The measures are first ideas, to be tried on the recorded drives. Only lessons whose signals are trusted can be offered (see the coach spec's bar for a rule to be on).

| Lesson | What it would measure | Signals | Honest limit |
|---|---|---|---|
| Throttle control | how fast the accelerator moves (jabs, sudden lifts), sharp jumps in effort | accelerator, effort | the accelerator signal is "likely" |
| Brake control | how evenly the car slows (from road speed), how early braking starts, braking just after accelerating, hard braking | road speed, brake | the brake signal is on/off only: how hard the pedal is pressed is unknown |
| Fuel-saving habits | revs at change-up, coasting in gear with foot off (fuel cut-off), idling time, accelerating then braking | revs, road speed, accelerator, clutch, brake | no fuel reading: habits, not litres |
| Clutch control | time the clutch is down per gear change, slipping with power, pull-aways, holding the clutch while waiting | clutch, accelerator, revs, road speed | the clutch signal is on/off only: how far it is pressed is unknown |
| Smooth gear changes | revs matching road speed when the clutch comes up, jolts | revs, road speed, clutch, phone motion | the gear number is unknown, so the gear is inferred from rev/speed ratio clusters |
| Warm-up | revs and effort before the coolant is warm | revs, effort, coolant | — |

Clutch control, smooth gear changes and most of the others need the clutch and brake signals confirmed first (the coach spec's parked test). *(Superseded by the user's simplification in D47: rules run on "likely" signals, so all six lessons are offered without the parked test.)*

**Lessons as data:**
- Each lesson is an entry in a lessons file. It holds an id, a title, the learn text, the example moments, the rules or measures it uses, the practise phrases (good and bad), and the review sentences with spaces for numbers.
- A new lesson is a new entry, plus a new measure in code only if none fits.
- Lesson ids are stable.

## What is kept

- A small record of the last counted practice of each lesson: lesson id, date and time, drive length, the measures and how many chances there were.
- It is kept on the phone, separate from drives, and not shared.
- Only the review uses it, and only within the same lesson.

This is the single exception to the coach's "no counts compared between drives", because comparing is how you know you have improved. **Confirmed by the user (2026-12-21): only the last counted practice of each lesson is kept.** A new one replaces it. There is no longer history and no history screen.

## Where it lives in the app

**Approved by the user from drawings (2026-12-21).** The picture is `lessons.png` / `lessons.html` in the session notes folder (`coach-mock/`): six phones through one throttle-control lesson.

1. **A book icon on the live screen's top bar**, left of the coach's speaker and the clock, opens the lessons. It is the only way in; the coach's sheet has no Lessons row. It is grey without a car, like the other icons. *(Superseded by D53: Lessons, with the book icon and its name, is the third entry of the row of actions above the big button. D48 also added a "Lesson: …" row with "Stop the lesson" to the coach's sheet.)*
2. **The lessons page.** It is one step deeper, like Drives, with a back bar reading "‹ Lessons".
   - It opens with one line on what a lesson is.
   - Each lesson then has a row with its title, one line on the skill, and when it was last practised ("Not practised yet").
   - A lesson that can't be practised now is dimmed, with the reason. Examples: warm-up while the engine is warm, or a signal not yet confirmed.
3. **A lesson's page (Learn).** From the top:
   - its title;
   - a Listen row with the spoken length;
   - the short written explanation;
   - one example from a sample drive: a thumbnail with a line, which plays that moment on the engine screen when pressed;
   - "On the drive, the coach listens for", followed by a short list;
   - one full-width button at the foot: "Practise on the next drive". *(Since D56, a chosen or practised lesson's page shows "Stop the lesson" there instead, outlined.)*
4. **Practise.** The live screen as usual. The coach's words under the sentence carry the lesson's name instead of "Coach", e.g. `Throttle control: "Smooth. Hold it there."`, with the same outlined flag on the line.
5. **Engine off.** The sleeping screen with one full-ink line: "Lesson done: throttle control. ›".
6. **Review sheet.** From the top:
   - the lesson's title, with the drive's length and a plain description;
   - a Listen row;
   - a small table of two or three measures, headed "This drive" and "Last time";
   - one sentence on what changed;
   - "Next time", followed by one suggestion;
   - at the foot, a row "The rest of the drive" that opens the coach's usual summary. *(Changed by D56: "The rest of the drive" is a heading inside the review sheet, with the summary's sections under it; there is no second sheet.)*

**Changes to the live screen itself, approved with these drawings.** They apply whether or not lessons are used:
- **The sentence sits just above the button,** anchored to it. The free space goes between the engine's numbers and the sentence, which gives the engine more room to breathe. The engine-off line ("Drive done …" / "Lesson done …") sits in the same place.
- **The engine-speed graph fades out at its top and bottom as well as its left edge.** The line itself is kept inside the unfaded band, so it is never greyed, even at idle: in the drawing, about 28 px of fade at each edge, with the line's range inset to clear it. The red under the line fades at the bottom. The red pen, its dot and the flags stay sharp. The website (`website/page.html`) should change the same way, since it is the reference.

## How a lesson fits with the coach (Claude's calls)

- Choosing a lesson turns the coach on for that drive. For that drive the lesson's own speaking schedule replaces the level (Silent, Rare or Often). The user's level comes back on the next drive.
- The lesson can be stopped from the coach's sheet at any time. Nothing needs touching while driving. *(D56 adds "Stop the lesson" on the lesson's own page; D58 will leave one Stop, in Coach.)*
- **At engine off nothing speaks by itself and nothing pops up**, as with the coach. The line reads "Lesson done: throttle control. ›". It opens the review first, with the coach's usual summary below it. *(Built as one sheet by D56.)*
- A practice counts only if the drive passed the coach's 3-minute minimum and gave enough chances for the skill. Otherwise the review says so, and no record is kept.
- Phonon runs on the phone fast enough for lessons too (the coach spec's speed test, passed 2026-12-21), so the Learn audio, the practise phrases and the review are all spoken as they are needed.

## Approaches considered

- **A. Chosen: lessons as a layer on the coach.** They use the coach's rules, measures, speaking limits, voice and summary sheet. A lesson only changes what the coach says, how often, and what the review compares. It adds little new and keeps one voice and one set of rules.
- **B. A separate lessons engine with its own detectors.** Rejected. It would duplicate the coach's rules and could disagree with them.
- **C. Lessons only inside the app, from drives already recorded, with nothing on the road.** Rejected by the user: practise happens on a drive.

## Left to the builder

- Exact measures and thresholds within the table, tuned on the recorded drives. State any changes.
- The learn texts. They must be checked by the user before being shipped, as an expert reader.
- The file format for lessons.
- How the example moments are chosen from the samples.
- How the review sentences are built from templates.

## Before building

1. The coach is built first. Lessons depend on it.
2. (Done: Phonon 31M runs on the phone, about 6–7× real time; see the coach spec's voice section.)
3. (Done: the lesson screens were approved from drawings on 2026-12-21.)
4. A D-entry and TIMELINE line (this session may not edit those files). *(Done: D48.)*
