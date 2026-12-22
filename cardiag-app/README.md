# Cardiag

An Android app that shows a car's engine live, records every message the car sends, scans the car's modules, and coaches the driver. It connects by USB to the RP2350 adapter in [`firmware/`](../firmware). What is planned next is in [`docs/REVIEW-2026-12-22.md`](../docs/REVIEW-2026-12-22.md) (milestones M1–M7).

**It listens, and it asks, read-only (D46).** Listening is the default: the app sends the adapter `C N V L F`, none of which puts anything on the car's bus. Asking starts only when a scan runs, when a parked car's engine is checked for problems, or when a drive repeats what a scan found. Then the app sends `O` (enable transmit) and `t` requests, and the board's guard is the last word. Only services 01, 02, 03, 07, 09, 1A, 21 and 22 (D2) and 06, 0A, 18 and 19 (D52) can be asked, only of a board that answers `NCDG1` with `V1015` or newer (`BoardSession.ASKING_VERSION`; an older board is only listened to), and only to 0x7DF or to a module id in 0x700..0x7F7 that the board has not heard (see [`firmware/README.md`](../firmware/README.md)). Nothing opens a session, uses security access, writes, runs a routine or clears a code. The app has no internet and no location permission.

## The screens

The app is being rebuilt to the look approved on 2026-12-22 (D64): [`docs/design/app-lab-2026-12-22.html`](../docs/design/app-lab-2026-12-22.html) shows every screen. The live screen, the screens without the adapter and the small window are built; Coach, Lessons, History, a drive and Scan still have the look of [`website/page.html`](../website/page.html).

- **The live car** (`LiveScreen`, D64). A caption and one sentence (`LiveWords`: the most pressing first, from a cable that came out, to the coach's words, to the engine check), the engine, a thin line of its speed with a flag at each marked moment, and a row: **Scan**, **History**, **Coach**, **Record**. No numbers. Record opens the row into the bar (`Pen`, `RecordRow`): Stop, Mark moment, the time. Every part keeps its place and size in every situation: `LiveSizes` works them out from the window and the text size alone. A small arrow after the sentence means it can be tapped. With the adapter connected the phone does not dim.
- **Without the adapter** (`HomeBody`): always the drawing of where the adapter goes. A car it can't read shows what works instead of an engine.
- **History** (`DrivesScreen`) lists past drives, each with its shape and, since D56, one grey line from its `coach.json`: the coach's headline or the lesson review's. Pressing a drive plays it on the same screen as the live car (`ReplayScreen`, with `SeekBar`). Drives can be shared and played whether or not the adapter is connected.
- **Scan** opens the list of scans (`ScansScreen`, D54) with **New scan session**. A session (`ScanScreen`) is shown as three steps: Check the car, Find modules, Read each module. Each step pauses and plays in place. **Long sweep** is a separate, optional step, only started on purpose, once step 3 is done and with the engine running. A stopped scan can be continued only on the same car (VIN, else car key). When the link to the board drops, the app says which way (`LinkEnd`) and waits for the user to press play. `ScanText.kt` alone decides the words.
- **Lessons** (`LessonsScreen`, `LessonScreen`, D48) open from the Coach sheet: six lessons, each learn, practise, review. A lesson's example plays only with no adapter connected.
- **Coach** opens its sheet (`CoachSheet`, D47): on or off, Silent, Rare or Often (the default), and the lesson chosen or being practised, with "Stop the lesson". After a drive the engine-off line opens the summary (`SummarySheet`) or, after a lesson, one review sheet (`ReviewSheet`) with the rest of the drive under it.
- **Picture-in-picture** (`PipScreen`): when another app comes to the front, the live screen shrinks to the recording time and the coach's last words, or what failed.

`Navigation` alone knows where the user is (`Place`: the car; History, Scans or Lessons one step deeper; a drive, a scan session or a lesson one deeper still) and moves one step at a time, so Back can never land anywhere else. `CarScreen` holds what the live car and a past drive have in common; `LiveScreen` and `ReplayScreen` add what stands above and below it; `Bars.kt` holds the margins and the top bar every screen shares.

The engine moves by the car's profile: its firing order, which also gives the number of cylinders, decides when each one fires and how fast the air in the shared pipe moves (D43). The drawing has room for four cylinders and refuses any other number.

## Modules

| Module | What it knows | Depends on |
|---|---|---|
| `:core` | The adapter's protocol, the car, asking, scans and drives on storage, live values, the coach and lessons. Plain Kotlin, no Android. | nothing |
| `:ui` | The screens, where the user is, and the engine drawing. Compose, no logic about messages or files. | `:core` |
| `:app` | Android: USB, the recording service, motion sensors, the microphone, the voice, sharing, and putting it all together. | `:ui`, `:core` |

The compiler enforces this: `:core` cannot see Android, and `:ui` cannot see USB or services.

In `:core` (`dev.cardiag.*`):

| Package | Job |
|---|---|
| `board` | Bytes to messages (`SlcanParser`), identifying and reading an adapter (`BoardSession`, which returns how the link ended as `LinkEnd`), the port (`BoardPort`; `QueuedPort` keeps reading while it sends, over a `Wire`), a pretend board (`SimBoard`) |
| `car` | What the bytes of one car mean, and its engine's firing order (`CarProfile`, read from [`verna.json`](core/src/main/resources/verna.json)); which car this is (`CarCheck`) |
| `asking` | Read-only questions: `Request`, `Replies` (answers from any module), `Asker`; what a scan asks (`ScanPlan`, `ModuleQuestions`, `LongSweep`); what a drive keeps asking (`DriveQuestions`, `Backoff`) |
| `check` | What the engine says about problems (D63, D64): the questions and the verdict (`EngineQuestions`), codes out of replies (`CodeList`), their plain names (`CodeNames`, from `trouble-codes.json`; a code without a sure meaning has none), and the last check on storage (`CheckStore`) |
| `scan` | Scans on storage in `scans/`: `ScanStore`, `ScanFolder`, `ScanInfo`, `ScanStatus` |
| `drive` | When a recording starts and ends (`DriveLifecycle`), when the coach's drive does (`EngineRun`), and its files (`DriveStore` for all, `DriveWriter` for the one being recorded, `DriveFolder` for their format, `DriveInfo` for `drive.json`) |
| `files` | What drives and scans keep alike: the notes (`InfoFile` for `drive.json` and `scan.json`), atomic writes, the raw log's format (`Canlog`) and the raw log being written in parts (`RawLog`, over the functions in `StoredFiles.kt`) |
| `share` | What goes into a share: the VIN blanked (`VinMask`, `RawLogMask`), the drive and scan zips (`Zips.kt`), a drive shared with its car's meanings (`DriveStore.share`) and the file's name (`ShareName`) |
| `live` | The car as its messages tell it (`CarState`: is it the car in the profile, and its seven values), the counts and the newest values the screen shows (`LiveStats`), the engine line (`LineHistory`) and its flags: together the `Instruments` the screen is drawn from |
| `coach` | Judges the driving (D47): moments from the car (`CarState`, heard as a `CarListener`) and the phone (`Motion`), the detectors, 32 rules from [`coach-rules.json`](core/src/main/resources/coach-rules.json) (`RuleBook`; two are lesson-only), when it may speak (`SpeechGate`, with a `CoachPolicy` or a `LessonPolicy`), what a drive came to (`DriveOutcome`), the summary (`CoachSummary`, `SummaryStore`), the tallies the next drive is compared with (`LastDriveStore`) and what a drive keeps (`DriveCoach`). Lessons (D48): `LessonBook` from [`lessons.json`](core/src/main/resources/lessons.json), `LessonReview`, `LessonStore`. `Coach` joins them |
| `words` | What the driver says after a long press: one listening from start to end (`WordTaker`), and telling from the sound alone when they have finished (`SpeechEnd`) |
| `recording` | Joins them: `Recorder` reads, `DriveClerk` writes (on a `ClerkThread`, as `ScanClerk` does), `BoardKeeper` decides when the adapter is open, `DriveLibrary` lists past drives and `DrivePlayer` plays one; `ScanRun` asks and `ScanClerk` writes a scan, `ScanState` is what the screen shows, `ScanPress` holds a press of Scan until it is used or dropped, `ScanLibrary` lists scans; `DriveAsking` asks during a drive; `CheckRun` asks a parked car's engine once whether it keeps problems, and `CheckClerk` keeps the answer |

In `:ui` (`dev.cardiag.ui`): the screens named above, with `engine/` for the drawing (`EnginePainter`, `EngineCanvas`, `EngineMotion`, `GasDots`).

In `:app`: `dev.cardiag.app` (`CardiagApp`, `MainActivity`, `RecordingService`, `DriveShares`), `dev.cardiag.usb` (`UsbBoards`, `UsbCdcWire`), `dev.cardiag.motion` (`MotionLog`), `dev.cardiag.words` (`PhoneMicrophone`) and `dev.cardiag.voice`. `PhononVoice` speaks the coach's phrases with Phonon 31M (voice Lottie), on the phone and with no internet. The engine and model are not in git. Run [`tools/phonon.sh`](tools/phonon.sh) once before building; it needs Rust (with the `aarch64-linux-android` target) and the Android NDK. A new clone or worktree has neither `app/phonon/` nor `app/src/main/jniLibs/`; without both, `checkVoice` stops the build, because the app would only be silent.

## How a message travels

```
adapter --USB--> board reader thread --> LiveStats --(one snapshot per drawn frame)--> screen
                                    |--> Coach --(a phrase now and then)--> voice
                                    \--> DriveClerk's queue --> clerk thread --> storage
```

- **The reader thread** owns the adapter. It never touches storage or the screen.
- **The coach** hears every real message on the reader thread, whether or not a drive is being recorded, and never a lesson example's. It turns them into moments, runs its rules, and decides when to speak. The voice is called outside its lock and answers on its own thread. One coach drive runs from the engine turning to the messages stopping for over 2 seconds. Its summary is kept in `coach-summary.json` in the app's files until the next drive starts, and in the drive's `coach.json` (D56). A drive that begins under ten minutes after the last (the cable pulled, another app in front) gets its own summary but is the same trip: what was said and what was found carry over, as long as the app stays open. How often each habit showed over the trip is kept in `last-drive.json`, so the next trip can be told it did better.
- **What the coach says** is advice, praise, or a reminder; `Kind` in `RuleBook.kt` says which a rule gives, and which findings are only for the summary (quick pull-aways, fast bends, braking in a bend). At Often it says at most one line a minute, at Rare one in ten minutes, from the same points. A point waits five minutes before it comes again and is said three times a drive at most. When praise and advice both wait, it takes the kind not said last. Praise goes stale after 20 seconds, advice after 30, a "back there" remark after 60. One event never gets both: `Events` counts the slowings, changes of gear, pull-aways and cruises, a rule's `about` names those it judges, and a fault drops the praise for the event it was found in. Each wording of a point is used before any comes again. Only `SpeechGate.quiet` and `SpeechGate.standstill` let it speak. All limits are first guesses in `coach-rules.json`; [`coach-lines-2026-12-22.md`](../docs/research/coach-lines-2026-12-22.md) shows every line it says on the sample drives, written by `CoachLinesTest`.
- **Lessons** sit on top of the coach. During a lesson drive only that lesson's rules speak, on a schedule that fades as the driver gets it right; on Silent nothing does, and the review still comes. One record per lesson, and the last review, are kept in `lessons.json` in the app's files.
- **The clerk thread** owns the drive. Everything that decides about a drive reaches it, in order, through one queue, so it needs no locks. It rests 50 ms between handfuls of messages instead of waking for each. If storage falls about 20 seconds behind, messages are given up and the gap is written into the drive.
- **The words thread** lives only while the driver is being listened to. It owns the microphone and hands the finished sound to the clerk. If that cannot be saved, the drive goes on.
- **The main thread** runs `BoardKeeper`, which opens the adapter while the app is in front, a drive is being recorded or the car is being scanned, never twice, and again by itself if it stops answering.
- **The screen never hears of a single message.** `EngineState` takes one snapshot per frame and is read only while drawing, so a frame recomposes and lays out nothing. Words are looked at five times a second, and each piece of the screen is rebuilt only when its own words change.

**Playing a past drive.** `DrivePlayer` reads the raw log once, on a thread of its own, through the same `LiveStats` and `LineHistory` as live messages. Live, these remember a few seconds; for a past drive they forget nothing, so any moment can be shown at once. It plays from the start while the rest is still being read. Time passes only as frames are drawn.

`EnginePainter` draws on a plain Android canvas and reuses its paints, paths and arrays.

## Asking

`Request` is one read-only question and can only be made for the allowed services. `Asker` sends one at a time and settles it on its reply (`Replies` puts multi-frame answers together from any module). A request the board refused, or one to an id the car uses, is stored as `NOT_SENT`, never as a silence (D61).

`ScanPlan` decides a scan's order: a first check; the sweep for modules (`01 00`, `1A 80` and `22 F190` at each unheard id); then each module's questions (`ModuleQuestions`): 01, 02, 03, 07, 09, 1A and 21, then 06, 0A, 18 and 19 (with `19 04` and `19 06` for each code of the `19 02` reply, at most 32), and last the Mode 22 probe. The 0000–FFFF Mode 22 sweep is `LongSweep`, asked only when the user starts it (D54).

`DriveQuestions` is what a drive keeps asking: the Mode 21 and 22 blocks and Mode 01 PIDs that answered in the car's scans, except identification blocks, support lists and any block that held the VIN. Drives never ask 02, 03, 06, 07, 09, 0A, 18, 19 or 1A. `Backoff` slows down any question the car stops answering. `DriveAsking` runs it during a drive, beside the recording, and its counts go into `drive.json` (`asking`).

`CheckRun` runs on plugging in, for the known car only: once its ids are settled and it has stood still for 3 seconds, the engine (7E0) is asked 01 01, 03, 07, 0A and 18 00 FF 00. A reply that never came, or a "not now", is asked for once more. Every go starts over, at most three times; a car not heard for over a minute counts as plugged in anew. "No problems" needs 03 and 07 answered in full, 0A and 18 in full or refused for good, and the engine's own light off and count at 0. Anything less is "couldn't check", never "fine". A scan takes the board from it; a drive lends it the board and goes on after. The raw log of a drive being recorded keeps it all.

## On storage

All under the app's private files: `drives/`, `scans/`, `lessons.json`, `coach-summary.json`, `last-drive.json` and `engine-check.json` (the last finished engine check; no VIN, never shared).

**A drive** is one folder in `drives/`: `drive.json`, `raw-0.log.gz` (then `raw-1` and so on after each pause), `marks.jsonl`, `motion.csv`, `words-<time of the mark>.wav` for each time the driver spoke, `coach.json` once the coach has said how the drive went (D56), and `shape.bin`, which can always be made again. The raw log holds both what the car broadcast and what was asked and answered, in `tools/canlog.py`'s format. Everything reaches storage every five seconds. After a crash the app reads a log up to its last flush and closes the drive properly on the next start.

**A scan** is one folder in `scans/`: `scan.json`, `results.csv` (one row per answer), `results-set-aside.csv` (rows a continued scan could not place, kept byte for byte; D54), `raw-N.log.gz` (everything on the bus during the scan) and `vin.txt` (on the phone only). A car's file is `scans/car-<key>.json`. A car is matched by its broadcast ids: the same car if the sets overlap by a Jaccard score of 0.8 or more.

## Sharing

Android's share menu is the only way anything leaves the phone (`DriveShares`, which keeps only Android's part: the cache folder, `FileProvider` and the intent). Each share is one zip, made in core's `share` package, with the VIN blanked wherever it appears (`VinMask`, `RawLogMask`, which also catch a VIN split over several frames).

| Share | Contains | Left out |
|---|---|---|
| A drive | `raw.log` (the car's broadcasts and the diagnostic ids 0x700..0x7FF that were asked and answered), `drive.json`, `marks.jsonl`, `motion.csv`, `coach.json`, and for the known car `signals.json` (what its bytes mean and how sure that is) | the `words-*.wav` sound |
| A scan | `scan.json`, `results.csv`, `results-set-aside.csv`, `raw.log` | `vin.txt`; a scan still being written is never shared |

## Build and test

```bash
./gradlew test
./gradlew :app:assembleDebug
```

The debug and benchmark builds contain a stage that opens the app on a pretend adapter playing a real drive. `--ef speed 2` plays it twice as fast, `--ez stranger true` pretends to be another car, and `--ez answers true` a board that can ask, on a parked car that answers a scan and an engine check. `--es problems P0401,P1188` gives its engine stored problems and `--ez noAnswer true` makes it silent about them. `--el unplug 45000` pulls the cable after 45 seconds, `--el replug` pushes it back, and `--es show <state>` holds the live screen in one state (`StillActivity`):

```bash
adb shell am start -n dev.cardiag/dev.cardiag.stage.StageActivity --ef speed 2
```

Use the `benchmark` build for timing; a debug build is several times slower.

## Another car

`CarCheck` recognises the car in `verna.json` by its message types. Any other car is recorded, shown and can be scanned, but nothing is read out of its broadcast bytes (D40). To read a second car, add a profile beside `verna.json` and let `CarCheck` choose between them. A test fails if anything else in the code mentions the car or one of its message ids. D55 plans standard Mode 01 values for every car; not built.

## Known limits

- Only engine speed is confirmed. Speed, effort, pedal, temperature and voltage are likely; `verna.json` says why.
- The car's name is not shown (D41).
- A car the app does not recognise is drawn with the Verna's profile: its four cylinders and red line. Harmless while its engine stands still (D40).
- The adapter works only at 500 kbit/s. Some cars send little or nothing at the OBD port unless asked; a scan is how the app finds out.
- The engine check and the new live screen have not been tried on the car. The answers the car gave on 2026-12-22 would read as "No engine problems".
- Asking has run on the car once: the first scan, 2026-12-22, with firmware `V1014`, found four modules and stopped on a link drop. The current app and `V1015` have not been tried on the car. The coach and lessons have not been tried on a drive.
- Timed on one phone (CPH2649, OnePlus) on 2026-12-20. The app can draw 120 frames a second there, but the phone allows that only for about 2.5 seconds after a touch; then its own idle rule (`OTI: handleIdle` in the system log) holds the app to 60. Android's "Show refresh rate" overlay may still read 120; count the app's frames (`dumpsys gfxinfo`) instead.
- With a font size above 125 %, the words inside the drawing stop growing.
