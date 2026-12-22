# M3: One of Each, Implementation Plan

**Status (2026-12-22):** planned; nothing built. ELM Check's move to `archive/` is done separately and is not in this plan.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development. Steps use checkbox (`- [ ]`) syntax. Each package runs in its own git worktree off `cardiag-app`.

**Goal:** the "No" rows of the review's overlap table (docs/REVIEW-2026-12-22.md, "Overlaps" and "M3") become one thing each. Behaviour stays the same. The test count goes up from 780. Each step keeps `./gradlew test` green.

## Global Constraints

- **Behaviour unchanged.** No new words, no new look, no new storage format. `coach-summary.json`, `lessons.json`, `coach.json`, `drive.json`, `scan.json`, `results.csv` and the raw log keep their bytes. Where a choice would show, it goes to "Questions" and M3 keeps today's behaviour.
- **Read-only unchanged** (D2, D52). Nothing here widens what may be sent.
- **D55 is not built.** `BoardAsking` leaves room for a fast lane; it adds none.
- **D58 is not built.** The speech gate makes D58 small; no UI for it.
- **D59 will remove the sample.** Don't model the sample drive, `RecorderState.demo`, `example` or `exampleEnded` as places. Leave them as they are.
- **No new libraries.** Core has no coroutines-test. Logic moved out of collectors becomes pure step functions, tested like `CoachLink`.
- **Tests first** for each new class. A test that moves keeps its cases; none is deleted without a replacement.
- **After M3:** an independent review (the 2026-12-21 rule).

## What the code showed (checked by hand, 2026-12-22)

- **Asking.** Confirmed. `ScanRun` makes and owns the `Asker` (ScanRun.kt:63-65, :165). `DriveAsking` borrows it through `{ scanRun.asker }` (Recorder.kt:53-55). The tick order is drive, then scan (Recorder.kt:188). Both open and close the board themselves (`startAsking`/`stopAsking`: ScanRun.kt:283, :334-342; DriveAsking.kt:175, :208, :244-258). Both copy the "not ready to ask" wait (ScanRun.kt:256-259; DriveAsking.kt:215-218). "z" and BEL reach the asker through `scanRun.asker` (Recorder.kt:218, :224).
- **ScanState.** Confirmed, three threads.
  - The UI thread, in `ScanRun.start` (ScanRun.kt:99-128).
  - The reader thread (ScanRun.kt:185, :190, :284-290, :300, :318, :325-330, :350-356, :398, :435-440).
  - The scan clerk (ScanClerk.kt:223, :232, :238, :253, :282, :313, :322, :329).
  - Correction: "the reader thread only" cannot work. The clerk writes `open = null` and the storage pause after the reader thread has ended (detach, then pause, then the clerk closes). `start` must set `running` at once, because `ScanPress` and `record()` read it. So the one writer is one reducer function, which every thread calls.
- **CarState.** Confirmed.
  - `MomentMaker` builds a `KnownCar` and seven `Signal`s (MomentMaker.kt:21-29). `LiveStats` builds a `KnownCar` and four (LiveStats.kt:21-31).
  - They forget differently. `MomentMaker` forgets on `moved || lost` (:42). `LiveStats` forgets on `lost` only, and also clears the line and warmth (:58, :115-120).
  - The coach hears only while in front (Coach.kt:184) and never the sample (Recorder.kt:203).
  - `DrivePlayer` makes its own `LiveStats` with `keepMs` (DrivePlayer.kt:61).
- **Drive lifecycle.** Two clocks, not a copy.
  - The coach's drive starts at `RUNNING_RPM` (Coach.kt:208-211). It ends on 2 s of silence (:178-181, `END_MS`) or on leaving the front (:155-161).
  - The recording is the user's: Record, with 60 s patience (DriveLifecycle.kt).
  - `CoachLink` joins them in `CardiagApp` (CardiagApp.kt:127-132; DriveCoach.kt:14-20).
  - `Coach.unplugged()` (Coach.kt:172) is never called in the app, only in tests.
  - Making "the recorder's lifecycle only" the rule would change what the user sees (Q1).
- **Speech.** Confirmed.
  - `Speaker` branches on `set != null` in `found`, `clean`, `next` and `habit` (Speaker.kt:50-58, :67, :88-101, :163).
  - `Coach.voiceLevel` returns `RARE` during a lesson only to mean "not silent" (Coach.kt:196-202), and `Speaker` turns that into `OFTEN` (Speaker.kt:89).
  - `Reader` uses the same voice with no rule between them (Reader.kt; CardiagApp.kt:86).
- **After the drive.** Partly confirmed.
  - `summarise` and `review` both read the detectors. Both use `describe(runningMs, kmh)` and a 3-minute floor (Summary.kt:67, :100; LessonReview.kt:116). Coach.kt:285-305 runs both at the end.
  - `SummaryStore` and `LessonStore` copy `writeAtomic` (StoredFiles.kt:51-55), and differ only in swallowing `IOException`.
- **Storage.** Partly confirmed.
  - The clerks repeat the queue, the thread, `settle`, `quit`, `backlog` and `clerkJob` (DriveClerk.kt:81-85, :139-150; ScanClerk.kt:93-96, :137-150).
  - The canlog line is parsed in five places: SimBoard.kt:11, DriveFolder.kt:68-76, DriveFolder.kt:78-86, DriveStore.kt:141-147 and RawLogMask.kt:56-70.
  - 0x7DF is defined in seven files: Asker.kt:114, Request.kt:44, ScanPlan.kt:195, Replies.kt:191, DriveQuestions.kt:116, EngineId.kt:15 and SimBoard.kt:242.
  - But `DriveWriter` and `ScanWriter` flush on different clocks. `DriveWriter` uses the message time and tracks low storage; `ScanWriter` uses a monotonic clock and has a failed state (ScanStore.kt:267-329). `ScanStore` has claims and car files that `DriveStore` lacks. Merging them whole is not worth it (Q4). The shared parts are.
- **Read-only list.** The list lives in guard.c:5-23, Request.kt:40, canlog.py:34 and test_guard.c:7 (by hand).
  - Correction: `SimBoard` already models one pending deadline per id (fixed in M0). It checks services through `Request.of` (SimBoard.kt:175). It accepts only 8-byte frames, where the firmware takes any dlc from 2 to 8.
  - `isotp_rx_*` and `isotp_build_single` are used only by `tests/test_isotp.c`. `tester.c` uses only `isotp_build_flow_control` (tester.c:102).
- **Navigation.**
  - The coach sheet's `open` is local state (ActionRow.kt:58). So are the drive-done sheet's (SummarySheet.kt:40) and the scan's two answers (ScanScreen.kt:141-142).
  - `LessonsScreen` still reads `lessons.json` during composition, on the main thread (LessonsScreen.kt:31).
  - The "Saved" and mark-notice timers live in composition (LiveScreen.kt:78-79, :129-130).
- **Buttons, dates, sizes.** Confirmed.
  - Big buttons: LiveScreen.kt:124-163, ScanScreen.kt:59-69, ScanScreen.kt:268-275 and LessonScreen.kt:61-68.
  - Disabled looks: a grey slab (ScanScreen.kt:52), a soft outline (LiveScreen.kt:144) and 40 % alpha (ScanScreen.kt:241).
  - Time formats: DriveText.kt:20 (phone language), ScanText.kt:64 (English), DriveText.kt:25 (day), LessonText.kt:42, CardiagApp.kt:198-199 (the phone's 12/24-hour setting) and DriveShares.kt:104 (file name).
  - About 20 sizes are set inside screens, for example ReviewSheet.kt:73 (13.5 sp) and LessonsScreen.kt:43 (22.1 sp).
- **Collectors.** Ten `scope.launch` blocks in CardiagApp.kt:108-160, not nine.
- **Also seen, not in M3:** `RecorderState` has the same three-writer pattern: main-thread `attach`/`detach`, the reader's `show`, and the clerk. Same remedy later.

---

## Item 1. One asking owner: `BoardAsking`

**Now:** see "What the code showed".

**Target:**
- `recording/BoardAsking.kt`, internal, on the reader thread only, with no locks.
- It owns the `Asker`, created on `attached(session)` and dropped on `detached`. It also owns:
  - the board's open and close (`startAsking` and `stopAsking`, sent only by it);
  - the not-ready wait (`NOT_READY_MS`);
  - `heard` for every frame;
  - `accepted` ("z") and `refused` (BEL).
- It holds an ordered list of `Lane`s. A lane is `Questions` plus `wants(): Boolean` and three hooks: `took()` (the board is now this lane's), `yielded()` and `notReady()`.
- Each tick, the first lane that `wants()` gets the asker. A change of lane drops the request in flight, as the `questions` setter does today.
- `ScanRun` becomes the scan lane and `DriveAsking` the drive lane. They keep their logic, their clerk hand-offs and their tests.
- The order today is [drive, scan]. The drive lane's `wants()` is false while a scan runs, so a scan takes the board exactly as now.
- D55 later: the asker gets a lane mux whose `next()` asks lanes in priority. That is a new `Lane`, not a new owner.

**Steps (green after each):**
- [ ] Move asker creation, `heard`, `accepted` and `refused` into `BoardAsking`. `ScanRun` and `DriveAsking` read `boardAsking.asker`. Recorder.kt's Ear calls `boardAsking` only.
- [ ] Move `startAsking`, `stopAsking` and the not-ready wait into `BoardAsking`. The lanes ask through `open()`/`close()`. Keep the exact `O`/`L` sequence: a lane that yields sends `L`, then the next sends `O`. Check this with `SimBoard`'s command log.
- [ ] Replace the tick order and the `scanning()` lambda with the lane list.
- [ ] `DriveAsking` and `ScanRun` implement `Lane`. Rename them only if it reads better (`DriveLane`, `ScanLane`).

**Tests to add:** `BoardAskingTest` with `SimBoard`.
- One `O` per lane taking the board.
- A scan starting mid-drive gives `L` then `O`, and the drive's tally ends as now.
- "z" and BEL reach whichever lane asks.
- `heard` is fed with no lane active.
- Not-ready pauses the scan lane and rests the drive lane 60 s.
- A lane added at higher priority takes the board first (the D55 shape).

**Risks:** the tick order hides one subtle rule: a scan starting stops the drive's asking before the scan opens the board. Keep `ScanRunTest` and `DriveAskingTest` unchanged and green as the guard.

## Item 2. One writer of `ScanState`

**Target:** `recording/ScanStates.kt`.
- A sealed `ScanEvent`: `Pressed(...)`, `Refused(why)`, `NeedsAnswers`, `Began(ready)`, `Progress(...)`, `Paused(why, ...)`, `Done(...)`, `Opened(id)`, `Closed`, `Availability(...)`, `Detached`.
- A pure `ScanState.after(event): ScanState`.
- One `ScanStates` with `send(event) = state.update { it.after(event) }`.
- `ScanRun` and `ScanClerk` get `ScanStates`, not the `MutableStateFlow`. Every `copy(...)` now lives in `after`.

**Steps:**
- [ ] Add `after` and the events. Test each transition against the current `copy` calls.
- [ ] Replace the writes in `ScanClerk` (8 places). `ScanRunTest`'s stand-in clerk (ScanRunTest.kt:677) takes `ScanStates`.
- [ ] Replace the writes in `ScanRun` (about 15 places).
- [ ] Hide `MutableStateFlow<ScanState>` behind `ScanStates`. Nothing else can write.

**Tests to add:** `ScanStateTest`.
- A new session clears the last scan's numbers.
- Continue keeps them.
- The clerk's `OTHER_CAR` ends `running`.
- Storage pauses.
- `open` is cleared on close.
- `Availability` never touches a running scan.
- Two events from two threads in either order end in the same state where the code means them to.

**Risks:** an event whose order matters across threads. Today's `ScanRunTest` covers the races met so far; keep it unchanged.

## Item 3. One `CarState`

**Target:**
- `live/CarState.kt`, internal. One `KnownCar` and the seven `Signal`s (engine, road speed, torque, coolant, pedal, clutch, brake), with optional `keepMs`.
- It is fed every frame by its owner: `Recorder` live, `DrivePlayer` for a past drive.
- `snapshot(t)` gives the values. `moment(t)` gives a `CarMoment` (rpm, kmh, effort, pedal, coolant, clutch, brake).
- On each engine-speed frame it hands a `CarMoment` to `listener` while one is set.
- Values are forgotten on `lost` only, as `LiveStats` does today. After `moved`, every value is already over 1 s old, so the coach sees the same nulls. Forgetting on `moved` would empty a replay's history after any 2 s gap.
- `LiveStats` keeps counting: rate, types, errors, the line, warmth. Its values come from `CarState`.
- `Coach` stops being a `BoardListener`. It takes `CarMoment`s and adds the phone's `Motion` to make its `Moment`. `MomentMaker` goes.
- `CoachState.known` comes from `CarState`.
- Recorder publishes moments to the coach only when not a demo, as Recorder.kt:203 does now.

**Steps:**
- [ ] `CarState` with tests copied from `MomentMakerTest` and `LiveStatsTest`'s value cases.
- [ ] `LiveStats` uses `CarState`. `DrivePlayer` passes `keepMs`. `LiveStatsTest`, `DrivePlayerTest` and `AnotherCarTest` stay green.
- [ ] `Coach.onMoment(CarMoment)` beside `onFrame`. `CoachOnSamplesTest` and `DetectorsOnSamplesTest` feed `CarState` and must give the same findings and summaries on the three samples.
- [ ] **(after A merges)** Recorder.kt: the coach gets moments from `stats`' `CarState`, not frames. Delete `MomentMaker` and `Coach.onFrame`.

**Tests to add:**
- Moments equal those `MomentMaker` made, frame for frame, on `idling.log`, `pull.log` and `engine-off.log`.
- The coach gets nothing while not in front or during the sample.
- A replay with a 2 s gap still shows values before the gap.

**Risks:**
- The coach used to relearn the car (`known` null for a moment) each time the app came back to the front. Now it knows at once (Q5).
- Three more signals are decoded on every frame. Measure with the benchmark build if in doubt.

## Item 4. One drive lifecycle

**Target for M3 (no visible change):**
- The coach's rule moves out of `Coach` into `drive/EngineRun.kt` beside `DriveLifecycle`. It has no clock of its own: `moment(rpm, t)`, `silence(t)` and `leftFront()` return `START` or `END`. It is tested like `DriveLifecycleTest`.
- The join (`CoachLink`) moves from the `CardiagApp` collector into a core class `CoachFiling` (item 11).
- `Coach.unplugged()` is deleted. It is never called in the app, and silence ends the drive anyway. Its tests use silence.
- Making the coach follow the recording is a product choice (Q1). Not in M3.

**Steps:** in B:
- [ ] `EngineRun` with tests.
- [ ] `Coach` uses it.
- [ ] Remove `unplugged()`.

In E:
- [ ] `CoachFiling`.

**Risks:** the coach's drive also ends when the app leaves the front. Keep that edge in `EngineRun`'s tests.

## Item 5. One speech gate

**Target:**
- `coach/SpeechGate.kt` owns:
  - the voice's one phrase in flight and the 30 s in-flight guard;
  - the last said time;
  - the 3.5 s moment ring with `quiet()` and `standstill()`;
  - muting (not in front, no voice, listening to the driver);
  - the said log for the summary;
  - the `Reader` for lessons read aloud while parked, which shares the one voice. The rule between the reader and the coach stays as today: none (Q2).
- A `SpeechPolicy` interface: `found(f)`, `clean(ruleId)`, `gapMs()`, `pick(m, gate)`, `spoken(u)`, `reset()`.
  - `CoachPolicy(level: Rare|Often)` holds habits, afters, praise after 3 clean chances, the 10 min and 1 min gaps, and the 2 min repeat.
  - `LessonPolicy(ruleIds)` holds the lesson's habits, 1 min gap, praise per clean chance, the fade after 3 clean chances and the 5 min faded gap.
- `Coach` picks one policy at drive start. `Level.RARE` no longer means "a lesson". The gate is told only `muted: Boolean`.
- D58 later, as a small step:
  - Off: not watching.
  - Watch only: `muted` for the whole drive, detectors and summary still run.
  - Speak Rare/Often: `CoachPolicy(level)`.
  - A lesson as the focus: `LessonPolicy`, with the coach's rules still feeding the summary.

**Steps:**
- [ ] Split `Speaker`'s insides into the gate and the two policies behind `Speaker`'s current API. `SpeakerTest` (39 tests) stays green untouched.
- [ ] `Coach` uses the gate and the policy directly. `voiceLevel()` becomes `muted()`.
- [ ] Move `SpeakerTest`'s cases into `SpeechGateTest`, `CoachPolicyTest` and `LessonPolicyTest`, one for one, then delete `Speaker`.
- [ ] Move `Reader` under the gate. `MainActivity` and `CardiagApp` keep calling `read`/`stop` through it (the `reader` val in CardiagApp keeps its name).

**Tests to add:**
- A policy never sees a moment while muted.
- A lesson stopped mid-drive drops its queue (`leaveLesson`).
- Leaving the front cuts the phrase in flight.

**Risks:** `Speaker`'s quirks are behaviour. For example `habit()` skips a rule already said when the mode is RARE, but repeats in a lesson. The one-for-one test move is the guard.

**Note (2026-12-22, after the M3 review):** the `Reader` is still built apart from the `SpeechGate` (CardiagApp's `reader`), so a lesson read aloud and a coach phrase can still talk over each other. This is deferred on purpose: whether a lesson is a mode of the coach, or the other way round, is to be revisited with the user after the fresh-user study (D62). The step "Move `Reader` under the gate" waits for that.

## Item 6. One `DriveOutcome`

**Target:**
- `coach/DriveOutcome.kt`: what a coach drive came to, built once in `Coach.end()`. It holds `endedAtMs`, `runningMs`, `description` (from `describe`), the said log and a tally per rule (id, chances, found, evidence, lesson-only).
- `summarise(outcome, rules, clock)` and `review(outcome, lesson, last, wallMs)` are two views of it. Their outputs are unchanged byte for byte.
- `files/AtomicJsonFile<T>` (from P0) backs `SummaryStore` and `LessonStore`. They keep their names and files, and a failed write still keeps nothing.
- `coach.json` keeps `DriveCoach`'s shape.

**Steps:**
- [ ] `DriveOutcome` built in `end()`.
- [ ] `summarise` and `review` take it. Old signatures stay as wrappers until their tests move.
- [ ] Remove the wrappers.

**Tests to add:**
- Both views from one outcome equal today's on the three samples (golden JSON from `CoachOnSamplesTest`).
- An outcome under 3 minutes gives no summary and a review that says "Too few chances".

**Risks:** small. Worth it mainly as D58's "Watch only" summary.

## Item 7. Shared storage

**Target** (narrower than the review's: Q4):
- **P0** makes:
  - `asking/IsoTp.kt`: `FUNCTIONAL = 0x7DF`, `BROADCAST_REPLIES = 0x7E8..0x7EF`, `MODULE_IDS = 0x700..0x7F7`, `REPLY_OFFSET = 8`, `FLOW_CONTROL = 0x30`, `REPLY_WINDOW_MS`, `PLEASE_WAIT_MS`. It is used in the seven files.
  - `files/Canlog.kt`: `timeOf`, `idAt` and `header`, plus `read(input)` (was `readCanlog`) and the line writer (was `RawFile.write` and `rawHeader`). It is used in the five places and by `CardiagApp.sampleDrive`.
  - `files/AtomicJsonFile.kt`.
- **C** makes:
  - `recording/ClerkThread.kt`: the queue, the thread, `settle`, `quit`, `backlog`, `MOST_WAITING` and `clerkJob`, used by `DriveClerk` and `ScanClerk`. Drive's gathering pace stays its own.
  - `files/RawLog.kt`: a raw part opened lazily, written, flushed and closed; used by both writers.
  - `files/InfoFile<T>`: `drive.json` or `scan.json` read and written atomically; used by both folders.
  - `DriveWriter`, `ScanWriter`, `DriveStore` and `ScanStore` stay separate.
- **`share/` package:** `VinMask` and `RawLogMask` (from `asking/`), `DriveStore.share` (StoredMessages.kt:52), the two `export`s' zip writing, `knownVins`, and the share file's name (DriveShares.kt:104). `DriveShares` in `:app` keeps only Android's part: FileProvider, the intent and the cache folder.

**Steps:** in P0:
- [ ] `IsoTp`, then each of the seven files in turn.
- [ ] `Canlog`, then each of the five parse sites in turn.
- [ ] `AtomicJsonFile` with `SummaryStore` and `LessonStore` on it.

In C (after A merges):
- [ ] `ClerkThread` under `DriveClerk`, then under `ScanClerk`.
- [ ] `RawLog` and `InfoFile`.
- [ ] Move to `share/`, one file at a time, with import changes only.

**Tests to add:**
- `CanlogTest`: a cut-off line, a header, `T` ids, a long time, and every place reading the same fixture alike.
- `ClerkThreadTest`: settle after work, settle times out, quit drains.
- `IsoTpTest`: nothing in `core/src/main` other than `IsoTp` contains `0x7DF`. This is a source scan like the car-mention test.
- `ShareTest`: a drive zip and a scan zip with a VIN split over frames; moved from `DriveExportTest` and `VinMaskTest`.

**Risks:**
- The raw part numbering and sync order that M0 fixed. `DriveFilesTest` and `ScanStoreTest` guard them; run them after each step.

## Item 8. The read-only list in one place

**Target:**
- `firmware/tests/shared/read-only-services.txt`: one hex byte a line, with a comment line naming guard.c as the authority.
  - The C test checks `guard_service_allowed` matches it exactly for all 256 values. It replaces test_guard.c's hand-written list.
  - `RequestTest` checks `Request.READ_ONLY` matches it.
  - `test_canlog.py` checks `READ_SERVICES` matches it.
- `firmware/tests/shared/guard-cases.txt`: one case a line: heard ids, request id, frame bytes, `allow` or `refuse`, and `both` or `board`.
  - `test_guard.c` runs every case.
  - A new `GuardCasesTest.kt` runs the `both` cases through `SimBoard`: 8-byte single frames with `O` taken.
  - `board`-only cases: flow control, extended and remote frames, and dlc under 8. `SimBoard` refuses short frames the board allows; the app never sends them.
- Paths: Make runs in `firmware/`. Gradle tests run in `cardiag-app/core/`, so `../../firmware/tests/shared/`. Python tests run in `tools/`, so `../firmware/tests/shared/`.
- **Delete** `isotp_rx_*`, `isotp_rx_t`, `ISOTP_MAX_PAYLOAD`, `ISOTP_FRAME_TIMEOUT_MS` and `isotp_build_single`. They are used only by `tests/test_isotp.c`. Keep `isotp_build_flow_control` and its test.
  - Build both images. `check_image` must pass.
  - Compare the `.uf2` files: with `--gc-sections` they should be identical. If they are, no version change and no flash. Otherwise see Q7.
- **canlog.py's reply assembly stays.** It rebuilds replies from both sides of a log, without knowing what was in flight, for `replay` and passive capture. `Replies.kt` cannot do that. Porting it gains nothing.
- Optional, last: `firmware/tests/shared/reply-cases.txt`, frame sequences and the expected status (ok, refused, short, gap, please wait skipped), run by `RepliesTest` and `test_canlog.py`. Skip it if it takes over an hour.

**Steps:**
- [ ] The services file and its three checks.
- [ ] The guard cases, C side first, then `SimBoard`.
- [ ] Delete the dead ISO-TP code. Run `make test` and the CMake build.
- [ ] firmware/README.md: say what isotp.c holds now.

**Risks:** a case that `SimBoard` and the firmware judge differently. That is a finding; record it, don't hide it with `board`.

## Item 9. Navigation holds every place; a state holder per screen

**Target:**
- `Navigation` gains `sheet: StateFlow<Sheet?>`, with `Sheet.Coach` and `Sheet.DriveDone`. `openSheet`, `closeSheet` and `back()` close a sheet first.
- `ActionRow`, `DriveDone` and `PaperSheet`'s `onDismissRequest` go through it.
- A sheet is closed when its place is left. The drive-done sheet is closed when the line goes, as now.
- The scan's two answers stay where they are. `ScanPress` already holds the press, and the answers are form input, not a place.
- State holders outside composition, made where Navigation is made, only where a screen has logic:
  - `LessonsModel` reads the practices off the main thread when the chosen lesson changes. This fixes the main-thread read.
  - `LiveModel` holds "Saved" for 4 s, and the mark and words notice, with a clock passed in.
  - History and Scans already have theirs (`DriveLibrary`, `ScanLibrary`).
- The sample is not touched (D59).

**Steps:**
- [ ] Sheets in `Navigation`, with tests in `NavigationTest`.
- [ ] `LessonsModel`, then `LiveModel`, each with JVM tests in `:ui`.
- [ ] `CardiagScreen` and `MainActivity` pass them in.

**Tests to add:**
- Back closes a sheet before it moves.
- A sheet is gone after leaving its place.
- "Saved" shows once per drive.
- `LessonsModel` reads the file once per change, never on the caller's thread.

**Risks:** today `rememberSaveable` restores an open sheet after Android kills the app in the background. `Navigation` does not (Q6).

## Item 10. One `BigButton`, one `Formats`, all sizes in `Type`

**Target (no visible change):**
- `ui/BigButton.kt`: `BigButton(words, face = Filled | Outlined, off = Slab | Asleep, enabled, icon, hint, onHold, onClick)`.
  - Its four users pass the face and the disabled look they have today. Three disabled looks stay, chosen by the caller (Q3).
  - The live button's red dot, hint and long press are parameters.
- `ui/Formats.kt` holds every day and time text: `day`, `driveTime` (phone language), `scanTime` (English), `lessonDayAndTime` and `phoneClock(context)` (was `CardiagApp.clockText`).
  - The share file name moves to `share/` (item 7), not here.
  - The variants stay as they are until Q3 is answered.
- `Type` gains a named style for every size set in a screen: `title`, `lessonTitle`, `hint`, `pipNumber`, `pipUnit`, `tableHead`, `rowLine`, `lessonBody`, `step` and so on. No screen writes `.sp`.

**Steps:**
- [ ] Take screenshots first on the stage (`StageActivity`): the live car awake and asleep, the scans list, a scan, a lesson, the lessons list.
- [ ] `Type`, then `Formats`, then `BigButton`, one user at a time.
- [ ] Take the same screenshots after, and compare them by eye.

**Tests to add:**
- `FormatsTest` (moved from `DriveText`/`ScanText`/`LessonText` tests, plus 12-hour and 24-hour cases).
- A source scan: no `.sp` outside Parts.kt, and no `DateTimeFormatter` outside Formats.kt and `share/`.

**Risks:** an `sp` rounding change shows as a moved line. The screenshots are the guard.

## Item 11. `CardiagApp`'s collectors as small core classes

Ten collectors (CardiagApp.kt:108-160). Each becomes a pure step, like `CoachLink`, with a one-line wiring left in `CardiagApp`:

| Line | Collector | Becomes |
|---|---|---|
| 108 | the driver's words mute the coach | stays one line |
| 109 | the coach's tick every 250 ms while connected or driving | `CoachClock.ticking(r, c)` |
| 116 | the chosen lesson kept in preferences | `LessonChoice.next(kept, id) -> Save/Remove/None`, prefs behind a small interface |
| 127 | the coach's words to the recorded drive | `CoachFiling` (was `CoachLink`, item 4) |
| 135 | the example back to its lesson | untouched (D59) |
| 140 | the scan press stepped or dropped; a new session takes its id | `ScanSessionLink.step(s, place)` in `:ui` |
| 148, 150 | `boards.check()` on the link and on scanning | `BoardKeeper.watch(state, scan)` |
| 151 | motion on or off | `MotionWanted(r, c)` |
| 156 | the recording service | `ServiceWanted(r, s)` |

**Steps:**
- [ ] One class at a time, test first.
- [ ] `CardiagApp` ends with one launch per class.

**Tests to add:** each class's truth table, plus `CoachFiling`'s three cases from D56 (moved from `CoachLink`'s tests).

**Risks:** none in logic. Watch that `Dispatchers.IO` stays where it was (the coach's tick and the file saves).

---

## Package R. Replay stutter: measure first, then fix in C (early; feeds item 7 and D45)

**What the user saw:** when a drive from History starts playing, the engine's pistons stutter slightly in the first second.

**Best guess (read in the code, not yet measured):** the main thread waits for the reading thread. They take turns on the same two locks, and the reading thread goes as fast as it can.
- `DrivePlayer` reads the whole drive at once on its own thread, at normal priority and with no pause (DrivePlayer.kt:30, :63-73). That thread first reads up to 10 s to check the car (StoredMessages.kt:33-45, called at DrivePlayer.kt:70). Then it passes every message to a `LiveStats` (StoredMessages.kt:15-27, DrivePlayer.kt:71).
- Every message takes `LiveStats`' lock (`@Synchronized onFrame`, LiveStats.kt:47). Every engine-speed message also takes `LineHistory`'s lock inside it (LiveStats.kt:70, LineHistory.kt:25). That is about 1,000 messages a second of recording (D45), so millions of lock turns for a long drive.
- Every drawn frame, the main thread takes both locks:
  - `EngineState.advance` calls `car.snapshot()` (EngineCanvas.kt:105), which is `@Synchronized` (LiveStats.kt:92);
  - the speed line reads `history.read` (EngineCanvas.kt:173, LineHistory.kt:35), also `@Synchronized`;
  - the readout takes the lock again every 200 ms (ReplayScreen.kt:52).
- Java's locks are not fair. A thread that lets go and takes the lock again at once usually wins, so a frame can wait several milliseconds.
- **Arrays growing during the first second** lengthen the time the lock is held and make garbage:
  - each ring starts at 256 entries and doubles up to the drive's length (TimedRing.kt:10, :20-24);
  - for a one-hour drive that is `LineHistory.whole` (180,000 points, LineHistory.kt:55), four signals' rings (72,000 each, Signal.kt:15) and the per-second ring (LiveStats.kt:27);
  - most of the doubling happens in the first second of reading, while holding the lock;
  - the garbage can trigger collections that pause the main thread.
- **Other work at the same moment:**
  - History may still be working out lines for drives without a `shape.bin` (DriveLibrary.kt:47-51);
  - the screen slides in over 280 ms (CardiagScreen.kt:90-96, :123);
  - the engine painter loads its fonts on first use (EngineCanvas.kt:157-162).
- **One cause that is not slowness:** until the first message has been read, time stands still (`waiting`, DrivePlayer.kt:57, :82). Then the pistons start at full engine speed at once. That can look like a stutter even on a fast phone.
- **A test that tells them apart:** if the stutter is the reading, it lasts as long as the reading does. That means longer for a 40-minute or one-hour drive, and it would come back on seeking into a part not yet read. If it is the slide, the fonts or the start from still, it is the same length for any drive.

**Measure (benchmark build, on the user's phone; no change to the code):**
- [ ] Drives to measure:
  - a short real drive;
  - a 40-minute and a one-hour drive. If none is on the phone, make them: a JVM tool loops `samples/` through `DriveStore` with a fake clock into a drive folder. Put it in place with `run-as` on the debug build, then `adb install -r` the benchmark build. Both are debug-signed, so the files stay; check that first.
- [ ] Record a Perfetto trace of the first 3 s of each replay: `sched`, `freq`, `gfx`, `view`, `dalvik` (lock contention and GC) and `am`. Note:
  - each main-thread `Choreographer#doFrame` that misses 8.3 or 16.7 ms;
  - each "Lock contention on" slice on the main thread, and who held the lock;
  - each GC, with its pause;
  - the `drive reader` thread's time on the CPU, and which core.
- [ ] `adb shell dumpsys gfxinfo dev.cardiag framestats`: janky frames over the first 2 s, per drive length.
- [ ] Time how long the whole read takes for 40 minutes and for one hour. This is D45's "measure first": (a) play from the raw log, and (b) draw the line (`DriveShapes.workOut`, first time, no `shape.bin`).
- [ ] Repeat once with History left for 10 s before playing, so no line is being worked out, to tell `DriveLibrary`'s work apart.
- [ ] Write what was found in TIMELINE, with numbers, before any fix.

**Fix (in package C, chosen by what was measured; the screen does not change):**
- **If the locks:** the reading thread writes into arrays sized up front and publishes how far it has read (`readTo`, which is already volatile). The main thread reads only below that point and takes no lock.
  - The sizes are known from `DriveInfo.lengthMs` and `frames`, so `TimedRing` gets a replay mode that never grows.
  - `LiveStats` and `LineHistory` keep their locks for the live car only.
- **If the reader hogs the CPU:** run `drive reader` at background priority, and let it pause briefly every few thousand messages in the first second.
- **If garbage collection:** the arrays sized up front remove the doubling.
- **If the start from still:** ease the engine in over the first frames, as `waking` already does when the adapter connects (EngineCanvas.kt:113). That is a small visible change, to check with the user.
- **If it is slow for long drives whatever is done:** that is D45's `values.bin` (10 points a second, read in one go). Bring it into M3 only if the user agrees (Q8). Otherwise it waits for plan 3.

**Tests to add (with the fix):**
- A replay of a long synthetic drive, measured while it is read. Snapshots and line reads from a second thread never wait longer than 2 ms. The test lowers the time each one may take, not a sleep.
- A replay's rings never grow once sized.
- A snapshot at a moment already read is the same before and after the read ends.

**Files:**
- Measuring: none, or `Trace` sections in `DrivePlayer` and `DriveStore.replay`, added in P0.
- Fixing (C): `recording/DrivePlayer.kt`, `recording/StoredMessages.kt`, `live/LiveStats.kt`, `live/LineHistory.kt`, `live/TimedRing.kt`, `live/Signal.kt`.
- Clash: B changes `LiveStats.kt`, `Signal.kt` and `DrivePlayer.kt` for `CarState`. So the R fix goes in C after B merges. C must then also wait for B, not only for A. R's measuring does not wait.

**Size:** measuring, about half a day on the phone; the fix, about half a day to a day, inside C.

---

## Packages and order

| Wave | Package | Items | Size |
|---|---|---|---|
| 0 | P0 Shared bits | 7 (IsoTp, Canlog, AtomicJsonFile) | S, about half a day |
| 1 | A Asking | 1, 2 | L, about 2 days |
| 1 | B Coach | 3, 4 (EngineRun), 5, 6 | L, about 2.5 days |
| 1 | U Screens | 9, 10 | M, about 1.5 days |
| 1 | R Replay stutter (measure) | 7, D45 | S, about half a day on the phone; the fix, about 1 day, inside C |
| 2 | C Storage | 7 (the rest), R's fix | M, about 2 days; starts after A and B merge |
| 2 | G Read-only list | 8 | S, about half a day; may run in any wave |
| 3 | E Collectors | 11, 4 (CoachFiling) | M, about 1 day |

About 9 to 10 days of work, about 5 days elapsed with three worktrees. Then the independent review.

**P0 files:**
- `core/.../asking/`: IsoTp.kt (new), Asker.kt, Request.kt, ScanPlan.kt, Replies.kt, DriveQuestions.kt, RawLogMask.kt
- `core/.../scan/EngineId.kt`
- `core/.../board/SimBoard.kt`
- `core/.../files/`: Canlog.kt (new), AtomicJsonFile.kt (new), StoredFiles.kt
- `core/.../drive/`: DriveFolder.kt, DriveStore.kt
- `core/.../coach/`: SummaryStore.kt, LessonStore.kt
- `app/.../CardiagApp.kt` (the `readCanlog` import only)
- tests beside them

**A files:**
- `core/.../recording/`: BoardAsking.kt (new), ScanStates.kt (new), Recorder.kt, ScanRun.kt, DriveAsking.kt, ScanClerk.kt (state writes only), ScanState.kt
- tests: ScanRunTest, DriveAskingTest, RecorderTest, BoardAskingTest (new), ScanStateTest (new)

**B files:**
- `core/.../coach/` (all but SummaryStore and LessonStore after P0)
- `core/.../live/`: CarState.kt (new), LiveStats.kt, Signal.kt
- `core/.../drive/EngineRun.kt` (new)
- `core/.../recording/DrivePlayer.kt`
- coach and live tests
- Last task only, after A merges: `Recorder.kt` (two places: the coach field's type and Ear.onFrame)

**U files:**
- `ui/src/main/.../ui/*` and `ui/src/test/*`
- `app/.../MainActivity.kt`
- a few lines of `CardiagApp.kt` (holders, `clockText` to `Formats`)

**C files:**
- `core/.../recording/`: ClerkThread.kt (new), DriveClerk.kt, ScanClerk.kt, StoredMessages.kt
- `core/.../files/`: RawLog.kt and InfoFile.kt (new)
- `core/.../drive/`: DriveWriter.kt, DriveFolder.kt, DriveStore.kt
- `core/.../scan/`: ScanFolder.kt, ScanStore.kt
- `core/.../share/` (new): VinMask, RawLogMask, export
- `app/.../DriveShares.kt`
- tests

**G files:**
- `firmware/core/isotp.[ch]`
- `firmware/tests/`: test_isotp.c, test_guard.c, `shared/` (new)
- `firmware/README.md`
- `tools/test_canlog.py`
- `core/src/test/.../asking/RequestTest.kt` and `board/GuardCasesTest.kt` (new)

**E files:**
- `app/.../CardiagApp.kt` (owner)
- `core/.../coach/DriveCoach.kt` (`CoachLink` to `CoachFiling`)
- `core/.../recording/BoardKeeper.kt`
- new small classes in `core/.../recording` and `ui/` with their tests

**Files in more than one package, and how:**
- `Recorder.kt`: A owns it. B's last task waits for A and touches two lines.
- `ScanClerk.kt`: A (state writes), then C (`ClerkThread`). C starts after A merges.
- `CardiagApp.kt`: P0 (one import), then U (a few lines), then E (owner). Wave order keeps them apart.
- `SimBoard.kt`, `Asker.kt`, `DriveFolder.kt`, `DriveStore.kt`: P0 first, alone, before any worktree is made.
- `Coach`'s constructor and the `SummaryStore`/`LessonStore` names stay, so B never touches `CardiagApp.kt`.
- `LiveStats.kt`, `Signal.kt`, `DrivePlayer.kt`, `TimedRing.kt`: B, then C (R's fix).
- Merge order inside a wave: A, then B, then U. Rebase the later ones on the earlier. G can merge any time.

## The user's answers (2026-12-22)

- Q1, the coach's drive and the recording: **keep both for now**; decide with D58 in M4, after the fresh-user study.
- Q2, a lesson read aloud and a coach phrase: **revisit with the user study.** The user asks whether coach and lessons should be separate at all, or one a special mode of the other. M3 keeps today's behaviour and builds the speech gate so that either shape is a small step.
- Q5 and Q6: **accepted** (the coach knows the car at once; an open sheet is not restored after Android kills the app).
- Q4, storage: **share the parts**, as planned.
- Q3 goes to M4. Q7 is settled by comparing the `.uf2` files. Q8 (D45's `values.bin` in M3, easing the pistons in) waits for R's numbers.

8. **After R measures:** if long drives are still slow, should D45's `values.bin` (a decoded file per drive, 10 points a second) come into M3, or wait for plan 3? Easing the pistons in at the start of a replay is a small visible change: acceptable?

## Questions for the user (as asked)

1. **The coach's drive and the recording** (item 4). Today the coach coaches with no recording, from engine on to 2 s of silence. A recording is Record, with 60 s patience. M3 keeps both and moves the join into core. With D58, should the coach's drive become the recording? (a) keep both (recommended for M3); (b) the coach only coaches while recording; (c) a recording starts by itself when the engine starts.
2. **A lesson read aloud and a coach phrase** (item 5). They can talk over each other today. M3 keeps that. Should the coach wait while a lesson is read?
3. **One disabled look, one time format** (item 10). There are three disabled looks: grey slab, soft outline, 40 % faded. Drive titles use the phone's language for am/pm; scan titles use English; the coach's "said at" follows the phone's 12/24-hour setting. M3 keeps them all in one place. Choose one of each in M4?
4. **Storage, narrower than the review** (item 7). One clerk thread, one raw log writer, one notes file, one canlog reader and writer, one `share` package. But drive and scan writers and stores stay apart: they flush on different clocks, fail differently, and scans have claims and car files. Agreed?
5. **The coach knows the car at once** (item 3). Today it relearns the car for a moment each time the app comes back to the front. With one `CarState` it does not need to. Accept?
6. **Sheets after Android kills the app** (item 9). An open sheet is restored today; held in `Navigation`, it would not be (the place is not restored either). Accept?
7. **Firmware dead code** (item 8). Deleting `isotp_rx` should leave the `.uf2` files identical; then nothing is flashed. If they differ, call it `V1016` and flash it at the next bench session?

## Review Focus

1. A scan pressed mid-drive: the drive is saved, its asking stops (`L`), the scan opens (`O`), exactly as before.
2. "z" and BEL reach the lane asking; a refused request is `NOT_SENT`.
3. `ScanState` after: other car on Continue, storage failing, the cable pulled mid-scan, a pause before the clerk is ready.
4. The coach's findings, summaries and reviews on the three samples are byte for byte as before.
5. A lesson drive's phrases, praise and fade are as before.
6. No `0x7DF` outside `IsoTp`; no canlog parsing outside `Canlog`; no `.sp` outside `Type`.
7. Guard cases pass in C and in `SimBoard`; the service list file matches all three lists.
8. Screenshots before and after match.
9. The first 2 s of a one-hour replay show no janky frames in `gfxinfo`, and no main-thread lock contention in Perfetto.
