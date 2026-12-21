# Driving Coach Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A live coach in the Cardiag app. It watches the Verna's broadcast and the phone's motion, says a few things aloud at safe moments in the Imogen voice through Phonon 31M on the phone, and gives a short summary after the drive. Picture-in-picture keeps it going over maps.

**Architecture:**
- Everything that judges driving is in a new `:core` package, `dev.cardiag.coach`. It turns messages into `Moment`s, runs ten detectors named in a rules file, decides when speaking is safe and allowed, and builds the summary. It is plain Kotlin, tested on `samples/`.
- `:app` does the voice: Phonon's C library through Gradium's Kotlin wrapper, plus audio focus, settings and picture-in-picture.
- `:ui` draws the speaker icon, the two sheets, the words line, the coach flag, the engine-off line and the picture-in-picture window.

**Tech Stack:**
- Kotlin with kotlinx.serialization and coroutines (`:core`); Jetpack Compose (`:ui`).
- Android: AudioTrack, AudioFocus, PictureInPictureParams.
- Phonon: `xn-ptts` at commit `18b05be638aeee7b1bcedc3a0db263a91276cdd8`, giving `libptts_ffi.so`, `PhononTTS.kt` and JNA 5.17.0.
- Python 3 standard library for the pedal check in `tools/`.

**Spec:** [docs/superpowers/specs/2026-12-21-driving-coach-design.md](../specs/2026-12-21-driving-coach-design.md) (D47). Speed test details: `phonon-on-phone.md` in the session notes folder. Lessons (D48) are a later plan; this one leaves room for them but builds none of it.

## Global Constraints

- **Read-only (D2):** the coach only listens. No request to the car is added.
- **No internet permission.** The model and the voice ship inside the APK.
- **No numbers in phrases spoken while driving.** A test fails on any digit or number word in a spoken phrase.
- **No scores, grades, streaks, badges or "good driving" percentages anywhere.**
- **Nothing needs a look or a touch while driving.** Nothing pops up by itself.
- **Never show a guess as a fact.** A rule whose signals aren't trusted stays off. A rule that needs `clutch_down` or `brake_on` is on only when both are `confirmed` in the profile, and speaking needs both too.
- **`samples/` is never edited.** Tests read it at `../../samples/drives/<id>/` from the `core` module's folder.
- **Never print the car's VIN.**
- **The look is `website/page.html` and the approved pictures** (`live-coach.png`, `pip.png`, in the notes folder's `coach-mock/`). Any visible change beyond them needs the user's approval first.
- **Module rules:** `:core` sees no Android, and `:ui` sees no USB or services. The test that no code names a car id outside the profile (D40) must keep passing.
- **Other sessions work in this folder** (scan and asking, the live-screen rework), touching `Recorder.kt`, `LiveScreen.kt`, `LiveText.kt` and `MainActivity.kt`. Pull before each task that touches them, keep edits to them small, and commit only your own files.
- **Keep the docs current:** after each task that changes behaviour, a TIMELINE line with an absolute date; README tables when packages change.
- Build: `./gradlew :app:assembleDebug`. Test: `./gradlew test`, all from `cardiag-app/`.

## Review Focus

1. **The phone lying at an angle, or no motion reading at all.** Cornering can't be told, so the coach stays quiet; it never speaks while unsure. Tests in Task 6 (`notWhenTurningUnknown`) and Task 7 (the samples).
2. **The cable pulled mid-drive, then plugged back within 2 s.** It must be the same drive: no summary, and the limits are not reset. Pulled for longer, it ends the drive, with a summary only after 3 minutes or more. Test in Task 7.
3. **A long drive with one habit all the way (clutch down at every stop).** Rare says it once. Often says it at most every 2 minutes, and never more than one phrase in 60 s. Test in Task 6.
4. **An unknown car, or the Verna profile with the pedal bits still "likely".** No pedal rules run and nothing is spoken; the summary holds only the other rules. Test in Task 8.
5. **The voice failing to load (a missing model, a 32-bit phone).** The coach keeps watching and summarising; its sheet says "The voice could not start." Nothing crashes. Tested in Task 8 (step 7) and Task 9 (the sheet's line).

---

## Phase 0: before building

### Task 1: The pedal check from a shared drive

The user records the parked pedal test with the phone alone (spec, "Before building"). This script tells from the shared zip whether the bits are right.

**Files:**
- Create: `tools/pedals.py`
- Test: `tools/test_pedals.py`

**Interfaces:**
- Produces: `python3 tools/pedals.py <drive.zip>`. It prints, for each mark in `marks.jsonl`, each change of 329 byte 3 bit 7 and of 329 byte 4 bits 0 and 1 between that mark and the next, with times relative to the mark. Then it prints a verdict line: `clutch_down: confirmed` or `clutch_down: NOT confirmed (<why>)`, and the same for `brake_on`. Last, any other bit of bytes 3 and 4 that changed in step with them.
- Rules for "confirmed":
  - in the clutch window, bit 3.7 goes 0→1→0 exactly 3 times and brake bit 4.1 never changes;
  - in the brake window, 4.1 goes 0→1→0 exactly 3 times, 4.0 is always its opposite, and 3.7 never changes;
  - in the both window, each goes up once.

- [ ] **Step 1: Write the failing tests.** `test_pedals.py` builds a zip in a temporary folder with a synthetic `raw.log` (lines `<ms> t329800<b0>..<b7>`) and `marks.jsonl` (`{"tMs": …}`), using the format `DriveStore.export` writes. Tests: `test_confirms_clean_presses` (expects both verdicts `confirmed`), `test_rejects_bit_that_follows_both_pedals`, `test_reports_other_changing_bit`, and `test_missing_marks_says_so` (exit code 2, message `needs three marks`).
- [ ] **Step 2: Run them.** `cd tools && python3 -m unittest test_pedals`. Expected: they fail, with no module `pedals`.
- [ ] **Step 3: Write `pedals.py`.** Standard library only, matching `canlog.py`'s style.
- [ ] **Step 4: Run them.** Expected: 4 tests pass. Also run `python3 -m unittest test_canlog` to check nothing else broke.
- [ ] **Step 5: Commit.** `git add tools/pedals.py tools/test_pedals.py && git commit -m "tools: check the parked pedal test from a shared drive"`

When the user's test drive arrives, run the script on it.
- If both verdicts are `confirmed`: Task 2 sets the status to `confirmed`, and the bits go into DECISIONS and the TIMELINE.
- If either is not confirmed: stop and bring the output to the user (spec, "the bar for a rule").

---

## Phase 1: the coach in `:core`

### Task 2: Bits and the pedal signals in the profile

**Files:**
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/car/CarProfile.kt` (`Broadcast`, `Decoder`, new decoders, `status`)
- Modify: `cardiag-app/core/src/main/resources/verna.json` (two signals)
- Test: `cardiag-app/core/src/test/java/dev/cardiag/car/CarProfileTest.kt`

**Interfaces:**
- Produces:
  - `Broadcast.bit: Int? = null`. When it is set, `Decoder.read` returns `1f` or `0f` from that bit of byte `start`, and `length` must be 1.
  - `CarProfile.pedal: Decoder?` (percent).
  - `CarProfile.clutch: Decoder?` (1 = down).
  - `CarProfile.brake: Decoder?` (1 = on).
  - `CarProfile.confirmed(key: String): Boolean`.
  - `CarProfile.trusted(key: String): Boolean`, true for confirmed or likely.
- verna.json:
  - `clutch_down`: id 329, start 3, length 1, bit 7, status `likely`, with a note giving how it was found.
  - `brake_on`: id 329, start 4, length 1, bit 1, status `likely`, with a note that bit 0 is its opposite.
  - Both stay `likely` until Task 1's check passes on a real test drive.

- [ ] **Step 1: Write the failing tests.**
  - `readsABit`: profile text with `"bit": 7` on 329; data with byte 3 `0x80` reads `1f`, and `0x7F` reads `0f`.
  - `pedalBitsAreLikelyUntilTested`: `CarProfile.verna().trusted("clutch_down")` is true, and `confirmed("clutch_down")` is false.
  - `aBitNeedsLengthOne`: loading `"bit": 3, "length": 2` throws `IllegalArgumentException`.
- [ ] **Step 2: Run them.** `./gradlew :core:test --tests '*CarProfileTest*'`. Expected: they fail.
- [ ] **Step 3: Add `bit`, the decoders, `confirmed` and `trusted`, and the two signals.**
- [ ] **Step 4: Run the tests.** `./gradlew :core:test`. Expected: all pass, including `CarCheckTest` and the car-id test.
- [ ] **Step 5: Commit.** `feat(core): bit signals; clutch and brake in the Verna profile, likely`

### Task 3: Moments, from messages and motion

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Moment.kt`
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/MomentMaker.kt`
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Motion.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/MomentMakerTest.kt`, `MotionTest.kt`
- Test helper: `cardiag-app/core/src/test/java/dev/cardiag/coach/SampleDrive.kt`

**Interfaces:**
- Produces:
  - `data class Moment(val tMs: Long, val rpm: Float?, val kmh: Float?, val effort: Float?, val pedal: Float?, val coolant: Float?, val clutch: Boolean?, val brake: Boolean?, val turning: Boolean?, val jolt: Float?)`. Null means not known. `effort` is 0..1 (use `live.effort`). `jolt` is in m/s², excluding gravity.
  - `class MomentMaker(profile: CarProfile, motion: Motion, out: (Moment) -> Unit) : BoardListener`. It keeps the newest value of each signal and emits one `Moment` per engine-speed message (id from `profile.engineSpeed`). It reads nothing until `CarCheck` knows the car, the same rule as `LiveStats`. A value older than 1,000 ms becomes null.
  - `class Motion { fun hear(tMs: Long, ax: Float, ay: Float, az: Float, gx: Float, gy: Float, gz: Float); fun turning(tMs: Long): Boolean?; fun jolt(tMs: Long): Float? }`.
    - Gravity is the low-pass of acceleration (α = 0.02 a reading).
    - Yaw rate is gyro · unit gravity, and `turning` is |yaw| > 0.15 rad/s.
    - `jolt` is |a − gravity|.
    - Both return null if there has been no reading for 500 ms, or for the first 2 s while gravity settles.
  - Test helper: `object SampleDrive { fun ids(): List<String>; fun play(id: String, into: BoardListener, motion: Motion?, clock: (Long) -> Unit) }`. It reads `raw-0.log.gz`, sets the clock to each line's ms, and feeds `t…\r` bytes through `SlcanParser`. It interleaves `motion.csv` rows by `t_ms`.

- [ ] **Step 1: Write the failing tests.**
  - `momentPerEngineMessage`: three 316 frames give three moments, with rpm read as in `CarProfileTest`.
  - `clutchFrom329`: the moment after a 329 frame with byte 3 `0x80` has `clutch == true`.
  - `staleBecomesNull`: no 329 for 1,200 ms gives `pedal == null`.
  - `unknownCarGivesNothing`.
  - Motion: `flatStillPhoneIsNotTurning` (az = 9.81, g = 0) gives false; `yawAboutGravityIsTurning` (phone on its side, gravity along x, gx = 0.3) gives true; `noReadingsMeansUnknown` gives null.
  - `samplesPlay`: every sample drive gives at least 10,000 moments and no exception.
- [ ] **Step 2: Run them.** `./gradlew :core:test --tests '*coach*'`. Expected: they fail.
- [ ] **Step 3: Write `Moment`, `MomentMaker`, `Motion` and `SampleDrive`.**
- [ ] **Step 4: Run them.** Expected: they pass.
- [ ] **Step 5: Commit.** `feat(core): coach moments from the car and the phone's motion`

### Task 4: The rules file

**Files:**
- Create: `cardiag-app/core/src/main/resources/coach-rules.json`
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/RuleBook.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/RuleBookTest.kt`

**Interfaces:**
- Produces:
  - `enum class Kind { SPOKEN, AFTER }`
  - `@Serializable data class Rule(val id: String, val name: String, val reason: String, val kind: Kind, val needs: List<String>, val limits: Map<String, Float>, val phrases: List<String> = emptyList(), val praise: List<String> = emptyList(), val title: String, val improve: String, val well: String, val minChances: Int)`
    - `improve` and `well` are on-screen templates with `{n}` (times it happened) and `{chances}`.
  - `class RuleBook(val voice: String, val voiceFile: String, val rules: List<Rule>)` with:
    - `fun active(profile: CarProfile): List<Rule>`. A rule is active when all its `needs` are trusted, and also, if it needs `clutch_down` or `brake_on`, both are confirmed.
    - `fun canSpeak(profile: CarProfile): Boolean`, true when both pedal bits are confirmed.
    - `companion fun load(): RuleBook` from the resource.
- File contents:
  - `"voice": "Imogen"`, with `"voiceFile": "gDT1nz7Ie36ZhL-C.safetensors"`.
  - Ten rules with the stable ids below, in this order.
  - The spec's reasons, word for word.
  - Two to three phrases per SPOKEN rule and two praise phrases.
  - For AFTER rules, one or two phrases said at a standstill in Often.
  - Wording is the builder's within the spec, and the user reads it before the coach first speaks.

| id | kind | needs | limits (first figures) | minChances |
|---|---|---|---|---|
| `clutch-waiting` | SPOKEN | engine_speed, road_speed, clutch_down | `holdS` 5 | 5 stops |
| `riding-clutch` | SPOKEN | road_speed, clutch_down | `holdS` 3, `movingKmh` 5, `stopWithinS` 8 | 10 presses |
| `slipping-clutch` | SPOKEN | clutch_down, pedal, road_speed | `holdS` 2, `pedalPct` 10, `pullAwayS` 5 | 10 presses |
| `straining` | SPOKEN | engine_speed, engine_torque, road_speed | `belowRpm` 1200, `effort` 0.7, `holdS` 1 | 10 |
| `cold-revs` | SPOKEN | engine_speed, coolant | `aboveRpm` 2500, `belowC` 70, `holdS` 1 | 3 |
| `early-clutch` | AFTER | road_speed, clutch_down | `aboveKmh` 20, `stopWithinS` 10 | 5 stops |
| `accel-then-brake` | AFTER | pedal, brake_on | `withinS` 1.5, `pedalPct` 5 | 10 brakings |
| `hard-braking` | AFTER | road_speed | `decelMs2` 3, `overS` 1 | 10 brakings |
| `rough-shift` | AFTER | engine_speed, road_speed, clutch_down | `rpmJump` 300, `withinS` 0.5, `jolt` 2.5, `easyLowRpm` 1600, `easyHighRpm` 2500 | 10 upshifts |
| `long-idle` | AFTER | engine_speed, road_speed | `idleS` 60 | 3 stops of 20 s or more |

- [ ] **Step 1: Write the failing tests.**
  - `tenRulesInOrder`: the ids are exactly the list above.
  - `fiveSpoken`.
  - `voiceIsImogen`.
  - `noNumbersInSpokenPhrases`: no phrase or praise matches `\d` or a number word from zero to twenty, hundred or thousand.
  - `phrasesAreShort`: 12 words or fewer.
  - `pedalRulesOffUntilConfirmed`: `verna()` has `clutch-waiting` inactive and `straining` active, and `canSpeak` is false. With a test profile whose two pedal statuses are replaced by `confirmed` (`CarProfile.load(text.replace(…))`), all ten are active.
  - `unknownSignalTurnsARuleOff`.
- [ ] **Step 2: Run them.** Expected: they fail.
- [ ] **Step 3: Write `RuleBook` and the JSON.**
- [ ] **Step 4: Run them.** Expected: they pass.
- [ ] **Step 5: Commit.** `feat(core): the coach's ten rules as data`

### Task 5: The detectors

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Detector.kt` (the interface, `Recent`, the registry)
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/ClutchDetectors.kt` (clutch-waiting, riding-clutch, slipping-clutch, early-clutch)
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/EngineDetectors.kt` (straining, cold-revs, long-idle)
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/DrivingDetectors.kt` (accel-then-brake, hard-braking, rough-shift)
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/DetectorsTest.kt`, `DetectorsOnSamplesTest.kt`

**Interfaces:**
- Consumes: `Moment`, `Rule.limits`.
- Produces:
  - `data class Finding(val ruleId: String, val tMs: Long)`
  - `abstract class Detector(val rule: Rule)` with:
    - `abstract fun step(m: Moment, recent: Recent): Finding?`
    - `var chances: Int` (protected set)
    - `var found: Int` (protected set)
    - `open val evidence: Map<String, Float>`, used by rough-shift for `medianUpshiftRpm`.
  - `class Recent(spanMs: Long = 10_000)`, a ring of past moments with `add(m)`, `at(tMs): Moment?`, `minKmh(sinceMs)`, `maxKmh(sinceMs)`, `standingSinceMs: Long?` (speed under 1 km/h).
  - `fun detectorFor(rule: Rule): Detector`, a `when` on `rule.id`. An unknown id throws, so a rule entry with no code fails loudly in tests.
- Decisions the tests pin down:
  - "Standing" means under 1 km/h. "Stop" means standing for 2 s or more after moving over 5 km/h.
  - riding-clutch can't decide until the clutch comes up or `stopWithinS` passes. If speed fell under 3 km/h meanwhile, it is not riding (early-clutch's territory). Otherwise, a hold over `holdS` is a finding at the moment of release.
  - slipping-clutch doesn't count within `pullAwayS` of leaving a standstill.
  - An upshift is a clutch press while speed is rising (over the last 2 s) and over 10 km/h. rough-shift counts a finding when, within `withinS` after the clutch comes up, rpm jumps by more than `rpmJump` or `jolt` exceeds its limit. With no motion it checks rpm only.
  - hard-braking measures deceleration from `kmh` over `overS`, as m/s².
  - Every detector returns null while any signal it needs is null, and counts no chance then.

- [ ] **Step 1: Write the failing tests.** One synthetic-moment test per rule, written as a small list of moments with `moments(…)` helpers. Each checks the finding at the exact ms, the chance count, and one near-miss that must not count:
  - clutch-waiting: 4.9 s vs 5.1 s;
  - riding-clutch: a hold followed by a stop is not riding;
  - slipping-clutch: a pull-away doesn't count;
  - straining: 1,250 rpm doesn't count;
  - cold-revs: 71 °C doesn't count;
  - early-clutch: clutch down at 19 km/h doesn't count;
  - accel-then-brake: braking 1.6 s after lifting doesn't count;
  - hard-braking: 2.9 m/s² doesn't count;
  - rough-shift: without motion, an rpm jump of 350 counts;
  - long-idle: 59 s doesn't count.
  Add `nullSignalCountsNothing` and `unknownRuleThrows`.
- [ ] **Step 2: Run them.** Expected: they fail.
- [ ] **Step 3: Write the detectors.**
- [ ] **Step 4: Run them.** Expected: they pass.
- [ ] **Step 5: Write `DetectorsOnSamplesTest`.** Play each sample drive through `MomentMaker` into all ten detectors (pedal rules forced on with the test profile) and print a table of found/chances per rule per drive to the test output. Assert:
  - `straining.found` is at most 3 per drive (the recordings showed almost none);
  - `accel-then-brake.chances` is at least 10 over the three drives;
  - `clutch-waiting.chances` is at least 5 over the three drives.
  Paste the table into the task's commit message: it is the first tuning evidence.
- [ ] **Step 6: Run all core tests.** `./gradlew :core:test`. Expected: they pass.
- [ ] **Step 7: Commit.** `feat(core): the ten coach detectors, tried on the sample drives`

### Task 6: Quiet moments and the speaking policy

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Speaker.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/SpeakerTest.kt`

**Interfaces:**
- Consumes: `Finding`, `Moment`, `Recent`, `Rule`.
- Produces:
  - `enum class Level { SILENT, RARE, OFTEN }`
  - `data class Utterance(val ruleId: String, val text: String, val why: Why, val findingMs: Long)` with `enum class Why { HABIT, AFTER, PRAISE }`.
  - `class Speaker(rules: List<Rule>, level: () -> Level, pick: (List<String>) -> String = { it.first() })` with:
    - `fun found(f: Finding)`
    - `fun chance(ruleId: String, happened: Boolean)`, which counts the clean chances after a spoken habit, for praise
    - `fun next(m: Moment, recent: Recent, listening: Boolean): Utterance?`, called on every moment; returns at most one
    - `fun spoken(u: Utterance, atMs: Long)`
    - `val said: List<Pair<Utterance, Long>>`
- Rules from the spec, plus Claude's figures, which the tests pin down:
  - **Quiet moment** requires all of these:
    - moving steadily for 3 s or more, meaning speed changed by 3 km/h or less, the pedal by 15 points or less, the brake was off and the clutch up throughout;
    - `turning == false` (null is not quiet);
    - effort under 0.6;
    - not listening.
  - **Standstill moment** requires: standing for 2 s or more, the clutch up or the speed 0 (praise and after-phrases are said there), the brake known, and not listening.
  - **SILENT:** never.
  - **RARE:** only HABIT for SPOKEN rules, each rule once per drive, at least 10 minutes after the previous utterance, and only at a quiet moment.
  - **OFTEN:**
    - HABIT repeats per rule at least 2 minutes apart;
    - AFTER findings are said at the next standstill moment, once per rule per drive;
    - PRAISE is said at a standstill once per spoken rule per drive, after 3 clean chances following its last HABIT;
    - any two utterances are at least 60 s apart.
  - A HABIT not said within 30 s of its finding is dropped. AFTER and PRAISE don't expire within the drive.

- [ ] **Step 1: Write the failing tests.**
  - `silentNeverSpeaks`.
  - `rareSaysOnceAndWaitsTenMinutes`.
  - `rareIgnoresAfterRules`.
  - `notWhileBraking`, `notWhileTurning`, `notWhenTurningUnknown`, `notWithClutchDown`, `notAtHighEffort`, `notWhileListening`.
  - `dropsAfterThirtySeconds`.
  - `oftenRepeatsAfterTwoMinutes`.
  - `oftenSaysAfterRuleAtStandstill`.
  - `praiseAfterThreeCleanChances`.
  - `sixtySecondsBetweenAny`.
  - `oneHabitAllDrive` (Review Focus 3): 40 minutes with a clutch-waiting finding every 90 s. RARE says 1 and OFTEN says at most 20.
- [ ] **Step 2: Run them.** Expected: they fail.
- [ ] **Step 3: Write `Speaker`.**
- [ ] **Step 4: Run them.** Expected: they pass.
- [ ] **Step 5: Commit.** `feat(core): when the coach may speak`

### Task 7: One coach drive, the summary, and the coach

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Summary.kt` (`CoachSummary`, `summarise`)
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/SummaryStore.kt`
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Coach.kt` (the facade, `CoachState`, `CoachVoice`)
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/recording/Recorder.kt` (one optional listener, see below)
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/SummaryTest.kt`, `CoachTest.kt`, `CoachOnSamplesTest.kt`

**Interfaces:**
- Consumes: Tasks 3–6.
- Produces:
  - `interface CoachVoice { fun say(text: String, done: (ok: Boolean) -> Unit); fun stop() }`. `done` is called after the sound ends (`true`) or fails (`false`); one `false` sets `voiceOk` to false for the rest of the app's life.
  - `@Serializable data class CoachSummary(val endedAtMs: Long, val minutes: Int, val description: String, val well: List<Item>, val improve: List<Item>)` with `@Serializable data class Item(val ruleId: String, val title: String, val line: String, val reason: String? = null, val saidAt: String? = null)`.
    - `fun headline(): String` returns, for example, "Drive done: two things went well, one to improve.", with counts as words and "one thing"/"two things" handled. When both lists are empty it returns "Drive done: nothing to say this time."
  - `fun summarise(rules: List<Rule>, detectors: List<Detector>, said: List<Pair<Utterance, Long>>, runningMs: Long, kmh: FloatArray, endedAtMs: Long, clock: (Long) -> String): CoachSummary?`. It returns null under 3 minutes of running. Its parts:
    - **well:** rules with `chances >= minChances` and `found == 0`, then "Easy upshifts" when rough-shift has 10 or more upshifts and `medianUpshiftRpm` within the easy band. At most 2, in rule order.
    - **improve:** the 2 rules with the most `found` (more than 0), ties broken by rule order. Each gets its reason, and `saidAt` from the speaker's log, or "Not said aloud".
    - **description:** the median moving speed under 25 km/h gives "mostly slow traffic", over 60 "mostly open road", anything else "town and open road". With minutes it reads, for example, "40 minutes, mostly slow traffic".
  - `class SummaryStore(file: File)` with `read(): CoachSummary?`, `write(s)`, `clear()`. A damaged file reads as null.
  - `data class CoachState(val on: Boolean, val level: Level, val known: Boolean?, val canSpeak: Boolean, val voiceOk: Boolean, val speaking: String?, val lastSaid: Pair<String, Long>?, val flags: List<Flag>, val summary: CoachSummary?, val driving: Boolean)`
  - `class Coach(profile: CarProfile, book: RuleBook, store: SummaryStore, voice: CoachVoice?, now: () -> Long, clock: (Long) -> String) : BoardListener` with:
    - `val state: StateFlow<CoachState>`
    - `fun settings(on: Boolean, level: Level)`
    - `fun inFront(yes: Boolean)`: when false it stops watching, as when the picture-in-picture window is closed
    - `fun motion(tMs, ax, ay, az, gx, gy, gz)`
    - `fun listening(yes: Boolean)`
    - `fun unplugged()`
    - `fun tick()`, called every 250 ms by its owner
  - **Drive boundary:**
    - It starts on the first moment with rpm of `RUNNING_RPM` or more. That clears the stored summary and resets the detectors and speaker.
    - It ends when no message has come for more than 2,000 ms (seen by `tick`) or on `unplugged()`. Then `summarise` runs and, if not null, is written to the store.
    - A stall (rpm 0 with messages still coming) doesn't end it.
  - **Flags:** each utterance said while driving adds `Flag(tMs, label = text)`. They are kept for the drive, in memory only.
  - **Speaking only happens when** `on` is true, the level is not SILENT, `canSpeak` is true, the voice is not null, `voiceOk` is true, and the coach is in front. With any of those false, it still watches and summarises (only `on` and in front are needed for that).
  - **Recorder change:** `Recorder` gets `var coach: BoardListener? = null`. `Ear.onFrame` calls `coach?.onFrame(...)` after `stats`, but only when the board is not the demo (`!isDemo`). So the coach hears every real message on the reader thread, whether or not a drive is being recorded, and never the sample drive (spec: no coach on the sample or on replays, which don't go through `Ear`). Test: `RecorderTest.coachDoesNotHearTheSample`. That is the only edit to `Recorder.kt`.

- [ ] **Step 1: Write the failing tests.**
  - Summary: `underThreeMinutesNothing`; `wellNeedsEnoughChances`; `improveTopTwo`; `headlineWords` ("two things went well, one to improve"; "one thing went well"; nothing); `descriptionBands`.
  - Store: `storeRoundTrip`; `damagedFileIsNull`.
  - Coach:
    - `driveStartsWhenEngineTurns`;
    - `stallDoesNotEnd`;
    - `silenceEndsAfterTwoSeconds`;
    - `replugWithinTwoSecondsSameDrive` (Review Focus 2);
    - `summaryWrittenAndClearedNextDrive`;
    - `notInFrontStopsWatching`;
    - `noSpeakingWhenPedalsUnconfirmed` (Review Focus 4): the Verna profile as it is, a fake voice, a drive that would trigger clutch-waiting; expect no `say`, and a summary without pedal rules;
    - `flagPerUtterance`.
  - `CoachOnSamplesTest`: play all three samples at OFTEN with the confirmed test profile and a fake voice that finishes at once. For every `say`, the moment then must satisfy the quiet or standstill rules: no brake, clutch up while moving, turning false. Any breach fails, naming the drive and ms. Each drive over 3 minutes gives a summary with no digits in any spoken text.
- [ ] **Step 2: Run them.** Expected: they fail.
- [ ] **Step 3: Write `Summary`, `SummaryStore` and `Coach`, and add the Recorder hook.**
- [ ] **Step 4: Run them.** `./gradlew :core:test`. Expected: all pass, the existing tests included.
- [ ] **Step 5: Update `cardiag-app/README.md`.** Add the `coach` package row to the `:core` table: "Judges the driving: moments from the car and the phone, ten rules from `coach-rules.json`, when it may speak, the summary". Add the coach to "How a message travels".
- [ ] **Step 6: Commit.** `feat(core): the coach: drives, speaking, the summary`

---

## Phase 2: the voice in `:app`

### Task 8: Phonon on the phone

**Files:**
- Create: `cardiag-app/tools/phonon.sh`. It clones `xn-ptts` at the pinned commit into `cardiag-app/build/phonon/` and runs its `android/build.sh` (needs cargo-ndk and `ANDROID_NDK_HOME`). It copies `jniLibs/arm64-v8a/libptts_ffi.so` to `app/src/main/jniLibs/arm64-v8a/`. It copies the model (`config.json`, `model.safetensors`, `tokenizer.json`) from the Hugging Face cache (or `hf download gradium/phonon-31m-en`) and `voices/gDT1nz7Ie36ZhL-C.safetensors` from `gradium/phonon-voices` into `app/phonon/model/`. It writes `app/phonon/SOURCE.txt` with the commit and file hashes.
- Modify: `cardiag-app/.gitignore`. Add `app/src/main/jniLibs/` and `app/phonon/`: about 115 MB of binaries stays out of git, and the script remakes it.
- Modify: `cardiag-app/app/build.gradle.kts`:
  - `assets.srcDir("phonon")`;
  - `ndk { abiFilters += listOf("arm64-v8a") }`;
  - `androidResources { noCompress += listOf("safetensors", "json") }`;
  - JNA `5.17.0@aar`;
  - the R8 keep rules from Gradium's Android guide, added to `proguard-rules.pro`.
- Modify: `cardiag-app/gradle/libs.versions.toml` (`jna = "5.17.0"`).
- Create: `cardiag-app/app/src/main/java/dev/cardiag/voice/PhononTTS.kt`, copied from `xn-ptts/android/PhononTTS.kt` at the pinned commit, with the package changed to `dev.cardiag.voice` and its MIT/Apache header kept.
- Create: `cardiag-app/app/src/main/java/dev/cardiag/voice/PhononVoice.kt`
- Test: `cardiag-app/app/src/test/java/dev/cardiag/app/AssetsTest.kt` (extend)

**Interfaces:**
- Consumes: `CoachVoice`.
- Produces `class PhononVoice(context: Context, voiceFile: String) : CoachVoice, Closeable`:
  - On first use it copies `assets/model/` to `filesDir/phonon/` if the sizes differ.
  - It sets `RAYON_NUM_THREADS=2` before the first `PhononTTS(...)`.
  - It loads on one thread of its own (`"coach voice"`) and keeps `PhononTTS` open.
  - `say` streams PCM into one `AudioTrack` with 24 kHz mono float, `USAGE_ASSISTANCE_NAVIGATION_GUIDANCE` and `CONTENT_TYPE_SPEECH`. It holds `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` while speaking and abandons it after.
  - Any load failure (`UnsatisfiedLinkError`, `IllegalStateException`, a missing asset) makes that `say` and every later one call `done(false)` at once.
  - `stop()` interrupts the current phrase.

- [ ] **Step 1: Write the failing test.** `phononAssetsArePresent`: `app/phonon/model/` has `config.json`, `model.safetensors`, `tokenizer.json` and `gDT1nz7Ie36ZhL-C.safetensors`, and `SOURCE.txt` names commit `18b05be6…`. Its failure message says to run `tools/phonon.sh`.
- [ ] **Step 2: Run it.** `./gradlew :app:testDebugUnitTest --tests '*AssetsTest*'`. Expected: it fails.
- [ ] **Step 3: Write `phonon.sh` and run it.** Expected: the .so is about 10–20 MB and the model folder about 103 MB.
- [ ] **Step 4: Run the test.** Expected: it passes.
- [ ] **Step 5: Write `PhononVoice`, and wire it in `CardiagApp`.** `val coach by lazy { Coach(profile, RuleBook.load(), SummaryStore(File(filesDir, "coach-summary.json")), PhononVoice(this, book.voiceFile), SystemClock::elapsedRealtime, ::clockText) }`, where `book = RuleBook.load()` and `clockText(ms)` gives the phone's wall-clock time of that elapsed moment as "14:32", plus `recorder.coach = coach` and a 250 ms `tick` loop on `scope` while the board is attached. `MotionLog` also passes each reading to `coach.motion`. `WordTaker`'s listening state goes to `coach.listening`.
- [ ] **Step 6: Build it, and check by ear on the phone.** Build and install a debug build with `./gradlew :app:installDebug`. Then trigger the stage activity (`adb shell am start -n dev.cardiag/dev.cardiag.stage.StageActivity …`) with a debug-only intent extra `sayTest`, which says "Next long stop, try neutral." Expected: Imogen speaks within half a second, and music playing on the phone ducks and comes back. Record the result and the APK size in the TIMELINE.
- [ ] **Step 7: Check the failure path (Review Focus 5).** Delete `filesDir/phonon/model.safetensors` from a debug build and remove the asset copy step behind a debug extra. The app must open, the coach state must show `voiceOk == false`, and nothing crashes.
- [ ] **Step 8: Commit.** Commit `phonon.sh`, the gradle files, `PhononTTS.kt`, `PhononVoice.kt`, the `CardiagApp` and `MotionLog` changes, and the test, with the message `feat(app): the coach speaks with Phonon 31M`. Do not commit the binaries.

---

## Phase 3: what the user sees (as approved in `live-coach.png` and `pip.png`)

### Task 9: The speaker icon and the coach sheet

**Files:**
- Create: `cardiag-app/ui/src/main/res/drawable/ic_speaker.xml`, `ic_speaker_off.xml`, `ic_speaker_waves.xml`
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/CoachSheet.kt`
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/CoachText.kt`, holding the words of the sheet, the icon state, and the summary's words, as pure functions to test
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/LiveScreen.kt` (`TopBar`: the speaker left of the clock)
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/CardiagScreen.kt` (`ScreenActions` gains `coach(on: Boolean, level: Level)`; `CardiagScreen` takes `coach: StateFlow<CoachState>`)
- Modify: `cardiag-app/app/src/main/java/dev/cardiag/app/MainActivity.kt` (stores the settings in `getSharedPreferences("coach")`: `on` false, `level` RARE)
- Test: `cardiag-app/ui/src/test/java/dev/cardiag/ui/CoachTextTest.kt`

**Interfaces:**
- Produces:
  - `enum class SpeakerIcon { OFF, SILENT, MAY_SPEAK, SPEAKING, GREY }` and `fun speakerIcon(s: CoachState, connected: Boolean): SpeakerIcon`. It is GREY when not connected or the car is unknown; OFF when the coach is off; SILENT for on and Silent; SPEAKING while `speaking != null`, drawn with red waves; MAY_SPEAK otherwise.
  - `fun levelLine(l: Level): String`:
    - Silent: "Says nothing. Watches, and sums up after the drive."
    - Rare: "Each habit at most once a drive, never more than once in ten minutes."
    - Often: "May repeat, and mentions the rest when you stop."
  - The sheet's lines:
    - "Voice while driving";
    - "It may speak about" followed by the five SPOKEN rule names;
    - the foot line "The other five wait for the summary.";
    - with an unknown car, only "The coach needs a car Cardiag can read.";
    - when `!canSpeak`: "It can't speak yet: the clutch and brake signals are still being checked.";
    - when `!voiceOk`: "The voice could not start."
  - On the sample drive and on replay there is no speaker icon.

- [ ] **Step 1: Write the failing tests.** `iconStates` (each of the five, including grey when not connected); `unknownCarSheet`; `levelLines`; `cantSpeakYetLine`; `voiceFailedLine`.
- [ ] **Step 2: Run them.** `./gradlew :ui:test`. Expected: they fail.
- [ ] **Step 3: Write `CoachText`, the icons and `CoachSheet`, and the TopBar change.** Use Material's `ModalBottomSheet` on paper colours with the `Words` and `Type` of `Parts.kt`. The level choice is a three-way segmented row.
- [ ] **Step 4: Run them, and build.** `./gradlew :ui:test :app:assembleDebug`. Expected: they pass.
- [ ] **Step 5: Look at it on the phone next to `live-coach.png`,** phones 1 and 2. Fix differences in spacing and size, not in the design.
- [ ] **Step 6: Commit.** `feat(ui): the coach's icon and sheet`

### Task 10: While driving, and after

**Files:**
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/LiveText.kt` (`liveText` takes `coach: CoachState`)
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/LiveScreen.kt` (the engine-off line; opening the summary)
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/SummarySheet.kt`
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/recording/Recorder.kt`. `flags()` appends the coach's flags, given by a `var coachFlags: () -> List<Flag>`. Keep it in one place, the same way `WarmthFlag` is joined.
- Test: `cardiag-app/ui/src/test/java/dev/cardiag/ui/LiveTextTest.kt`, `CoachTextTest.kt`

**Interfaces:**
- Behaviour:
  - For 15 s after something is said, the second line reads `Coach: "<words>"` in place of the instruction (D39), and the instruction comes back after.
  - The coach flag is outlined and carries the words, like "Fully warm".
  - With a stored summary and no drive running, one line stays in full ink above the button: `<headline> ›`. It shows even while the bar says "Not connected". Pressing it opens `SummarySheet`, which shows:
    - "How the drive went" with the description;
    - **Went well**, items as title plus line;
    - **To improve**, items as title, line, reason and `saidAt`;
    - the foot line "Here until your next drive.";
    - an empty section is left out.
  - No engine-off line for a drive under 3 minutes, since there is no summary.

- [ ] **Step 1: Write the failing tests.** `coachWordsReplaceInstructionFor15s`; `instructionReturnsAfter`; `engineOffLineFromSummary`; `noLineWithoutSummary`; `summarySectionsSkipEmpty`.
- [ ] **Step 2: Run them.** Expected: they fail.
- [ ] **Step 3: Write it.**
- [ ] **Step 4: Run all tests, and build.** `./gradlew test :app:assembleDebug`. Expected: they pass.
- [ ] **Step 5: Compare on the phone with `live-coach.png`,** phones 3–5, using the stage activity with a debug extra that plays a sample at OFTEN through a fake voice that shows words without sound.
- [ ] **Step 6: Commit.** `feat(ui): the coach's words, flag, engine-off line and summary`

### Task 11: Picture-in-picture

**Files:**
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/PipScreen.kt`
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/engine/EnginePainter.kt`. `speedLine` already draws only the line; add a `compact: Boolean` that hides labels and uses the window's insets. No other drawing changes.
- Modify: `cardiag-app/app/src/main/AndroidManifest.xml` (`android:supportsPictureInPicture="true"` and `resizeableActivity` on `MainActivity`)
- Modify: `cardiag-app/app/src/main/java/dev/cardiag/app/MainActivity.kt`
- Test: `cardiag-app/ui/src/test/java/dev/cardiag/ui/CoachTextTest.kt` (the window's numbers)

**Interfaces:**
- Behaviour:
  - On API 31 and up, `setPictureInPictureParams(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).setAutoEnterEnabled(knownCarConnected).setActions(listOf(markAction)).build())`, updated whenever `knownCarConnected` changes. On API 26–30, `onUserLeaveHint` calls `enterPictureInPictureMode` under the same condition.
  - `markAction` is a `RemoteAction` with the label "Mark moment", which sends a broadcast to an unexported receiver that calls `app.recorder.mark()` (no words).
  - In picture-in-picture mode `setContent` shows `PipScreen(engine, coach)`:
    - the engine line drawn by `speedLine(compact = true)`, with effort red under it;
    - rpm and "% effort" along the top;
    - the speaker icon on the right, its waves red while speaking;
    - when the coach speaks, an outlined flag without words.
  - Closing the window: `onStop` already calls `app.inBackground()`, which also calls `coach.inFront(false)`. Opening the app again calls `coach.inFront(true)`.
  - Recording keeps its own service, as today.

- [ ] **Step 1: Write the failing test.** `pipNumbers`: `pipReadout(snapshot)` gives `"1,240 rpm"` and `"18 % effort"` from rpm 1240 and effort 0.18, with no numbers when not connected.
- [ ] **Step 2: Run it.** Expected: it fails.
- [ ] **Step 3: Write `PipScreen` and the activity changes.**
- [ ] **Step 4: Run all tests, and build.** Expected: they pass.
- [ ] **Step 5: Check on the phone.** With the adapter connected (or the stage activity's simulated board), press Home: the window appears and the line keeps moving. Touch it and press Mark moment, and a mark is added. Close it: the coach stops watching (in a debug build, `CoachState.driving` turns false and no flag is added while it is closed). Compare with `pip.png` version B.
- [ ] **Step 6: Commit.** `feat(app): picture-in-picture keeps the coach going`

---

## Phase 4: finish

### Task 12: On the car, and the docs

- [ ] **Step 1: Release build.** Build and install the release build, as the app does today (`./gradlew :app:installRelease`). Run all tests: `./gradlew test` and `cd tools && python3 -m unittest`.
- [ ] **Step 2: Update the docs.**
  - `docs/TIMELINE.md`: what was built, the APK size, test counts, and what is not yet tried on the car. Update "Now" and "Next".
  - `docs/DECISIONS.md` D47 status: "Built; not yet tried on a drive."
  - `cardiag-app/README.md`: the voice, `tools/phonon.sh`, and picture-in-picture.
- [ ] **Step 3: Commit.** `docs: the coach is built`
- [ ] **Step 4: Hand over to the user for the first drive.** The coach is on at Rare, with Maps in front. Things to watch for: does it ever speak at a busy moment; are the summary items true; how does Imogen sound through the car's speakers; is the phone hot after 30 minutes. Their notes tune the figures in `coach-rules.json`.
