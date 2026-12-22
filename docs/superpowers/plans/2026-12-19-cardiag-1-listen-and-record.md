# Cardiag 1: Listen and Record Implementation Plan

**Status (2026-12-22):** built (D36, 2026-12-19), then partly superseded. The checkboxes below were not kept up to date; do not read them as a record of what was done.
- **Tasks 1–7:** built. The real board was recognised on the phone (D36), and drives have since been recorded in the car (D37).
- **Task 8:** built, then changed. The Engine/Recorder pager and tabs were removed by D41; the button's "Something felt off" became "Mark moment" (D41); "The parked check unlocks the rest" no longer applies (the scan's first check took its place, D46).
- **Task 9:** built, then removed. D37 made the app one screen with no Home. `DemoDrive` was replaced by sample drives cut from real drives (D37), which D59 now plans to remove (not built). Home's "Do the parked check first" went with it.
- **Task 10:** steps 2 (rough handling) and 3 (force-stop) have no recorded result. Step 5 (listening in the car) was done with the first real drives (D37).
- The file layout under "Files" is out of date: the app is split into `:core`, `:ui` and `:app` (D36), and `RecorderPaper`, `HomeScreen` and `DemoDrive` no longer exist.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Android app that wakes when the RP2350 board is plugged in, shows the approved live screen from broadcast traffic alone, and records drives that survive a crash or a pulled cable.

**Architecture:** One reader thread owns the board and pushes frames into a recorder and a statistics object. The screen never sees frames: it reads one immutable snapshot per drawn frame. Everything that can be plain Kotlin is, and is tested on the computer against a simulated board that replays a real capture.

**Tech Stack:** Kotlin 2.4.0, Compose BOM 2026.06.00, Material 3, AGP 9.2.1 (as in `elm-check/`), kotlinx-serialization-json 1.11.0, JUnit 4.13.2. USB through Android's own `UsbManager`; no serial library.

**Spec:** `docs/superpowers/specs/2026-12-19-cardiag-app-design.md`. Roadmap: `docs/superpowers/plans/2026-12-19-cardiag-roadmap.md`.

## Global Constraints

- **Read-only (D2). In this plan the app never asks the car anything.** The only bytes it may write to the board are `C\r`, `N\r`, `V\r`, `L\r` and `F\r`. Never `O` or `t`.
- Project in `cardiag-app/`, package and application id `dev.cardiag`, app name `Cardiag`. minSdk 26, targetSdk 36, compileSdk 37, JVM 17.
- No `INTERNET` and no location permission, ever.
- Must keep up with 2,000 frames a second without loss.
- Flush to storage at least every 5 seconds. Nothing is deleted automatically.
- A "likely" value may move the drawing but is never shown as a number.
- Look and copy come from `docs/design/approved/`. The HTML there is the reference for every size, colour and formula; do not restyle.
- Touch targets at least 48 dp. Edge to edge. System Back works. Respect the system's "remove animations" setting.
- English only. Dates and numbers use the phone's locale.
- All recorded times come from one monotonic clock; wall-clock time is stored once per drive.

## Review Focus

1. The phone's clock or time zone changes during a drive: the recording's times must not jump. (Task 5)
2. A frame line is split across two USB reads, or a reply arrives in the middle of traffic: nothing is lost or misread. (Task 2)
3. The app is killed mid-drive: the drive is still there on the next start, readable up to the last flush. (Task 5)
4. The board is plugged in when the app is already open, or is unplugged and replugged quickly: one reader only, never two. (Task 7)
5. The screen is rotated, the theme changes, or the app goes to the background while recording: the recording carries on untouched. (Task 7: `Recorder` lives outside the activity and its tests use no activity; Task 10 checks it on the phone)

## Setup that needs the user's yes

Approving this plan approves these three things:
- **Local git:** `git init` in the project folder, so each task can be committed and reviewed. Nothing is pushed anywhere. `captures/`, `*/build/` and `local.properties` are ignored. The car's VIN must never enter git. It is in `docs/reports/2026-12-12-scan1.csv`, `-scan1.txt` and `-clone-run2` to `-run4.txt`, so `docs/reports/` is ignored too, and in `tools/test_canlog.py`, where it is replaced with a made-up one before the first commit. Search for it again before that commit, and never print it.
- **Fonts:** downloading Barlow (400, 500, 600) and Barlow Condensed (500, 600), five `.ttf` files of roughly 100 KB each, and their licence (SIL Open Font License) from `github.com/google/fonts`. They are bundled because the app has no internet.
- ~~**Installing** test builds of `dev.cardiag` on the user's connected phone. ELM Check is not touched.~~ **Withdrawn by the user on 2026-12-19: do not use the phone.** Phone steps run on an emulator; the speed test and real-board checks stay open until the user allows the phone again.

## Files

```
cardiag-app/app/src/main/
  AndroidManifest.xml, res/xml/board_filter.xml, res/font/*.ttf
  assets/verna.json                  everything specific to the car
  assets/demo.log.gz                 canlog capture can-20261218-232009.log, gzipped
  java/dev/cardiag/
    board/SlcanParser.kt             bytes -> frames and replies
    board/BoardPort.kt               the interface to a board
    board/BoardSession.kt            identify, go listen-only, read loop
    board/SimBoard.kt                a pretend board
    board/UsbCdcPort.kt              the real one (Android)
    car/CarProfile.kt                loads verna.json, reads signals
    drive/DriveLifecycle.kt          when a drive starts, pauses, ends
    drive/DriveFiles.kt              one folder per drive; crash-safe
    drive/MotionLog.kt               10 Hz motion readings (Android)
    live/LiveStats.kt                counts and the latest snapshot
    live/DemoDrive.kt                the scripted trip
    app/Recorder.kt                  joins board, stats and drive
    app/RecordingService.kt          foreground service
    app/MainActivity.kt, app/CardiagApp.kt
    ui/Paper.kt                      colours, type, grain
    ui/engine/EngineMotion.kt        crank, valves, heat; plain maths
    ui/engine/GasDots.kt             the moving dots; plain maths
    ui/engine/EngineDrawing.kt       draws them
    ui/engine/EngineLine.kt          the speed line
    ui/RecorderPaper.kt              the 17-row strip
    ui/LiveScreen.kt, ui/HomeScreen.kt
cardiag-app/app/src/test/java/dev/cardiag/…   one test file per plain-Kotlin file
```

---

### Task 1: Project that opens on paper

**Files:**
- Create: `cardiag-app/` Gradle files copied from `elm-check/` (wrapper, `gradle.properties`, `settings.gradle.kts`, version catalogue), `AndroidManifest.xml`, `app/MainActivity.kt`, `ui/Paper.kt`, `res/font/`
- Create: `.gitignore` at the project root
- Test: `app/src/test/java/dev/cardiag/ui/PaperTest.kt`

**Interfaces:**
- Produces: `data class PaperColors(paper, ink, soft, rule, metal, red, air: Color)`; `val Day: PaperColors`, `val Night: PaperColors`; `@Composable fun CardiagTheme(night: Boolean = isSystemInDarkTheme(), content)`; `LocalPaper: ProvidableCompositionLocal<PaperColors>`; `val Barlow: FontFamily`, `val BarlowCondensed: FontFamily`; `fun PaperColors.heat(amount: Float): Color` (ink to red, 0..1); `@Composable fun Modifier.paperBackground(): Modifier`.

- [ ] **Step 1: Set up.** `git init`, write `.gitignore` (`captures/`, `docs/reports/`, `build/`, `.gradle/`, `local.properties`, `.idea/`, `firmware/host-build/`, `firmware/build-*/`), copy the Gradle setup with the new names, add the serialization plugin (version 2.4.0) and library, download the five fonts and `OFL.txt`. Replace the VIN in `tools/test_canlog.py` and run `python3 -m unittest test_canlog` in `tools/`; expected: 17 tests pass or more. Then commit the existing project, as its own commit, before adding the app.
- [ ] **Step 2: Write the failing test**

```kotlin
class PaperTest {
    @Test fun dayIsPaperNotWhite() = assertEquals(Color(0xFFECE7DB), Day.paper)
    @Test fun nightValues() { assertEquals(Color(0xFF121617), Night.paper); assertEquals(Color(0xFFDFE2D8), Night.ink); assertEquals(Color(0xFFF0553A), Night.red) }
    @Test fun heatGoesFromInkToRed() { assertEquals(Day.ink, Day.heat(0f)); assertEquals(Day.red, Day.heat(1f)) }
}
```

- [ ] **Step 3: Run it.** `cd cardiag-app && ./gradlew testDebugUnitTest --tests '*PaperTest'`. Expected: compilation fails, `Day` is unresolved.
- [ ] **Step 4: Implement `Paper.kt`.** Day: ink `14181A`, soft `48483F`, rule `B8B2A2`, metal `CFC9B9`, red `D9381E`, air `4D7690`. Night: soft `A3ABA6`, rule `363D3E`, metal `283032`, air `7FA9C2`. `paperBackground()` draws one 256-px tile, made once per theme by mixing paper with noise as in the approved HTML's grain at 30 %, as a repeating shader. Night has no grain. No blend layer.
- [ ] **Step 5: Show it.** `MainActivity` is edge to edge and shows "Cardiag" in Barlow Condensed on the paper.
- [ ] **Step 6: Run the test, build, install.** `./gradlew testDebugUnitTest installDebug`. Expected: pass; `adb exec-out screencap -p` shows the paper in day and, after `adb shell cmd uimode night yes`, in night. Read the uimode first and restore it after.
- [ ] **Step 7: Commit** `feat: cardiag app skeleton with paper theme`

### Task 2: Understand the board's language

**Files:**
- Create: `board/SlcanParser.kt`
- Test: `board/SlcanParserTest.kt`

**Interfaces:**
- Produces:

```kotlin
interface BoardListener {
    /** [data] and [line] are reused after this returns; copy what you keep. [line] excludes the CR. */
    fun onFrame(id: Int, data: ByteArray, length: Int, line: ByteArray, lineLength: Int)
    fun onReply(text: String)   // "NCDG1", "V1011", "F01", "" for a bare CR
    fun onRefused()             // BEL
}
class SlcanParser(private val listener: BoardListener) { fun feed(bytes: ByteArray, count: Int); fun reset() }
```

- [ ] **Step 1: Write the failing tests**, each with a recording fake listener:
  - `oneFrame`: `"t2C080100000000000000\r"` gives id `0x2C0`, length 8, data `01 00 00 00 00 00 00 00`, and the line text unchanged.
  - `splitAnywhere`: the same two frames fed one byte at a time give the same result as fed at once.
  - `replyBetweenFrames`: `frame + "V1011\r" + frame` gives frame, reply `V1011`, frame.
  - `bellHasNoCarriageReturn`: `"\u0007" + frame` gives one refusal, then the frame.
  - `damagedLineIsDropped`: `"t2C0801\r"`, `"tXYZ8…\r"` and a 100-byte line without a CR give no frame, and the next good frame is still read.
  - `wholeCapture`: feeding every line of `captures/can-20261218-232009.log` gives 16,091 frames and 17 distinct ids. Copy that file into `src/test/resources/`.
- [ ] **Step 2: Run them.** Expected: `SlcanParser` unresolved.
- [ ] **Step 3: Implement.** A fixed 64-byte line buffer. No allocation per frame. Extended frames (`T`) are parsed the same way with 8 id digits.
- [ ] **Step 4: Run them.** Expected: pass.
- [ ] **Step 5: Commit** `feat: parse board lines`

### Task 3: A pretend board, and opening a board safely

**Files:**
- Create: `board/BoardPort.kt`, `board/SimBoard.kt`, `board/BoardSession.kt`
- Test: `board/BoardSessionTest.kt`, `board/SimBoardTest.kt`

**Interfaces:**
- Consumes: `SlcanParser`, `BoardListener`
- Produces:

```kotlin
interface BoardPort : Closeable {
    fun read(buffer: ByteArray, timeoutMs: Int): Int   // 0 = nothing yet, -1 = gone
    fun write(bytes: ByteArray)                        // throws IOException when gone
}
sealed interface OpenResult { data class Ready(val version: Int) : OpenResult; data object NotOurBoard : OpenResult; data class TooOld(val version: Int) : OpenResult; data object Gone : OpenResult }
class BoardSession(private val port: BoardPort, private val now: () -> Long) {
    fun open(): OpenResult
    /** Blocks until stop() or the board goes away. Calls [onStatus] with F's flags once a second. */
    fun run(listener: BoardListener, onStatus: (Int) -> Unit)
    fun stop()
}
class SimBoard(lines: List<TimedLine>, private val now: () -> Long, private val speed: Float = 1f, val version: String = "V1011", private val loop: Boolean = true) : BoardPort {
    val written: List<String>; fun unplug(); fun silence(on: Boolean)
}
data class TimedLine(val tMs: Long, val text: String)
fun readCanlog(input: InputStream): List<TimedLine>
```

- [ ] **Step 1: Write the failing tests:**
  - `opensListenOnly`: after `open()`, the result is `Ready(1011)` and `written == listOf("C", "N", "V", "L")`.
  - `opensWhileTrafficIsFlowing`: frames already streaming before `C` do not disturb `open()`.
  - `otherSerialDevice`: a port that never answers gives `NotOurBoard` within 2,000 ms of the fake clock, and nothing but `C` and `N` was written.
  - `oldFirmware`: `V1010` gives `TooOld(1010)` and `L` was not sent.
  - `neverTransmits`: after `open()` and a 10-second `run`, every written command is one of `C N V L F`.
  - `pollsStatus`: ten seconds of `run` send `F` between 9 and 11 times.
  - `unplugEndsRun`: `unplug()` makes `run` return.
  - `simKeepsRealRate`: ten simulated seconds at speed 1 give 10,000 to 11,500 frames; at speed 2 twice that.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Implement.** `open()` sends `C`, waits 100 ms, discards input, then asks `N` and `V` with 1,000 ms each. `SimBoard` answers as `firmware/core/slcan.c` does, including BEL for unknown commands, and streams only after `L`.
- [ ] **Step 4: Run them.** Expected: pass.
- [ ] **Step 5: Commit** `feat: board session and simulator`

### Task 4: Draw the engine, and prove it is fast enough

This is the first of the two least certain parts of the app, so it comes early.

**Files:**
- Create: `ui/engine/EngineMotion.kt`, `GasDots.kt`, `EngineDrawing.kt`, `EngineLine.kt`, `ui/RecorderPaper.kt`, `live/DemoDrive.kt`, `live/LiveStats.kt` (the snapshot type only)
- Create: `app/src/benchmark/` build type, release-like and non-debuggable, opening straight into the live drawing fed at 2,000 frames a second
- Test: `ui/engine/EngineMotionTest.kt`, `GasDotsTest.kt`, `live/DemoDriveTest.kt`

**Interfaces:**
- Consumes: `PaperColors`, `SimBoard`
- Produces:

```kotlin
class LiveSnapshot(val frames: Long, val framesPerSecond: Int, val types: Int, val errors: Int,
    val engineRpm: Float?, val load: Float?, val egr: Float?, val railBar: Int?, val coolantC: Int?, val likelySpeed: Boolean)
object EngineMotion {
    fun firing(crankTurns: Double, cylinder: Int): Float   // 0 ignition, .25 exhaust, .5 intake, .75 compression
    fun crownY(firing: Float): Float                       // drawing units
    fun lift(firing: Float, opensAt: Float): Float         // 0..1
    fun heat(load: Float): Float
}
class GasDots(seed: Int) { fun step(dtSeconds: Float, rpm: Float, egr: Float, crankTurns: Double) /* positions by colour in FloatArrays */ }
class LineHistory(capacity: Int) { fun add(tMs: Long, rpm: Float, load: Float?) }
@Composable fun EngineCanvas(snapshot: () -> LiveSnapshot, history: LineHistory, modifier: Modifier)
@Composable fun RecorderCanvas(strip: RecorderStrip, history: LineHistory, modifier: Modifier)
class RecorderStrip(ids: List<Int>) { fun onFrame(id: Int, changedBits: Int, tMs: Long) }
class DemoDrive { fun at(seconds: Float): LiveSnapshot; val lengthSeconds: Float }
```

- [ ] **Step 1: Write the failing tests.** Constants as in the approved HTML: `AX=296, R=29, ROD=118, HEAD=124`.

```kotlin
@Test fun firingOrderIs1342() { // cylinder indexes 0,2,3,1 fire half a turn apart
    listOf(0, 2, 3, 1).forEachIndexed { k, cyl -> assertEquals(0f, firing(k * 0.5, cyl), 1e-4f) } }
@Test fun pistonTopAndBottom() { assertEquals(133f, crownY(0f), .01f); assertEquals(191f, crownY(.25f), .01f); assertEquals(133f, crownY(.5f), .01f) }
@Test fun valvesNeverOpenWhileBurning() { for (i in 0..24) { val f = i / 100f; assertEquals(0f, lift(f, .25f), 0f); assertEquals(0f, lift(f, .5f), 0f) } }
@Test fun cruiseStaysCalm() { assertEquals(0f, heat(.35f), 0f); assertEquals(.5f, heat(.63f), .001f); assertEquals(1f, heat(.9f), 0f) }
```

  Plus: `noEgrDotsWhenClosed` (after 20 simulated seconds at `egr = 0`, none are red), `deadEngineMovesNothing` (`rpm = 0` leaves every position unchanged), and `demoMatchesScript` (at 40 s: 2,400 to 2,460 rpm, load above 0.9, EGR 0).
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Implement the maths** by porting `fire`, `lift`, the piston geometry, `heat`, `step` and the keyframe table from the approved live-screen HTML.
- [ ] **Step 4: Run them.** Expected: pass.
- [ ] **Step 5: Implement the drawing** under these rules, all from spec section 8b: the frame clock is read only inside the draw block; dots go out in one point batch per colour; hatching, walls and pipes come from a cached layer, remade only when size or theme changes; recorder rows are drawn once into tiles that slide, and only the newest strip is drawn; no allocation per frame; text measured once; at most 60 frames a second; nothing runs when not visible. A null `load` draws plain ink. A null `egr` draws the valve closed and no figure. With "remove animations" on, the picture updates once a second.
- [ ] **Step 6: Compare with the approved picture.** Show `DemoDrive.at(40f)` on the phone and take a screenshot. Open the approved HTML at the same moment. Check, side by side: pipe, wall and piston positions, line height and colour, label positions. Fix differences you can see.
- [ ] **Step 7: Time it.** Install the benchmark build. With nothing else running on the phone: `adb shell dumpsys gfxinfo dev.cardiag reset`, ten minutes on the Engine page, `adb shell dumpsys gfxinfo dev.cardiag`; repeat for five minutes on Recorder. Record the model, total frames, janky frames, the 50th, 90th, 95th and 99th percentiles, lost frames from `LiveSnapshot`, and battery level before and after with the phone unplugged.
  **Pass:** at most 1 % late frames and no lost car messages. Write the numbers into the spec's section 8b and TIMELINE.md.
  **Fail:** move the same drawing code to a `SurfaceView` with its own thread and time it again.
  The user's phone (CPH2649, 1440 × 3168, 120 Hz, SM8750) is far faster than most, so also record the drawing time per frame. If the 95th percentile is above 4 ms, say so: a cheaper phone may struggle.
- [ ] **Step 8: Commit** `feat: engine and recorder drawing, timed on the phone`

### Task 5: Keep a drive safe on storage

**Files:**
- Create: `drive/DriveFiles.kt`
- Test: `drive/DriveFilesTest.kt` (JUnit `TemporaryFolder`)

**Interfaces:**
- Produces:

```kotlin
@Serializable data class DriveInfo(val id: String, val startedAtMs: Long, val lengthMs: Long, val ended: Boolean, val demo: Boolean,
    val frames: Long, val gaps: List<Gap>, val droppedByBoard: Boolean, val rawStoppedAtMs: Long?, val boardVersion: Int, val appVersion: String)
@Serializable data class Gap(val fromMs: Long, val toMs: Long, val why: String)      // "cable", "stopped", "app"
@Serializable data class Mark(val tMs: Long, val by: String, val kind: String, val text: String? = null)  // by: "you" | "app"
class DriveStore(root: File, freeBytes: () -> Long) {
    fun create(startedAtMs: Long, boardVersion: Int, demo: Boolean): DriveWriter
    fun reopen(id: String): DriveWriter
    fun list(): List<DriveInfo>          // newest first
    fun marks(id: String): List<Mark>
    fun recover()                        // closes drives a crash left open
}
class DriveWriter : Closeable {
    fun frame(tMs: Long, line: ByteArray, length: Int); fun mark(m: Mark); fun gap(g: Gap); fun motion(row: String)
    fun tick(tMs: Long)                  // flushes when 5 s have passed
    override fun close()
}
```

Files in a drive's folder: `drive.json`, `raw-0.log.gz` (then `raw-1…` after each reopening), `marks.jsonl`, `motion.csv`. The raw log is `canlog.py`'s format: `# start_epoch_ms=<ms> port=usb`, then `<t_ms> <line>`.

- [ ] **Step 1: Write the failing tests:**
  - `canlogCanReadIt`: the unzipped raw log is exactly the header line, then `0 t2C080100000000000000`.
  - `killedMidDrive`: write 1,000 frames, `tick` past 5,000 ms, write more, and abandon the writer without closing. `recover()` then lists the drive as ended with at least 1,000 frames readable, and its length is that of the last readable frame.
  - `clockChangesDoNotMatter`: times come only from the `tMs` given; `startedAtMs` appears only in the header and `drive.json`.
  - `nearlyFull`: with 499 MB free, `frame` writes nothing more, `rawStoppedAtMs` is set, and marks and motion are still written.
  - `reopenAddsAGap`: reopening and adding a gap keeps the earlier frames and lists the gap.
  - `damagedInfoFile`: a folder whose `drive.json` is empty is rebuilt from its raw log, not hidden and not deleted.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Implement.** Use `GZIPOutputStream(…, syncFlush = true)`, so flushed data is readable without the trailer. The reader treats an unexpected end of file as the end. Write `drive.json` to a temporary file and rename it. "500 MB" is 500,000,000 bytes, checked at each flush.
- [ ] **Step 4: Run them**, then check with the real tool: unzip a test drive and run `python3 tools/canlog.py replay <file>`. Expected: the same frame and id counts.
- [ ] **Step 5: Commit** `feat: crash-safe drive storage`

### Task 6: Decide when a drive starts, pauses and ends

**Files:**
- Create: `drive/DriveLifecycle.kt`, `car/CarProfile.kt`, `assets/verna.json`; finish `live/LiveStats.kt`
- Test: `drive/DriveLifecycleTest.kt`, `car/CarProfileTest.kt`, `live/LiveStatsTest.kt`

**Interfaces:**
- Consumes: `LiveSnapshot`
- Produces:

```kotlin
class DriveLifecycle {
    sealed interface State { data object Idle : State; data class Recording(val sinceMs: Long) : State; data class Paused(val sinceMs: Long) : State }
    enum class Effect { START, CONTINUE, PAUSE, END }
    val state: State
    fun record(tMs: Long): Effect?; fun stop(tMs: Long): Effect?; fun traffic(tMs: Long)
    fun unplugged(tMs: Long): Effect?; fun plugged(tMs: Long): Effect?; fun tick(tMs: Long): Effect?
}
class CarProfile { val name: String; val ids: List<Int>; val signals: List<Signal>; fun engineSpeed(id: Int, data: ByteArray): Float?
    companion object { fun load(json: String): CarProfile } }
class LiveStats(profile: CarProfile, strip: RecorderStrip, history: LineHistory) : BoardListener { fun snapshot(tMs: Long): LiveSnapshot; fun onStatus(flags: Int) }
```

- [ ] **Step 1: Write the failing tests:**
  - Lifecycle: `trafficAloneNeverRecords`; `recordThenStop` gives `START`, `END`; `silentFor60s` ends at 60,000 ms and not at 59,999; `cableBackInTime` gives `PAUSE`, then `CONTINUE` at 60,000 ms; `cableBackTooLate` gives `END` at 60,001 ms and needs `record` again; `accidentalStop`: `record` within 60,000 ms of `stop` gives `CONTINUE`, later gives `START`; `recordTwice` does nothing the second time; `recordWithNoTraffic` starts, and the 60 seconds count from the press.
  - Profile: for id `0x316` and data `21 1B 5C 0C 1B 10 00 00`, `engineSpeed` is 791.0 (bytes 2 and 3, little-endian, divided by 4); for any other id it is null. Pin it with real captures: every 316 frame of `can-20261218-232856.log` reads 789.0 to 792.5, and every one of `can-20261218-232009.log` reads 0. The signal's status is `likely`.
  - Stats: after the whole engine-off capture, `frames == 16091`, `types == 17`, `errors == 0`, `framesPerSecond` is 1,050 to 1,100, and `likelySpeed` is true. `load`, `railBar` and `coolantC` are null. `onStatus(0x01)` raises `errors` by one. No message for one second makes the rate 0.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Implement.** `verna.json` holds the bus, the ECU ids `7E0`/`7E8`, the 17 broadcast ids in the approved order (`0A0 0A1 18F 260 2A0 2C0 316 329 545 350 4F0 580 5E4 690 5A0 5A1 5A2`), and one signal: id `316`, start byte 2, length 2, little-endian, scale 0.25, unit rpm, status `likely`. No other Kotlin file may contain "Verna" or a CAN id, except the demo's text. `LiveStats` publishes an immutable snapshot through one volatile field. For each frame it also tells `RecorderStrip` how many bits changed since the last frame with that id; that sets the tick's height.
- [ ] **Step 4: Run them.** Expected: pass.
- [ ] **Step 5: Commit** `feat: drive rules, car profile and live statistics`

### Task 7: The real board, recording in the background

**Files:**
- Create: `board/UsbCdcPort.kt`, `app/Recorder.kt`, `app/RecordingService.kt`, `app/CardiagApp.kt`, `drive/MotionLog.kt`, `res/xml/board_filter.xml`
- Modify: `AndroidManifest.xml`, `app/MainActivity.kt`
- Test: `app/RecorderTest.kt`

**Interfaces:**
- Consumes: everything from tasks 3, 5 and 6
- Produces:

```kotlin
enum class Link { NONE, NOT_OUR_BOARD, TOO_OLD, SILENT, LISTENING }
data class RecorderState(val link: Link, val recording: Boolean, val recordedMs: Long, val savedMs: Long?, val storageLow: Boolean)
class Recorder(store: DriveStore, profile: CarProfile, now: () -> Long, wallClock: () -> Long) {
    val state: StateFlow<RecorderState>; fun snapshot(): LiveSnapshot
    fun attach(port: BoardPort, demo: Boolean = false); fun detach()
    fun record(); fun stop(); fun mark()
}
```

- [ ] **Step 1: Write the failing tests** with `SimBoard` and a fake clock:
  - `nothingSavedBeforeRecord`: a minute of traffic leaves the store empty.
  - `oneReaderOnly`: `attach` twice closes the first port before the second is read.
  - `cablePulledAndReturned`: a 10-second gap gives one drive with one gap named `cable`.
  - `noFramesLost`: ten simulated seconds at 2,000 frames a second are all in the file.
  - `markIsStamped`: `mark()` writes `Mark(by = "you", kind = "button")` with the current time.
  - `stateChangesAreRare`: one minute of steady traffic while not recording emits at most two `RecorderState` values.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Implement `Recorder`.** It lives in `CardiagApp`, so it outlives the activity. One reader thread; storage behind a bounded queue of 20,000 lines on a second thread; a full queue counts as an error and is written into the drive as a gap, never ignored.
- [ ] **Step 4: Implement `UsbCdcPort`.** Find the CDC data interface and its two bulk endpoints, claim both interfaces, then send `SET_LINE_CODING` (115200 8N1) and `SET_CONTROL_LINE_STATE` with DTR on. Read with `bulkTransfer` in a 16 KB buffer. On `ACTION_USB_DEVICE_DETACHED` for this device, `read` returns -1. Check the current Android USB host documentation first.
- [ ] **Step 5: Wire Android.** `board_filter.xml`: vendor 11914, product 9. The activity is `singleTask` and handles `USB_DEVICE_ATTACHED` and `onNewIntent`. If the app is already open and has no permission, ask with `requestPermission`. The service has type `connectedDevice` and runs only while recording a real board; it holds a partial wake lock. Its notification shows the time, **Mark** and **Stop**. Ask for `POST_NOTIFICATIONS` on the first press of Record; a refusal changes nothing else. A demo drive never starts the service, since Android allows that type only with a real device, so it records only while the app is open. If the app is in the background and not recording, close the board after 5 seconds and reopen it on return.
- [ ] **Step 6: Implement `MotionLog`.** While recording, average acceleration, rotation rate and, if present, air pressure to 10 rows a second: `t_ms,ax,ay,az,gx,gy,gz,hpa`.
- [ ] **Step 7: Run the tests.** Expected: pass.
- [ ] **Step 8: Check on the phone with the real board, no car.** The user plugs it in. Expected: Android asks once, the app opens, `Link.SILENT`, version 1011. Unplug and replug five times quickly: no crash and one reader in the log. If the board is not to hand, leave this step open and say so.
- [ ] **Step 9: Commit** `feat: usb board and background recording`

### Task 8: The live screen

**Files:**
- Create: `ui/LiveScreen.kt`
- Test: `app/src/test/java/dev/cardiag/ui/LiveTextTest.kt`

**Interfaces:**
- Consumes: `Recorder`, `EngineCanvas`, `RecorderCanvas`
- Produces: `@Composable fun LiveScreen(recorder: Recorder, onBack: () -> Unit)`; `fun liveText(state: RecorderState, snapshot: LiveSnapshot): LiveText` with `data class LiveText(status, clock, numbers: List<Pair<String, String>>, sentence, detail, mainButton: String, stopVisible: Boolean)`

- [ ] **Step 1: Write the failing tests:**
  - `beforeRecording`: status `Not recording`, empty clock, button `Record`, no stop button.
  - `whileRecording`: status `Recording`, clock `00:42` at 42 s and `1:02:05` at an hour and more, button `Something felt off`, stop visible.
  - `afterStopping`: status `Saved, 00:42`.
  - `recordingChangesNothingElse`: for the same snapshot, `numbers`, `sentence` and `detail` are equal with recording on and off.
  - `listeningOnly`: numbers are `1,073 / messages a second`, `17 / types`, `0 / errors`; the sentence is `Listening only.`; the detail is `The parked check unlocks the rest.`
  - `likelySpeedIsNeverANumber`: with `engineRpm = 790` and `likelySpeed`, no text contains `790`.
  - `fullData` (demo): numbers are rpm rounded to 10, `bar, fuel rail` and `°C coolant`.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Build the screen** to the approved HTML: `HorizontalPager` with Engine and Recorder, labelled tabs with the sliding bar, the 72 dp main button, the stop button sliding in. On connecting, Recorder shows first and the app moves to Engine when engine speed rises above 40 rpm, unless the user has touched the pages. Marks appear as solid flags on both pages. "Saved" shows for 4 seconds, "Moment saved" for 1.8. TalkBack reads the status, the numbers once on request, and both buttons; the drawing has one description.
- [ ] **Step 4: Run the tests and compare** screenshots with `live-screen-paper-2026-12-19.html` and the listening-only screen in `app-screens-more-2026-12-19.html`, in day and night, and at `font_scale 1.3` (read it first, restore it after). Nothing may be cut off.
- [ ] **Step 5: Commit** `feat: live screen`

### Task 9: Home, the demo and what can go wrong

**Files:**
- Create: `ui/HomeScreen.kt`
- Modify: `app/MainActivity.kt`, `live/DemoDrive.kt`
- Test: `ui/HomeTextTest.kt`

**Interfaces:**
- Consumes: `Recorder`, `DriveStore`, `EngineCanvas`, `LiveScreen`
- Produces: `fun homeText(state: RecorderState, drives: Int, lastDriveMs: Long?, nowMs: Long): HomeText`

- [ ] **Step 1: Write the failing tests.** `Link.NONE`: `Plug in the board to wake the engine.` and button `Watch a demo drive`. `LISTENING`: `Your Verna is awake.` (name from the profile) and `Open live view`. `SILENT`: `The car has gone quiet.` `NOT_OUR_BOARD` and `TOO_OLD`: `This isn’t a Cardiag board.` Storage low: `Less than 500 MB left.` Unplugged while recording: `The cable came out.` with `End the drive now`. Supporting sentences are copied word for word from the approved HTML.
- [ ] **Step 2: Run them.** Expected: unresolved names.
- [ ] **Step 3: Build it.** Plugging in goes straight to the live screen; Back leads to Home. The demo runs `DemoDrive` values over the replayed capture and shows `Demo` beside the status at all times; its recordings have `demo = true`. Past drives shows the number and the last date, with a plain list of drives (date, length) until plan 3. Scan stays visible but unavailable, with `Do the parked check first`, until plan 4.
- [ ] **Step 4: Run the tests and compare** screenshots with `app-screens-2026-12-19.html`, day and night.
- [ ] **Step 5: Commit** `feat: home, demo and problem messages`

### Task 10: Prove the whole thing

**Files:**
- Modify: `docs/TIMELINE.md`, `docs/DECISIONS.md` if anything was decided, `CLAUDE.md` (layout), `cardiag-app/README.md` (create: build, test, run the demo, known limits)

- [ ] **Step 1: All tests.** `./gradlew testDebugUnitTest lintDebug`. Expected: all pass, no lint errors. Confirm the merged manifest has no `INTERNET` or location permission: `aapt2 dump permissions <apk>`.
- [ ] **Step 2: Rough handling, on the phone with the demo recording:** rotate it, switch the theme, open another app for a minute and return, and turn "remove animations" on. Expected: no restart of the drive, no gap except the time in the background, which the demo notes as `app`.
- [ ] **Step 3: Kill it.** While recording the demo, `adb shell am force-stop dev.cardiag`, then open it. Expected: the drive is listed, missing at most the last 5 seconds.
- [ ] **Step 4: Read a drive on the Mac.** Pull a debug build's demo drive with `adb exec-out run-as`, unzip it, and run `python3 tools/canlog.py replay`. Expected: 17 ids, no damaged lines.
- [ ] **Step 5: In the car, listening only, when the board can receive again.** The user does this parked, then on a short drive with the screen off. Expected: about 1,073 messages a second, 17 types, 0 errors, and the engine moving with the real one. Leave this open if the board is not ready, and say so.
- [ ] **Step 6: Update the docs and commit** `docs: cardiag plan 1 results`
