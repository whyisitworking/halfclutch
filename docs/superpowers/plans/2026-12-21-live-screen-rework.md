# Live screen rework Implementation Plan

**Status (2026-12-22):** built (D41, 2026-12-21) and merged into `cardiag-app`; the branch `claude/live-screen-rework-*` no longer exists. The checkboxes below were not kept up to date. Since then:
- Task 1's air speed (`AIR_PER_SLOWED_RPM = .42`) was replaced the same day: D42 tied the air to a piston's pace, and D43 set it to half that and tied it to the number of cylinders.
- Task 4's history icon at the top right was moved into the row of actions at the bottom, and "Drives" is shown as "History" (D53). The top bar now holds only the status.
- The "← Sample drive" bar still exists, but D59 decides to remove the sample drive (not built).

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build D41: air in step with the pistons, a speed line from the screen edge to the right margin, no Recorder page or tabs, Drives behind a history icon, and a top bar without the car's name.

**Architecture:** Changes stay inside the existing `:core`/`:ui`/`:app` split. Navigation (Live → Drives → Replay) lives in `CardiagApp` as state flows, like the replay already does, with Back handled in `MainActivity`. The painter learns where the screen's edge and right margin fall, in drawing units, from `inDrawingUnits`.

**Tech Stack:** Kotlin, Jetpack Compose, android.graphics.Canvas; website in plain HTML/JS.

**Spec:** `docs/superpowers/specs/2026-12-21-live-screen-rework-design.md`

## Global Constraints

- Listen-only (D2). English only. Zero dead code; nothing duplicated.
- The website `website/page.html` must match the app; rebuild with `python3 website/build.py`.
- Words: "Mark moment"; "Drives"; statuses "Not connected", "Connecting", "Connected", "Recording 00:42", "Saved, 00:42", "Recording paused", "Sample drive".

## Review Focus

- A phone where the drawing is height-limited: the pen must still stand on the 22 dp margin and the line must still reach the left edge.
- A mark older than the visible paper, or one inside the fade: drawn, never past the pen.
- Back from Replay opened from Drives returns to Drives at the same scroll place; Back from Drives returns to live; plugging the adapter in on Drives does not leave it.
- An unknown car: numbers show messages, types and errors; nothing refers to the removed strip.
- A paused replay or engine off: the air stands still.

---

### Task 1: Air in step with the pistons
**Files:** `ui/.../engine/GasDots.kt`, `ui/src/test/.../engine/GasDotsTest.kt`, `website/page.html`
- [ ] Test: dots move twice as far in the same time at 3,000 rpm as at 1,500 rpm; at 4,500 rpm the speed is 630 units/s (±1).
- [ ] `GasDots.step`: speed = `rpm / EngineMotion.SLOWED * AIR_PER_SLOWED_RPM` with `AIR_PER_SLOWED_RPM = .42f`. Same formula in the website's `step()`.

### Task 2: Remove the Recorder
**Files:** delete `core/.../live/RecorderStrip.kt`, `RecorderStripTest.kt`; modify `Instruments.kt`, `LiveStats.kt`, `CarCheck.kt` (rows only if unused elsewhere), `Recorder.kt`, `DrivePlayer.kt`, their tests, `EnginePainter.kt` (`recorder`, `names`, ticks arrays, `idText`, `ROWS*`), `EngineCanvas.kt` (`RecorderCanvas`).
- [ ] Remove; `./gradlew test` passes with the strip assertions removed (not replaced by skips).

### Task 3: The speed line
**Files:** `PaperFeed.kt` (pen becomes a parameter), `EnginePainter.kt`, `EngineCanvas.kt`, `Flag.kt`, `LiveText.kt`, `PaperFeedTest.kt`, `LiveTextTest.kt`
- [ ] `PaperFeed.x(tMs, nowMs, pixelsPerUnit, penX)`; test with a pen at 360.
- [ ] `prepare(pixelsPerUnit, marginAt, penAt)`; `penAt = (width − MARGIN − shift) / scale`.
- [ ] Trace from the screen's left edge, inside a layer masked by a gradient (transparent at the edge, opaque a quarter of the screen width in); no baseline; red pen line with a red dot (radius 4.5) at the current level; "Effort %" right-aligned on the pen.
- [ ] Flags: pole from the pennant to the bottom; pennant 12 × 9 at the top; yours solid without words, the app's outlined with words beside the pennant.
- [ ] Button label "Mark moment" (test).

### Task 4: Screens and top bar
**Files:** `CarScreen.kt`, `LiveScreen.kt`, `LiveText.kt`, `ReplayScreen.kt`, `DrivesPage.kt` → `DrivesScreen.kt`, `CardiagScreen.kt`, `res/drawable/ic_history.xml`, `CardiagApp.kt`, `MainActivity.kt`, `CarProfile.kt`, `RecorderState.kt`/`LiveSource`, `verna.json`, `LiveTextTest.kt`
- [ ] `CarScreen` without pager, tabs or `drives`; the engine canvas takes the freed height.
- [ ] `CardiagApp.drivesShown: StateFlow<Boolean>`, `showDrives()`, `hideDrives()`; `ScreenActions.openDrives()`/`closeDrives()`; Back: replay → drives → live.
- [ ] Drives screen: the replay's back bar style with "Drives", then the list.
- [ ] Top bar: square, status word, End for the sample, history icon (48 dp touch) at the right. Title tests: "Connected" for the Verna too.
- [ ] Remove `carTitle`, `CarProfile.title`, and `title` in `verna.json`.

### Task 5: Website, docs, checks
- [ ] `page.html`: no Recorder tab, no tabs; history icon and Drives as their own view; top bar; speed line; air; "Mark moment". Run `python3 website/build.py`.
- [ ] D41 in DECISIONS.md, TIMELINE entry and Now; README if it mentions the Recorder.
- [ ] `./gradlew test lint :app:assembleDebug`; emulator check; independent code and UI reviews; fixes; commit.
