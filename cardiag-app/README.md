# Cardiag

An Android app that shows a car's engine live and records every message the car sends. It connects by USB to the RP2350 adapter in [`firmware/`](../firmware). Part 1 of five ([roadmap](../docs/superpowers/plans/2026-12-19-cardiag-roadmap.md)).

**It listens, and it asks, read-only (D46).** Listening is the default: the app sends the adapter `C N V L F`, none of which puts anything on the car's bus. Asking starts only when a scan runs or a drive repeats what a scan found. Then the app sends `O` (enable transmit) and `t` requests, and the board's guard is the last word. Only services 01, 02, 03, 07, 09, 1A, 21 and 22 (D2) and 06, 0A, 18 and 19 (D52) can be asked, and only of a board at `V1014` or newer (an older one is only listened to), only to 0x7DF or to a module id in 0x700..0x7F7 that the board has not heard (see [`firmware/README.md`](../firmware/README.md)). Nothing opens a session, uses security access, writes, runs a routine or clears a code. The app has no internet and no location permission.

## The screen

One screen, grey and still until the adapter is connected, then alive: the engine, its speed line, three numbers and a sentence. Past drives are a list one step deeper, opened by the clock at the top (D41). How it looks and moves is defined by [`website/page.html`](../website/page.html); the drawing code follows it formula by formula. Past drives can be shared and played whether or not the adapter is connected.

The **Scan** icon beside the clock opens the Scan screen (D46, D49), also one step deeper than the car. Opening it asks for a scan, which starts as soon as the car allows it; a car the app does not know is asked "parked?" and "engine running?" first. Its paper is the recorder brought back: the car's own messages above (`RecorderStrip`), and below a row per module with a tick per 60 ms of paper (`AskedStrip`), both read once a frame. `ScanText` alone decides the words. Earlier scans of the car are listed under it with Share, never the scan being written.

**A scan** starts on the first press of the button in the Scan screen, not on opening it. Paused and done scans open on their result. The scan asks every module it finds everything D2 allows: all of 1A and 21, the lists in 01 and 09, and Mode 22 ids where a probe shows that 22 exists. It is read-only, one question at a time, and it can be paused and continued. See [the design](../docs/superpowers/specs/2026-12-21-car-scan-design.md).

Pressing a past drive plays it on the same screen as the live car, one step deeper than the list. The sample drive is also one step deeper than the car, with "← Sample drive" in place of the status. `Navigation` alone knows where the user is (the car, the list, or a drive being played) and moves one step at a time, so Back can never land anywhere else. `CarScreen` holds everything the live car and a past drive have in common, `LiveScreen` and `ReplayScreen` add what stands above and below it, and `Bars.kt` holds the margins, the top bar and its icons that every screen shares. With the adapter connected the phone does not dim.

The engine moves by the car's profile: its firing order, which also gives the number of cylinders, decides when each one fires and how fast the air in the shared pipe moves (D43). The drawing has room for four cylinders and refuses any other number.

## Modules

| Module | What it knows | Depends on |
|---|---|---|
| `:core` | The adapter's protocol, the car, drives on storage, live values, when to record. Plain Kotlin, no Android. | nothing |
| `:ui` | The screens, where the user is, and the engine drawing, moved by the car's firing order. Compose, no logic about messages or files. | `:core` |
| `:app` | Android: USB, the recording service, sensors, sharing, and putting it all together. | `:ui`, `:core` |

The compiler enforces this: `:core` cannot see Android, and `:ui` cannot see USB or services.

In `:core`:

| Package | Job |
|---|---|
| `board` | Bytes to messages (`SlcanParser`), identifying and reading an adapter (`BoardSession`), a pretend one (`SimBoard`) |
| `coach` | Judges the driving: moments from the car and the phone, ten rules from [`coach-rules.json`](core/src/main/resources/coach-rules.json), when it may speak, the summary |
| `car` | What the bytes of one car mean, and its engine's firing order, read from [`verna.json`](core/src/main/resources/verna.json) |
| `drive` | When a drive starts and ends (`DriveLifecycle`), and its files (`DriveStore` for all, `DriveWriter` for the one being recorded, `DriveFolder` for their format) |
| `live` | The newest values (`LiveStats`), the engine line and its flags: together the `Instruments` the screen is drawn from |
| `words` | What the driver says after a long press: one listening from start to end (`WordTaker`), and telling from the sound alone when they have finished (`SpeechEnd`) |
| `recording` | Joins them: `Recorder` reads, `DriveClerk` writes, `BoardKeeper` decides when the adapter is open, `DriveLibrary` lists past drives and their lines, `DrivePlayer` plays one; `ScanRun` asks and `ScanClerk` writes scans, with `ScanState` for what the screen shows, `ScanWish` for when a press of Scan starts one, and `ScanLibrary` to list them; `DriveAsking` asks during a drive |
| `asking` | Read-only questions: `Request`, `Replies` (answers from any module), `Asker`, `ScanPlan` and `ModuleQuestions` (what a scan asks, in order), `DriveQuestions` and `Backoff` (what a drive keeps asking), `VinMask` and `RawLogMask` (the VIN blanked in shares) |
| `scan` | Scans on storage in `scans/` beside the drives: `ScanStore`, `ScanFolder`, `ScanWriter`, `ScanInfo` |
| `files` | What drives and scans keep alike on storage: one `Json` for the notes, atomic writes, and the raw log in parts (`StoredFiles`) |

In `:app`, the coach's voice is `dev.cardiag.voice`: `PhononVoice` speaks the coach's phrases with Phonon 31M (voice Imogen), on the phone and with no internet. The engine and model are not in git. Run [`tools/phonon.sh`](tools/phonon.sh) once before building; it needs Rust (with the `aarch64-linux-android` target) and the Android NDK.

## How a message travels

```
adapter --USB--> board reader thread --> LiveStats --(one snapshot per drawn frame)--> screen
                                    |--> Coach --(a phrase now and then)--> voice
                                    \--> DriveClerk's queue --> clerk thread --> storage
```

- **The reader thread** owns the adapter. It never touches storage or the screen.
- **The coach** hears every real message on the reader thread, whether or not a drive is being recorded, and never the sample drive's. It turns them into moments, runs its rules on them, and decides when to speak. The voice is called outside its lock and answers on its own thread. One coach drive runs from the engine turning to the messages stopping for over 2 seconds; then its summary is kept in one small file until the next drive starts.
- **Lessons** (D48) sit on top of the coach: six lessons, each learn, practise, review, started from the Lessons button in the live screen's row. Their texts, rules and review sentences are in [`lessons.json`](core/src/main/resources/lessons.json). During a lesson drive only that lesson's rules speak, on a schedule that fades as the driver gets it right, and one record per lesson, and the last review, are kept in `lessons.json` in the app's files. The review compares it with last time, and the example clips play only with no adapter connected.
- **Picture-in-picture.** When another app comes to the front, the live screen shrinks to a small window with about 30 seconds of the engine-speed line, the rpm and effort, and the speaker icon, so the coach carries on.
- **The clerk thread** owns the drive. Everything that decides about a drive reaches it, in order, through one queue, so it needs no locks. It rests 50 ms between handfuls of messages instead of waking for each. If storage falls about 20 seconds behind, messages are given up and the gap is written into the drive.
- **The words thread** lives only while the driver is being listened to. It owns the microphone, and hands the finished sound to the clerk. If that cannot be saved, the drive goes on.
- **The main thread** runs `BoardKeeper`, which opens the adapter while the app is in front, a drive is being recorded or the car is being scanned, never twice, and again by itself if it stops answering.
- **The screen never hears of a single message.** `EngineState` takes one snapshot per frame and is read only while drawing, so a frame recomposes and lays out nothing. Words are looked at five times a second, and each piece of the screen is rebuilt only when its own words change. Colours are read only while drawing.

**Playing a past drive.** `DrivePlayer` reads the raw log once, on a thread of its own, through the same `LiveStats` and `LineHistory` as live messages. Live, these remember a few seconds; for a past drive they forget nothing, so any moment can be shown at once. It plays from the start while the rest is still being read. Time passes only as frames are drawn, so it never runs on unseen.

`EnginePainter` draws on a plain Android canvas and reuses its paints, paths and arrays. Dots go out in batches, and the cylinder walls and their hatching are drawn once and reused.

## Asking

`Request` is one read-only question and can only be made for the allowed services. `Asker` sends one at a time and settles it on its reply (`Replies` puts multi-frame answers together from any module). `ScanPlan` decides the order of a scan: the first check, the sweep for modules (`01 00`, `1A 80` and `22 F190` at each unheard id), then each module's questions (`ModuleQuestions`; since D52, 06, 0A, 18 and 19, with 19 04 / 19 06 for each code of the 19 02 reply, at most 32, come after 21 and before the Mode 22 probe and its sweep). Drives never ask 02, 03, 06, 07, 09, 0A, 18, 19 or 1A. `DriveQuestions` is what a drive keeps asking for: the blocks that answered in the car's scans, with `Backoff` slowing down any question the car stops answering. `DriveAsking` runs it during a drive, beside the recording.

## Scans on storage

One folder per scan under `scans/<id>/`: `scan.json`, `results.csv` (every answer), `results-set-aside.csv` (answers that could not be matched to a question), `raw-N.log.gz` (everything on the bus during the scan, in `canlog.py`'s format) and `vin.txt` (the car's number, on the phone only). A car's file is `car-<key>.json`. A car is matched by its broadcast ids: the same car if the sets overlap by a Jaccard score of 0.8 or more, so the scans of one car are listed together. `ScanWriter` writes the scan being recorded, `ScanStore` lists and opens them, and `ScanFolder` holds the format.

**Sharing** works on a scan or a drive and packs it into one zip. The VIN is masked everywhere it can appear (`VinMask`, `RawLogMask`, which also stream through the raw log and catch a VIN split over several frames); `vin.txt` is never shared. A scan that is still being written is never shared. A drive's share carries the asked replies too.

## Drives on storage

One folder per drive in the app's private storage: `drive.json`, `raw-0.log.gz` (more after a pause), `marks.jsonl`, `motion.csv`, `words-<time of the mark>.wav` for each time the driver spoke, and `shape.bin`, which can always be made again. The raw log is in `tools/canlog.py`'s format. Everything reaches storage every five seconds. After a crash the app reads a log up to its last flush and closes the drive properly on the next start.

**Sharing** packs a drive into one zip: every message the car broadcasts by itself, the notes, the motion readings, and for the car it knows, `signals.json`, which says what the bytes mean and how sure that is. The sound of the driver's words is left out.

## Build and test

```bash
./gradlew test
```

```bash
./gradlew :app:assembleDebug
```

The debug and benchmark builds contain a stage that opens the app on a pretend adapter playing a real drive; `--ef speed 2` plays it twice as fast, and `--ez stranger true` pretends to be another car, and `--ez answers true` a board that can ask, on a parked car that answers a scan:

```bash
adb shell am start -n dev.cardiag/dev.cardiag.stage.StageActivity --ef speed 2
```

Use the `benchmark` build for timing; a debug build is several times slower.

## Another car

`CarCheck` recognises the car in `verna.json` by its message types; any other car is recorded and shown, but nothing is read out of its bytes (D40). To read a second car, add a profile beside `verna.json` and let `CarCheck` choose between them. A test fails if anything else in the code mentions the car or one of its message ids.

## Known limits

- Only engine speed is confirmed. Speed, effort, pedal, temperature and voltage are likely; `verna.json` says why.
- The car's name is never shown: an adapter that only listens cannot ask for it (D41).
- A car the app does not recognise is drawn with the Verna's profile: its four cylinders and red line. Harmless while its engine stands still (D40), but it will matter once a second car can be read.
- The adapter works only at 500 kbit/s. Some cars send little or nothing at the OBD port unless asked; a scan is how the app finds out. Scans and asking are built and tested against a pretend car only: not yet flashed, installed or tried on a real car (2026-12-21).
- Timed on one phone (CPH2649, OnePlus) on 2026-12-20. The app can draw 120 frames a second there, but the phone only allows that for about 2.5 seconds after a touch. Then its own idle rule (`OTI: handleIdle` in the system log) holds the app to 60, although the app still asks for 120. The panel itself often stays at 120, so Android's "Show refresh rate" overlay reads 120 while the app draws 60; count the app's frames (`dumpsys gfxinfo`) instead. In 12 alternating 8-second runs, the Engine and Recorder pages (before D41) drew about 60 a second untouched and 120 a second touched, with no late frame. Charging makes no difference. When timing, keep touches the same between runs: a run that mixes the two gives a number in between. No run was longer than about 45 seconds.
- With a font size above 125 %, the words inside the drawing stop growing.
