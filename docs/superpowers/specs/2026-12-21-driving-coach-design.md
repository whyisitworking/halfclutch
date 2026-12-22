# Driving coach: design

Date: 2026-12-21. Status: direction and look approved by the user in conversation (2026-12-21). Not built. Recorded as D47. *(Out of date: see below.)*

**Status (2026-12-22):** built (D47) and merged into `cardiag-app` on 2026-12-21; not yet tried on a drive. Notes in *italics* after a sentence mark what changed; the original text is kept.
- **Built:** the ten rules in `coach-rules.json`, the detectors, the speaking policy, Phonon 31M with the Imogen voice, the coach sheet, the words under the sentence, the engine-off line, the summary sheet and picture-in-picture.
- **Changed since:** D53 moved the speaker icon into the row of actions as "Coach"; D56 keeps each drive's summary in the drive's folder and shows it in History; D48 added lessons on top of the coach.
- **Decided, not built:** D58 replaces the switch and three levels with Off / Watch only / Speak (Rare or Often), with a lesson as the coach's focus. D59 removes the sample drive.
- **Not done:** the parked pedal test (clutch and brake are still "likely"); the highlight video (a non-goal here).

Picture approved: `live-coach.png` / `live-coach.html` in the session notes folder (`side-session-notes/local_93f9fbb6-…/coach-mock/`), five phones: before you drive, turning it on, while driving, engine off, the summary.

## Intent

Cardiag already hears enough to judge how the car is being driven, everything except the road. The coach uses it: while you drive it notices habits that cost the car or fuel, says a few of them aloud at safe moments, and after the drive tells you briefly what went well and what to improve.

It is for the user first, who is a very experienced driver and wants to test the teacher and give it feedback. Learners and other drivers come later.

## Goals

- Live coaching while you drive, on the live screen. Past drives are not touched.
- Ten fixed rules, each with its reason. This engine's own figures can sharpen the thresholds later.
- Rules are data, so more can be added.
- A voice with three levels: Silent, Rare and Often.
- A short summary after the drive: what went well, then what to improve, with reasons.

## Non-goals (this version)

- A highlight video of the drive. Future work.
- Judging the road, traffic, distance to other cars or anything outside the car.
- Showing the coach in past drives, the sample drive or the Drives list. *(Superseded by D56: History shows each recorded drive's coach line, and a replayed drive opens its summary. The coach still does not run on past drives.)*
- Speaking freely made sentences. Every sentence is written by us; the model only voices it.
- Gear numbers. They are unknown; ratio clusters near 28, 40 and 58–79 rpm per km/h are seen.

## Anti-goals (it fails if it does these, even if it works)

- Scores, grades, streaks, badges or percentages of "good driving".
- Pretending to see the road. Every phrase is about the car and the pedals, never about traffic.
- Guilt or nagging. Rare says each thing at most once a drive.
- Needing a look or a touch while driving.
- Speaking at a busy moment: braking, cornering, changing gear, pulling hard, or while the driver is speaking after a long press on Mark moment.
- Stating a guess as fact. A rule needs its signals in the profile ("likely" is enough).

## Constraints

- **Read-only (D2).** The coach only listens to the broadcast. No new requests to the car.
- **Offline, no internet permission.** The voice model and the voice ship inside the app.
- **Only the car it knows (D40).** With an unknown car the coach can't run. Its icon is grey and its sheet says why.
- **The look is the website's** (`website/page.html`, D37), calm and warm off-white. The approved picture is the reference. Any other visible change needs the user's approval first.
- **`samples/` is never edited.** The rules are tested by reading the samples.
- **Never print the car's VIN.**

## Signals it uses

| Signal | Where | How sure |
|---|---|---|
| Engine speed | 316, bytes 2–3, little-endian, /4 | confirmed |
| Road speed | 316 byte 6 | likely |
| Engine effort | 316 byte 1 × 0.390625 | likely |
| Accelerator | 329 byte 6 × 0.3906 | likely |
| Coolant | 329 byte 1 × 0.75 − 48 | likely |
| **Clutch down** | 329 byte 3, bit 7 | likely, **new**, not in `verna.json` *(now in `verna.json`, as likely)* |
| **Brake on** | 329 byte 4, bit 1 (bit 0 is its opposite) | likely, **new**, not in `verna.json` *(now in `verna.json`, as likely)* |
| Phone motion | accelerometer, gyroscope (`motion.csv`) | depends on how the phone is held |

The clutch and brake bits came from comparing five drives (76 minutes; details in `driving-coach-signal-findings.md` in the notes folder). Both are in `verna.json` as "likely", and the coach uses them as they are. A parked test (press each pedal a few times while recording) will confirm them when convenient; it blocks nothing.

## The ten rules

S = may be spoken while driving. After = never spoken at the moment; it goes to the summary, and in Often it may be said at the next standstill.

| # | Rule | When it counts (first figures) | Reason given | Kind |
|---|---|---|---|---|
| 1 | Clutch held down while waiting | standing still with the clutch down for 5 s or more | wears the clutch's release bearing; neutral and foot off saves it | S |
| 2 | Riding the clutch | clutch down for more than 3 s while moving, when not about to stop (rule 6 covers that) | less control, no engine braking | S |
| 3 | Slipping the clutch with power | clutch and accelerator together for more than 2 s, not counting pulling away from standstill | wears the clutch plate | S |
| 4 | Straining at low revs | under 1,200 rpm with high effort | strains the engine and drivetrain | S |
| 5 | Revving a cold engine | above 2,500 rpm with coolant under 70 °C | the oil is not warm yet | S |
| 6 | Clutch in early before a stop | clutch down while slowing to a stop above about 20 km/h | loses engine braking and the fuel cut-off | After |
| 7 | Accelerating, then braking | brake within 1.5 s of letting go of the accelerator | wastes fuel and brakes | After |
| 8 | Hard braking | slowing by more than about 3 m/s² (from road speed) | wear and comfort | After |
| 9 | Rough gear change | a jolt, or revs that don't match the road speed when the clutch comes up | wear on the gearbox and mounts | After |
| 10 | Long idling | standing with the engine on for more than 60 s | fuel | After |

What the recordings so far show: standing with the clutch down was 45 % of standing time; the brake followed the accelerator within 1.5 s 57 of 159 times; the median upshift was at 1,901 rpm; there was almost no straining. So rules 1 and 7 will say the most, and the user's driving gives the "went well" side real material.

**Rules are data.** Each rule has an entry in a rules file: id, name, reason, kind, the signals it needs, its thresholds, its phrases (as text) and its summary wording. The detection itself is a named piece of code the entry points to, because "not about to stop" or "not a pull-away" can't be written as a simple threshold. A new rule is a new entry, plus new code only if its shape is new. Thresholds can later be overridden per car (this engine's figures) without changing the rule.

A rule whose signals are missing from the profile is off. Rules can be run over recorded drives in tests, so a new rule can be tried on the existing drives before it speaks.

## The voice

**Changed by the user (2026-12-21): Phonon 31M runs on the phone and speaks everything, instead of recorded phrases.** Lessons (learn, practise, review: a later design) will need far more speech than a set of recordings can hold. One engine for the coach and the lessons means one voice throughout.

What is known:
- The model file is about 98 MB as stored, more than the 64.5 MB said earlier. Each voice is about 250 KB. The model (phonon-31m-en) is Apache 2.0.
- The engine is Gradium's Rust runtime (`xn-ptts`, MIT or Apache-2.0). It needs no PyTorch. For Android it builds as `libptts_ffi.so`, with a Kotlin wrapper (`PhononTTS.kt`, through JNA), using `android/build.sh` and the NDK. It is arm64 only, with no 32-bit build.
- **Speed test on the user's phone, passed (2026-12-21).** OnePlus CPH2649, Snapdragon 8 Elite, idle and on a cable. Gradium's own `bench` program, built for Android, spoke one 4.5 s coach sentence five times after a warm-up:

  | Setup | Speech starts after | Whole sentence ready | Speed |
  |---|---|---|---|
  | 2 threads | 67 ms | 716 ms | 6.3× real time |
  | 4 threads | 47 ms | 675 ms | 6.6× |
  | 4 threads, 8-bit weights | 37 ms | 586 ms | 7.6× |

  Loading the model takes about 0.2 s, once. So every phrase is made when it is needed; no clips are made in advance. Two threads are enough and leave the other cores to the app.

- **The voice is Imogen (the user's, 2026-12-21, "for now"; others may be tried later).** British English, female, from Gradium's `phonon-voices` catalog (`voices/gDT1nz7Ie36ZhL-C.safetensors`). The catalog is Apache 2.0, like the model. The voice is a setting in the rules data, not fixed in code, so changing it later is one line.

What is not known:
- Whether it stays as fast with the phone hot after a long drive, and what it costs in battery.
- How it sounds through the car's speakers.
- Speed on older phones (the build needs ARMv8.2, about every phone since 2019).

**No numbers in phrases spoken while driving** (see Decisions), so a phrase can never say a wrong figure while it can't be checked. Example: "Next long stop, try neutral."

*Dropped after the speed test:* about 35 phrases recorded on the Mac (15 for the spoken rules, 10 for the "after" rules, 10 praise). The phone is fast enough that they are not needed.

Levels (the switch is separate from the level): *(D58 decides to replace the switch and levels with Off / Watch only / Speak; not built.)*

| Level | What it does |
|---|---|
| **Silent** | Nothing is spoken. It still watches and gives the summary. |
| **Rare** (default) | Only the five S rules. Each at most once per drive, and at most one phrase in any 10 minutes. |
| **Often** | S rules may repeat, at least 2 minutes apart. After rules may be said at the next standstill. Praise is said once when a habit that was spoken about stops for the rest of the drive. |

At every level it speaks only after the car has been steady for about 3 s, and never while braking, cornering, with the clutch down, with high effort, or while the microphone is listening after a long press on Mark moment (D38). If a phrase can't be said within about 30 s of the moment, it is dropped, not saved for later. Music from the phone is lowered, not paused, while it speaks. The phrase is played as navigation-style speech so it plays through the car's speakers when the phone is connected to them.

If cornering can't be told (no motion reading), it counts as not cornering.

## The screens (as approved)

1. **Top bar.** A speaker icon sits left of the clock (and right of the lessons book icon, see the lessons spec). *(Superseded by D53: the top bar holds only the status; Coach is the last entry of the row of actions above the big button, with the same icon states.)* Crossed out means the coach is off. A plain speaker means on and Silent. A speaker with waves means on and it may speak. The waves turn red while it speaks. The icon is grey when not connected, like the clock (D41).
2. **Sheet.** Pressing the icon opens a bottom sheet:
   - the Coach switch;
   - "Voice while driving": Silent, Rare, Often, with one line describing the chosen level;
   - "It may speak about", the five S rules;
   - a foot line saying the other five wait for the summary.

   The switch and the level are remembered between drives. The coach is off until the user turns it on.
3. **While driving.** When it speaks, the words also appear under the sentence: `Coach: "Next long stop, try neutral."` An outlined app flag carrying the same words marks the moment on the engine line, like "Fully warm" (D41). The flag appears only when something was spoken.
4. **Engine off.** The screen goes to sleep as today, but one line stays in full ink: "Drive done: two things went well, one to improve. ›". Nothing pops up.
5. **The summary.** Pressing that line opens a sheet with:
   - "How the drive went", its length and a plain description, e.g. "40 minutes, mostly slow traffic";
   - **Went well**: up to two items, each a title and one line of evidence;
   - **To improve**: up to two items, each a title, what happened, the reason, and whether it was said aloud and when;
   - the foot line "Here until your next drive."

The coach works whenever the known car is connected, whether or not a drive is being recorded.

**With another app in front (the user's direction: picture in picture).** When the user leaves Cardiag while the known car is connected, it shrinks by itself into a small floating window over the other app, such as maps. The screen stays alive in that window, so the adapter stays open and the coach keeps watching and speaking, with no extra background service. Closing the window stops the coach until Cardiag is opened again. Recording keeps its own service as today. **The window (chosen by the user from drawings, 2026-12-21, version B; picture `pip.png` in the notes folder):**
- About 16:9, on paper.
- The main screen's engine line, shrunk: engine speed is the line, and the red under it is effort, fading out to the left, with the red pen and dot for now.
- Two numbers along the top: rpm and "% effort".
- The coach's speaker icon on the right.
- When the coach speaks, an outlined flag without words marks the moment, and the speaker icon's waves turn red.
- No engine drawing, top bar or button.
- Touched once, Android shows its own controls: full size, close, and one action of ours, Mark moment (a short press's mark, with no words).

## Decisions

**The user's:**
- Live coaching, on the live screen, separate from past drives.
- An on/off switch.
- Three voice levels.
- Fixed rules with reasons, then this engine's figures.
- Rules that can be added to.
- A summary of what went well and what to improve.
- A highlight video later.
- The voice: first recorded phrases were chosen. Then, after lessons were agreed, Phonon 31M on the phone speaking everything. The speed test on the phone passed on 2026-12-21.
- The five-phone picture, approved 2026-12-21.

**Claude's calls (correct any):**
- The levels are named Silent, Rare and Often. The user's draft names were Quiet, Gentle and Coach, renamed so that no level shares the switch's name.
- Rare is the default level. The switch starts off.
- No numbers in phrases spoken while driving. Numbers may be spoken while parked, e.g. in a lesson's review.
- Which five rules may be spoken: the ones that harm the car right then and can be acted on at once. The other five often have a traffic reason the coach can't see.
- The summary is kept, separately from drives, only until the next drive starts, so it survives closing the app. It is not added to the drive's files, and a recorded drive gets no coach flags. *(Changed by D56: a recorded drive also keeps its summary and lesson review in `coach.json` in its folder.)*
- A summary needs at least 3 minutes of engine running. Shorter drives get none.
- The coach does not run on the sample drive or on past drives. *(D59 removes the sample drive; not built.)*
- An item goes under "went well" when its rule had enough chances in the drive (for example at least five stops, or at least ten upshifts) and the habit did not happen, or upshifts fell in an easy rev band. "To improve" lists the rules with the most occurrences. At most two of each. No counts are compared between drives.
- The words under the sentence stay about 15 s. They take the place of the second line's instruction (D39) for that time, and the instruction comes back after.
- **The bar for a rule to be on:** every signal it needs is at least "likely" in the profile. **Changed by the user (2026-12-21):** no confirmation gate and no extra safety rails while building; they add complexity. Checks are added later only if a problem shows up on the road.
- **One coach drive:**
  - It starts when the known car's engine is turning.
  - It ends when the car's messages stop for more than 2 s (key off) or the adapter is unplugged.
  - A stall doesn't end it, because the bus stays awake.
  - The per-drive limits, the 3-minute minimum and the summary's replacement all follow this boundary.
- **States not in the picture:**
  - On the sample drive and on replay, there is no speaker icon.
  - A drive under 3 minutes gets no engine-off line.
  - A section with nothing in it is left out; if both are empty, the line reads "Drive done: nothing to say this time."
  - With an unknown car, the icon is grey and the sheet shows only the line "The coach needs a car Cardiag can read."
  - The engine-off line and the grey "Not connected" bar appear together, as drawn.
- **Recordings:** tests read `samples/`, which stays untouched. New drives (a cold start, the parked pedal test) may be added to it as new folders. Drives in `captures/` may be used for tuning, but not committed.
- Rule ids are stable, because per-car overrides refer to them.
- **Praise (Often only)** is said at a standstill once the spoken habit has had at least three more chances without happening. The 30 s limit doesn't apply to it.

## Approaches considered

- **A. Chosen.** The rules are a data file plus named detector code in `:core` (plain Kotlin, tested by reading real drives). There is a small speaking policy beside it for the levels and quiet moments. The voice runs in `:app`, and the icon and sheets live in `:ui`. It fits the app's split (`:core` knows the car, `:ui` draws, `:app` does Android). The rules can be tested on `samples/` without a phone.
- **B. Rules written entirely as data in a small expression language.** Rejected. Rules 2, 3, 6 and 9 need context ("about to stop", "pulling away") that the language would have to grow to express. It would be a second thing to build and test, for no gain to the user.
- **C. An on-device voice model (Phonon 31M).** First rejected because the coach alone needs few phrases. Then chosen by the user, because lessons need far more speech. The model stores about 98 MB, and the 4.5M model is non-commercial. Sentences are still written by us, never freely made, so a wrong number can come only from a wrong measurement.
- (The coach running only on recorded drives was briefly misread and is rejected: the user wants coaching live.)

## Left to the builder

- Exact detector logic within the thresholds above, including how "steady", "cornering" and "about to stop" are told. These are first figures; tune them on the recorded drives and state the changes.
- The rules file format and where it lives, and how per-car overrides attach to the profile.
- Phrase wordings within the rules above.
- The thread count (2 measured as enough) and whether to use the 8-bit weights.
- Audio focus and output details.
- The motion axes from a phone in an unknown position: use gravity to find "forward".
- How the summary describes the drive ("mostly slow traffic") from speed alone.

## Before building

1. When convenient (it blocks nothing), confirm the clutch and brake bits in a parked test, with the phone alone (the user can't take the Mac to the car). Ignition on, engine off, the app connected: press Record. Then, about 5 s apart: press the button to mark, press and release the clutch three times; mark, press and release the brake three times; mark, press both together once. Stop and share the drive. On the Mac, the bits must change with the pedals, in step with the marks, and nothing else in 329 bytes 3 and 4 may follow them. Then add them to `verna.json`, `signals.json` and the docs. *(Not done as of 2026-12-22: the bits are in `verna.json` as "likely"; the test is item 6 of the review's milestone M2.)*
2. (Done: D47 and the TIMELINE, 2026-12-21.)
