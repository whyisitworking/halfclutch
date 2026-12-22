# Driving Lessons Implementation Plan

**Status (2026-12-22):** built (D48) and merged into `cardiag-app` on 2026-12-22; installed on the phone; not yet tried on a drive. The checkboxes below were not kept up to date.
- **Tasks 1–11:** built, with the departures listed in D48's "Built with" (a static example thumbnail; "Stop the lesson" in the coach's sheet; no chevrons on the list rows).
- **Task 12:** done, except the user's read of the six Learn texts, which is still pending.
- **"Before Task 1"** is history: D53 was merged, and the `home-actions` branch and worktree no longer exist.
- **Since:** D56 merged the review and the coach's summary into one sheet, added "Stop the lesson" on a lesson's page, and made an example return to its lesson. D61 counts a lesson's chance as clean when it closes, not when it opens. D58 decides to fold Lessons into Coach, and D59 to play examples in History's player (both decided, not built).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build D48: six lessons, each in three parts. **Learn** is parked: the lesson is read aloud and written on screen, with one real example. **Practise** is the next drive: the coach speaks only about that skill, and its feedback fades as the skill holds. **Review** is parked afterwards: two or three measures beside the last practice.

**Architecture:** Lessons are a layer on the coach (the spec's approach A).
- A lessons file, `lessons.json`, names each lesson's rules and measures.
- The coach runs the lesson's rules for one drive, and the Speaker follows the lesson's own speaking schedule.
- At engine off the coach builds a review, beside its usual summary. The review is compared with the one kept record per lesson.
- New detectors are added only where no coach rule fits: throttle, slowing on power, effort while cold. These rules are `lessonOnly`, so the coach never runs them outside a lesson.

**Tech Stack:** Kotlin, kotlinx.serialization, Jetpack Compose, the existing Phonon voice (`CoachVoice`), Python 3 (standard library) for the clip tool.

**Spec:** `docs/superpowers/specs/2026-12-21-driving-lessons-design.md`. It builds on `docs/superpowers/specs/2026-12-21-driving-coach-design.md`; read both. Decisions: D47, D48, D53 in `docs/DECISIONS.md`. Approved drawings: `coach-mock/lessons.html` and `lessons.png` in the session notes folder (`~/Library/Application Support/Claude/side-session-notes/local_93f9fbb6-5e56-47d5-8730-c6a95bfc3f6d/`). The website (`website/page.html`) draws the lessons list.

## Before Task 1

D53 must be in `cardiag-app`. It is being built on branch `home-actions` (worktree `/Users/suhel/Documents/Projects/cardiag-home-actions`).
- D53 adds the live screen's labelled row, in the order Scan, History, Lessons, Coach. "Drives" is shown as "History"; the code names `DrivesScreen`, `openDrives` and `Place.Drives` are unchanged.
- The row is `ActionRow(awake, inks, coach, habits, actions, lessons: (() -> Unit)? = null)` in `ui/ActionRow.kt`. Lessons appears third when `lessons` is non-null. `Actions(...)` in `LiveScreen.kt` calls it.
- The book icon is `res/drawable/ic_book.xml`.
- `CoachButton` is gone; the row's `CoachAction` opens `CoachSheet`.

Check with `grep -n "lessons" cardiag-app/ui/src/main/java/dev/cardiag/ui/ActionRow.kt`. If D53 is not merged, wait for it, or ask the user. Do not build a second row and do not put a book icon in the top bar, which keeps only the status.

## Global Constraints

- **Read-only towards the car (D2, D52).** Lessons only listen. The app has no internet permission.
- **Nothing may need attention while driving.** Practise is chosen while parked. Nothing pops up and nothing speaks by itself at engine off.
- **Spoken phrases carry no numbers and are short,** as the coach's are. Only the review and Learn texts are long, and they are spoken while parked.
- **No grades, stars, badges, streaks, "lesson complete" fanfare or reminders.** No score. No comparison with anyone else. No number that sounds like fuel used.
- **Every sentence is written by us.** The review only fills measured numbers into templates.
- **Keep only the last counted practice of each lesson,** in its own file, separate from drives. It is never shared.
- A practice counts only if the drive ran at least 3 minutes and gave at least the lesson's `minChances`. Otherwise the review says so and no record is kept.
- **No safety rails beyond these (the user's, 2026-12-21).** Rules run on "likely" signals, and unknown turning counts as not turning.
- **Words, exactly:**
  - "Lessons"; the back bar reads "‹ Lessons".
  - The lessons list's lead line: "Each lesson explains one skill while you’re parked, listens for it on your next drive, then compares that drive with your last practice."
  - "Not practised yet"
  - "Listen"
  - "On the drive, the coach listens for"
  - "Practise on the next drive"
  - "Lesson done: <title in lower case>." (for example "Lesson done: throttle control.")
  - "This drive", "Last time", "Next time", "The rest of the drive"
  - The warm-up row while the engine is warm: "Your engine is warm now".
- **Each lesson row's line, from `website/page.html`:**
  - Throttle control: "Smooth on the accelerator."
  - Brake control: "Slowing evenly, starting early."
  - Fuel-saving habits: "Easy revs, coasting in gear, less idling."
  - Clutch control: "Quick, clean use of the clutch."
  - Smooth gear changes: "Revs that match the road when the clutch comes up."
  - Warm-up: "For a cold start."
- English only. No dead code and nothing duplicated. Never print the VIN. Never edit `samples/`.
- The look follows the approved drawings and `website/page.html` (paper, ink, MARGIN, `BackBar`, `Words`, `Type`). Ask the user before any visible change that the drawings don't show.

## Review Focus

1. **A short drive, or one with too few chances.** The review says so plainly. The earlier record stays as it was, and nothing is written over it.
2. **A lesson chosen with the coach switched off.** The coach speaks for that one drive only, on the lesson's schedule. The next drive returns to the user's own on/off and level.
3. **The app is closed between choosing a lesson and driving.** The chosen lesson is still chosen when the next drive starts.
4. **A damaged or missing records file.** It reads as "Not practised yet" and never crashes.
5. **The next drive starting.** The last review and the "Lesson done" line go away, as the summary does.

---

### Task 1: Lesson-only rules and their detectors

**Files:**
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/coach/RuleBook.kt`, `Detector.kt` (`detectorFor`), `cardiag-app/core/src/main/resources/coach-rules.json`
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/LessonDetectors.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/LessonDetectorsTest.kt`, `RuleBookTest.kt`, `DetectorsOnSamplesTest.kt`

**Interfaces:**
- Produces:
  - `Rule.lessonOnly: Boolean = false`.
  - `RuleBook.active(profile)` leaves out lessonOnly rules.
  - `RuleBook.forLesson(profile, ids: List<String>): List<Rule>` returns the rules with these ids whose signals are trusted, lessonOnly or not.
  - The detector classes `PedalJab`, `SuddenLift`, `SlowingOnPower` and `ColdEffort`.

- [ ] **Step 1: Write the failing tests.** Use the existing `TestProfiles` / moment helpers in `DetectorsTest.kt`.
  - `pedalJab`: a pedal rise from 5 % to 45 % within 0.3 s while moving is one finding. A rise over 2 s is none. Each press that starts above 5 % opens one chance.
  - `suddenLift`: moving above 10 km/h, the pedal falls from at least 20 % to 5 % or below within 0.3 s. That is one finding. A fall over 1.5 s is none. Each lift opens one chance.
  - `slowingOnPower`: road speed falls 5 km/h or more over 3 s, with the brake off, the clutch up and the pedal held above 3 %. That is one finding. The same slowing with the pedal at 0 is a clean chance.
  - `coldEffort`: effort of 0.7 or more for 1 s with coolant under 70 °C is one finding. A chance opens every 30 s of cold running. At 70 °C or more nothing counts.
  - `RuleBookTest`:
    - `active` contains no lessonOnly rule;
    - `forLesson(verna, listOf("pedal-jab", "hard-braking"))` returns both;
    - every rule has at least one phrase and one praise when `lessonOnly`.
- [ ] **Step 2: Run the tests to check they fail.** Run `cd cardiag-app && ./gradlew :core:test --tests '*LessonDetectorsTest*' --tests '*RuleBookTest*'`. Expected: FAIL (unresolved names).
- [ ] **Step 3: Implement.**
  - Add four rules to `coach-rules.json`. Each has kind `SPOKEN`, `lessonOnly: true`, the figures above as `limits`, `minChances` 5, and short phrases and praise with no numbers. The titles, wellTitles and texts are in the house style of the existing rules. The ids and needs:
    - `pedal-jab`: needs `pedal`, `road_speed`.
    - `sudden-lift`: needs `pedal`, `road_speed`.
    - `slowing-on-power`: needs `road_speed`, `pedal`, `clutch_down`, `brake_on`.
    - `cold-effort`: needs `engine_torque`, `coolant`.
  - Write the detectors in `LessonDetectors.kt` with the existing parts (`Hold`, `Edge`, `ChanceClock`, `limit`/`limitMs`), and add them to `detectorFor`.
- [ ] **Step 4: Run the tests to check they pass,** plus `DetectorsOnSamplesTest`. Add one line per new rule there: the finding and chance counts on each sample drive, and assert none throws. Then run `./gradlew :core:test`. Expected: PASS. Write the counts into the task report. If a rule finds more than half its chances on a sample, tune its limits and say so.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): lesson-only rules for throttle, slowing on power and cold effort (D48)"`

### Task 2: The lessons file and LessonBook

**Files:**
- Create: `cardiag-app/core/src/main/resources/lessons.json`, `cardiag-app/core/src/main/java/dev/cardiag/coach/LessonBook.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/LessonBookTest.kt`

**Interfaces:**
- Consumes: `RuleBook`, `Rule.lessonOnly`, the rule ids from Task 1 and `coach-rules.json`.
- Produces:
```kotlin
@Serializable data class Measure(val ruleId: String, val label: String, val evidence: String? = null, val unit: String = "", val better: String, val worse: String, val next: String)
@Serializable data class Example(val asset: String, val line: String)
@Serializable data class Lesson(
    val id: String, val title: String, val line: String,
    val learn: List<String>, val listensFor: List<String>, val example: Example?,
    val rules: List<String>, val measures: List<Measure>, val minChances: Int,
    val nextWhenClean: String, val coldOnly: Boolean = false,
)
class LessonBook(val lessons: List<Lesson>) { fun lesson(id: String): Lesson?; companion object { fun load(): LessonBook } }
```
  - A measure with `evidence == null` shows "found of chances" for its rule, for example "3 of 40".
  - A measure with `evidence` shows that detector's evidence figure with its `unit`, for example "1,900 rpm".
  - `better` and `worse` are the sentences said when that measure moved.

- [ ] **Step 1: Write the failing test.** `LessonBookTest`:
  - `load()` gives exactly six lessons, ids `throttle`, `brakes`, `fuel`, `clutch`, `gears`, `warm-up`, in that order;
  - titles and lines are exactly as in Global Constraints;
  - every `rules` and `measures.ruleId` id exists in `RuleBook.load()`;
  - every lesson has 2–3 measures, at least one `learn` paragraph and at least one `listensFor` line;
  - `warm-up` is `coldOnly`;
  - the Learn text of each lesson is 150–330 words, so it runs about one to two minutes spoken;
  - no `listensFor` line contains a digit.
- [ ] **Step 2: Run it to check it fails.** Run `./gradlew :core:test --tests '*LessonBookTest*'`. Expected: FAIL.
- [ ] **Step 3: Write `lessons.json` and `LessonBook`.** Each lesson's rules, then its measures in order:
  - throttle:
    - rules `pedal-jab`, `sudden-lift`, `straining`;
    - measures: pedal-jab, sudden-lift.
  - brakes:
    - rules `hard-braking`, `accel-then-brake`;
    - measures: hard-braking, accel-then-brake.
  - fuel:
    - rules `rough-shift`, `slowing-on-power`, `long-idle`, `accel-then-brake`;
    - measures: rough-shift evidence `medianUpshiftRpm`, unit "rpm"; slowing-on-power; long-idle.
  - clutch:
    - rules `riding-clutch`, `slipping-clutch`, `clutch-waiting`, `early-clutch`;
    - measures: riding-clutch, slipping-clutch, clutch-waiting.
  - gears:
    - rules `rough-shift`;
    - measures: rough-shift, then rough-shift evidence `medianUpshiftRpm`.
  - warm-up:
    - rules `cold-revs`, `cold-effort`;
    - measures: cold-revs, cold-effort.

  `minChances` is 5 each. The Learn texts follow the spec's four points: what it is, why it matters for this manual diesel, what good looks like in revs, effort and pedals, and what the coach will listen for. They are written for a very experienced driver, so give no beginner padding and claim nothing the signals can't show: the brake and clutch are on/off only, there is no fuel reading, and the gear number is inferred. Leave `example` null here; Task 6 fills it in.
- [ ] **Step 4: Run it to check it passes.** Run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): six lessons as data (D48)"`

### Task 3: The Speaker's lesson schedule

**Files:**
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/coach/Speaker.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/SpeakerTest.kt`

**Interfaces:**
- Produces: `Speaker(rules, level, pick, lesson: () -> Set<String>? = { null })`. While `lesson()` is non-null:
  - Findings of rules outside the set are not spoken; the summary still counts them.
  - A finding of any rule in the set, SPOKEN or AFTER, is spoken like a habit, when `quiet`. The usual limits all hold: never while braking, turning, changing gear or pulling hard.
  - The gap after anything said is `LESSON_GAP_MS = 60_000`.
  - A clean chance of a rule in the set queues that rule's praise. The praise is said when quiet or at a standstill.
  - **Fading:**
    - A run counts clean chances across the set in a row, and a finding resets it to 0.
    - When the run reaches 3, no praise is queued.
    - Mistakes are still spoken, but the gap since the last thing said is `FADED_GAP_MS = 5 * 60_000`.
    - A mistake spoken in the faded state ends the fade (the run goes back to 0).
  - `level()` is ignored while a lesson is set, apart from `SILENT`, which the Coach still uses to mean "no voice".

- [ ] **Step 1: Write the failing tests** in `SpeakerTest`, using its existing steady-cruise helpers:
  - `lessonSpeaksOnlyItsRules`
  - `lessonSpeaksAfterRulesWhenQuiet`
  - `lessonPraisesACleanChance`
  - `lessonGapIsOneMinute`
  - `afterThreeCleanItFadesToFiveMinutes`
  - `aMistakeEndsTheFade`
  - `noLessonIsUnchanged`: every existing test passes untouched.
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :core:test --tests '*SpeakerTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement it in `Speaker.kt`.** Keep one code path. A lesson changes which findings count, the gap, and when praise is queued. It doesn't add a second speaker.
- [ ] **Step 4: Run them to check they pass.** Run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): the speaker's lesson schedule, fading as the skill holds (D48)"`

### Task 4: Reviews and the one kept record per lesson

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/LessonReview.kt`, `LessonStore.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/LessonReviewTest.kt`, `LessonStoreTest.kt`

**Interfaces:**
- Consumes: `Lesson`, `Measure`, `Detector` (`chances`, `found`, `evidence`), `CoachSummary.description` style.
- Produces:
```kotlin
@Serializable data class Practice(val lessonId: String, val endedAtWallMs: Long, val minutes: Int, val values: Map<String, Float>, val chances: Map<String, Int>)
@Serializable data class LessonReview(
    val lessonId: String, val title: String, val description: String,
    val rows: List<Row>, val change: String, val next: String, val counted: Boolean,
) { @Serializable data class Row(val label: String, val thisDrive: String, val lastTime: String); fun headline(): String /* "Lesson done: throttle control." */; fun spoken(): String }
fun review(lesson: Lesson, detectors: List<Detector>, runningMs: Long, description: String, last: Practice?, endedAtWallMs: Long): Pair<LessonReview, Practice?>
class LessonStore(file: File) { fun last(id: String): Practice?; fun keep(p: Practice); fun review(): LessonReview?; fun show(r: LessonReview?) }
```
  - **Values.** A count measure's value is `found / chances`, shown as "3 of 40". An evidence measure shows its figure, rounded as `CoachSummary` rounds rpm. "Last time" is "—" without a record.
  - **`change`:**
    - The first measure whose value moved by more than 20 % (and by more than 0.05 for a rate) gives its `better` or `worse` sentence.
    - Otherwise "About the same as last time."
    - Without a record: "Your first practice of this lesson; the next one is compared with it."
  - **`next`:** the `next` of the measure with the highest rate among those found, else `nextWhenClean`.
  - **Too short or too few chances** (runningMs under 3 min, or chances summed over the measures under `minChances`):
    - `counted = false`;
    - `change` reads "Too few chances to judge <skill> on this drive." For example, "Too few chances to judge clutch control on this drive.";
    - the returned Practice is null.
  - `spoken()` joins the title, each row as a sentence ("<label>: <this drive>, last time <last time>."), `change`, and "Next time, <next>". Its numbers are allowed because it is spoken only while parked.
  - **`LessonStore`** keeps `{records: {id: Practice}, review: LessonReview?}` in one JSON file, written atomically as `SummaryStore` writes. A damaged file reads as empty.

- [ ] **Step 1: Write the failing tests:**
  - `firstPractice`
  - `betterAndWorse`
  - `aboutTheSame`
  - `evidenceMeasureShowsRpm`
  - `tooShortKeepsNothing`
  - `tooFewChancesSaysSoAndKeepsNothing`
  - `nextIsTheWorstMeasure`
  - `cleanDriveGetsNextWhenClean`
  - `headline` (the exact string above)
  - `LessonStoreTest`:
    - `keepReplacesOnlyThatLesson`
    - `damagedFileIsEmpty`
    - `reviewSurvivesReopening`
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :core:test --tests '*Lesson*'`. Expected: FAIL.
- [ ] **Step 3: Implement both files.**
- [ ] **Step 4: Run them to check they pass.** Run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): lesson reviews against the last practice, one record per lesson (D48)"`

### Task 5: The coach runs a lesson

**Files:**
- Modify: `cardiag-app/core/src/main/java/dev/cardiag/coach/Coach.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/CoachTest.kt`, `CoachOnSamplesTest.kt`

**Interfaces:**
- Consumes: Tasks 1–4.
- Produces:
  - `Coach(profile, book, lessons: LessonBook, store, lessonStore: LessonStore, voice, now, clock, wallNow: () -> Long)`.
  - `fun lesson(id: String?)`: chooses a lesson, or clears it with null.
  - `CoachState` gains `lesson: String?` (the chosen lesson's title) and `review: LessonReview?`.

  Behaviour:
  - A chosen lesson applies from the next drive's start, or at once if a drive is under way.
  - At `start()` the detectors are rebuilt as `book.active(profile)` plus the lesson's lessonOnly rules from `book.forLesson`. The Speaker gets `lesson = { the lesson's rule ids }`.
  - While a lesson is chosen the coach decodes and may speak even when `on` is false: `voiceLevel()` treats `on || lesson != null` as on.
  - At `end()`:
    - The summary is built from the non-lessonOnly detectors only, as before.
    - The review comes from `review(...)` with `lessonStore.last(id)`.
    - A returned Practice is kept with `lessonStore.keep`, and `lessonStore.show(review)` is called. Both happen in `save()`, off the board's thread, as the summary's file is written.
    - The chosen lesson is cleared, so the next drive is back to the user's own setting.
  - At `start()` of any drive the shown review is cleared, as the summary is.

- [ ] **Step 1: Write the failing tests:**
  - `lessonTurnsTheCoachOnForOneDrive`: settings off, lesson chosen. It speaks on that drive, not on the next.
  - `lessonRulesOnlyRunInALesson`
  - `endOfLessonDriveGivesAReviewAndKeepsARecord`
  - `shortLessonDriveKeepsNoRecord`
  - `nextDriveClearsTheReview`
  - `storageNeverOnTheBoardThread`: a store that throws on the board's thread, as the existing summary test does.
  - In `CoachOnSamplesTest`: each lesson run over the first sample drive gives a review without throwing. Write its rows into the report.
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :core:test --tests '*Coach*'`. Expected: FAIL.
- [ ] **Step 3: Implement it in `Coach.kt`.**
- [ ] **Step 4: Run them to check they pass.** Run `./gradlew test` (all modules; fix the callers' constructor use). Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): the coach runs one lesson for one drive and reviews it (D48)"`

### Task 6: Example moments from the sample drives

**Files:**
- Create: `tools/clips.py`, `tools/test_clips.py`, `cardiag-app/app/src/main/assets/lesson-<id>.canlog` (one per lesson that has a fitting moment)
- Modify: `cardiag-app/core/src/main/resources/lessons.json` (`example`), `cardiag-app/app/src/test/java/dev/cardiag/app/AssetsTest.kt`

**Interfaces:**
- Produces:
  - `python3 tools/clips.py <drive folder> <from s> <to s> <out>`. It cuts the drive's `raw-0.log.gz` between the two times and moves the times so the clip starts at 0. The result is a gzipped canlog in the shape of `sample.canlog`.
  - `Example(asset = "lesson-throttle.canlog", line = "…")`.

- [ ] **Step 1: Write the failing test.** `test_clips.py`: cutting a small made-up log gives only the lines in range, rebased to 0 ms, gzipped. It also refuses an output path inside `samples/`.
- [ ] **Step 2: Run it to check it fails.** Run `cd tools && python3 -m unittest test_clips`. Expected: FAIL.
- [ ] **Step 3: Write `clips.py`** with the standard library only. It reads the samples and never writes them.
- [ ] **Step 4: Choose the moments.**
  - Use Task 1's and Task 5's sample finding times.
  - Pick one moment of about 15 s per lesson, either the habit shown or done well, with a one-line description. For example: "A jab on the accelerator at 1:48 of a town drive."
  - A lesson with no fitting moment keeps `example: null`. Say which in the report. Warm-up likely has none.
  - Cut the clips into assets.
- [ ] **Step 5: Run the tests to check they pass.** Run `python3 -m unittest test_clips`. Extend `AssetsTest` so every named example asset exists and reads with `readCanlog`, then run `./gradlew test`. Expected: PASS.
- [ ] **Step 6: Commit:** `git commit -m "feat: example moments for the lessons, cut from the sample drives (D48)"`

### Task 7: Reading aloud while parked

**Files:**
- Create: `cardiag-app/core/src/main/java/dev/cardiag/coach/Reader.kt`
- Test: `cardiag-app/core/src/test/java/dev/cardiag/coach/ReaderTest.kt`

**Interfaces:**
- Consumes: `CoachVoice`.
- Produces:
  - `class Reader(voice: CoachVoice?)`:
    - `val reading: StateFlow<Boolean>`;
    - `fun read(text: String)`, which says the text sentence by sentence, each one after the last has finished;
    - `fun stop()`.
  - `fun spokenLength(text: String): String` estimates 2.5 words a second, rounded to 10 s. It gives "About 1 min 30 s", or "About 40 s" under a minute.

- [ ] **Step 1: Write the failing tests.** With a fake voice:
  - sentences go one after another;
  - `stop()` stops the voice and says no more;
  - a failed sentence ends the reading;
  - `read` while reading starts over;
  - a null voice reads nothing;
  - `spokenLength`: 225 words gives "About 1 min 30 s", and 100 words gives "About 40 s".
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :core:test --tests '*ReaderTest*'`. Expected: FAIL.
- [ ] **Step 3: Implement `Reader.kt`.**
- [ ] **Step 4: Run them to check they pass.** Run `./gradlew :core:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(core): read a lesson aloud, sentence by sentence (D48)"`

### Task 8: The lessons list and a lesson's page

**Files:**
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/Navigation.kt`, `CardiagScreen.kt` (`ScreenActions`, the `when` and `contentKey`)
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/LessonsScreen.kt`, `LessonScreen.kt`, `LessonText.kt`
- Test: `cardiag-app/ui/src/test/java/dev/cardiag/ui/NavigationTest.kt`, `LessonTextTest.kt`

**Interfaces:**
- Consumes: `LessonBook`, `Lesson`, `Practice`, `Reader`, `spokenLength`.
- Produces:
  - **Navigation:** `Place.Lessons` (depth 1) and `Place.Lesson(id: String)` (depth 2). `Navigation.showLessons()` works from Live, and `openLesson(id)` from Lessons. `back()` goes Lesson → Lessons → Live.
  - **`ScreenActions`:**
    - `openLessons()`;
    - `openLesson(id: String)`;
    - `listen(text: String)`;
    - `stopListening()`;
    - `practise(id: String)`, which chooses the lesson and returns to the live car;
    - `playExample(asset: String)`, which plays the clip as the sample drive;
    - `stopLesson()`.
  - **`LessonText.kt`:**
    - `lessonRows(book, last: (String) -> Practice?, coolantC: Float?, chosen: String?, clock: (Long) -> String): List<LessonRow>`;
    - `LessonRow(id, title, line, when: String, dimmed: Boolean)`.

  The row's `when` reads:
  - "Not practised yet";
  - "Practised <day> at <time>";
  - "Chosen for the next drive";
  - for warm-up when coolant is 70 °C or more: "Your engine is warm now", dimmed.

- [ ] **Step 1: Write the failing tests.**
  - `NavigationTest`: the new steps, and Back from each.
  - `LessonTextTest`: each `when` case; warm-up dimmed only when known to be warm. Unknown coolant leaves it open.
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :ui:test`. Expected: FAIL.
- [ ] **Step 3: Build the two screens** as drawn in `lessons.png` (phones 1–3). Neither has a score, a check mark or progress.
  - **The lessons list:** a `BackBar` reading "Lessons", the lead line, then the six rows.
  - **A lesson's page, from the top:**
    - the title;
    - a Listen row with `spokenLength`, which reads "Stop" while reading;
    - the Learn paragraphs;
    - the example: a thumbnail of the clip's engine line with its `line`, which plays it when pressed;
    - "On the drive, the coach listens for" and its list;
    - one full-width button at the foot, "Practise on the next drive".
- [ ] **Step 4: Run the tests to check they pass.** Run `./gradlew :ui:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(ui): the lessons list and a lesson's page (D48)"`

### Task 9: Practise and review on the live screen

**Files:**
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/LiveText.kt`, `LiveScreen.kt`, `PipScreen.kt`, `CoachSheet.kt` (the sheet `CoachAction` opens), `CoachText.kt`, `SummarySheet.kt`
- Create: `cardiag-app/ui/src/main/java/dev/cardiag/ui/ReviewSheet.kt`
- Test: `cardiag-app/ui/src/test/java/dev/cardiag/ui/LiveTextTest.kt`, `CoachTextTest.kt`

**Interfaces:**
- Consumes: `CoachState.lesson`, `CoachState.review`, `LessonReview`, `ScreenActions.listen/stopLesson`.
- Produces:
  - `liveText` shows the coach's words as `Throttle control: “Smooth. Hold it there.”` while a lesson is chosen, and `Coach: “…”` otherwise. The PiP window does the same.
  - `driveDone` prefers `review.headline()` over the summary's headline.

- [ ] **Step 1: Write the failing tests:**
  - `LiveTextTest`:
    - `lessonNameLeadsTheWords`;
    - `lessonDoneLineWinsOverDriveDone`;
    - `noLessonLineWhileTheEngineRuns`.
  - `CoachTextTest`: the coach sheet shows "Lesson: <title>" with a "Stop the lesson" action while one is chosen.
- [ ] **Step 2: Run them to check they fail.** Run `./gradlew :ui:test`. Expected: FAIL.
- [ ] **Step 3: Build the review sheet** as drawn in `lessons.png` (phones 5–6), and make the engine-off line open it. From the top:
  - the title, with the drive's length and description;
  - a Listen row that reads `review.spoken()`;
  - the table headed "This drive" and "Last time";
  - the change sentence;
  - "Next time" and the suggestion;
  - at the foot, the row "The rest of the drive", which opens the coach's usual `SummarySheet`. Show the row only when a summary exists.

  Nothing opens or speaks by itself. The "closed once gone" rule of the summary also holds for the review.
- [ ] **Step 4: Run the tests to check they pass.** Run `./gradlew :ui:test`. Expected: PASS.
- [ ] **Step 5: Commit:** `git commit -m "feat(ui): practise words, the lesson-done line and the review sheet (D48)"`

### Task 10: Wiring in the app

**Files:**
- Modify: `cardiag-app/app/src/main/java/dev/cardiag/app/CardiagApp.kt`, `MainActivity.kt`, `cardiag-app/ui/src/main/java/dev/cardiag/ui/LiveScreen.kt` (pass `lessons` into `ActionRow` from `Actions(...)`)

**Interfaces:**
- Consumes: everything above, and D53's `lessons` parameter on `ActionRow`.

- [ ] **Step 1: Wire it up.**
  - `CardiagApp` builds `LessonBook.load()`, `LessonStore(File(filesDir, "lessons.json"))`, the `Reader` on the same `PhononVoice`, and the new `Coach` constructor.
  - `MainActivity` implements the new `ScreenActions` and has `Actions(...)` pass `lessons = actions::openLessons` into `ActionRow`.
  - The chosen lesson is kept in the "coach" SharedPreferences under `lesson`. It is restored into `coach.lesson(...)` at start, and removed when the coach clears it at the end of a drive: watch `coach.state.lesson` go null.
  - `playExample` starts the sample with that asset: generalise `startSample(asset = SAMPLE_DRIVE)`.
  - Leaving the lesson page, or the app going to the background, calls `reader.stop()`.
- [ ] **Step 2: Build and test.** Run `./gradlew test lint :app:assembleDebug`. Expected: PASS, with no new lint warnings.
- [ ] **Step 3: Check on the phone** (adb serial in the coach build ledger). Use the debug build and the sample:
  - Lessons opens from the row;
  - the list matches the website;
  - a lesson's Listen speaks in Imogen;
  - the example plays;
  - "Practise on the next drive" returns to the car and the coach sheet shows the lesson.

  The lesson's review needs 3 minutes of a drive. Check it with the stage build's pretend car (`StageActivity`) if a long enough drive is available there. Otherwise note it as unchecked.
- [ ] **Step 4: Commit:** `git commit -m "feat(app): lessons from the live screen's row (D48)"`

### Task 11: The engine line fades at its top and bottom

**Files:**
- Modify: `cardiag-app/ui/src/main/java/dev/cardiag/ui/engine/EnginePainter.kt`, `website/page.html` (then `python3 website/build.py`)

D48 approved this change for the live screen whether or not lessons are used:
- The engine-speed graph fades out at its top and bottom as well as its left edge, about 28 px at each, in drawing units.
- The line's range is inset to clear the fades, so the line itself is never greyed.
- The red under the line fades at the bottom.
- The red pen, its dot and the flags stay sharp.

- [ ] **Step 1:** In `EnginePainter`, add the vertical fade to the existing `DST_IN` mask layer. Inset the trace's top and bottom by the fade.
- [ ] **Step 2:** Make the same change in `page.html`'s `trace` and mask, then rebuild.
- [ ] **Step 3:** Compare the emulator with the website at idle, cruise and engine off. Run `./gradlew :ui:test`. Expected: PASS.
- [ ] **Step 4: Commit:** `git commit -m "feat: the engine line fades at its top and bottom too (D48)"`

### Task 12: Docs and the user's read of the Learn texts

- [ ] **D48:** set the status to "Built …" and add a Built-with note: the four lessonOnly rules, the fading schedule, the record file, and the example clips.
- [ ] **TIMELINE:** add an entry, and update "Now" and "Next". Next: a first lesson drive; the user's expert read of the Learn texts.
- [ ] **`cardiag-app/README.md`:** add a paragraph on lessons.
- [ ] **Send the user the six Learn texts** as one file in the session notes folder. The spec requires the user's check before they ship.
- [ ] **Run everything:** `./gradlew test lint :app:assembleDebug` and `cd tools && python3 -m unittest`. Expected: PASS.
- [ ] **Commit:** `git commit -m "docs: lessons built (D48)"`
