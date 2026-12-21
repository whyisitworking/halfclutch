# Live screen rework (2026-12-21)

Approved by the user on 2026-12-21 after five points of feedback, each settled from drawings. Recorded as D41.

## Why

The user drove with the app and found: the air does not visibly speed up with the engine; the speed line stops short of the screen edge while the pipes run off it; the Recorder page is not needed; so the tabs and paging can go, and the top bar can be simpler.

## What gets built

1. **Air in step with the pistons.** The gas dots move at a speed proportional to the slowed engine speed (`rpm / SLOWED`), about 630 drawing units/s at 4,500 rpm as today, so about 112 at idle (was 181). Engine off or a paused replay: still. Air still waits at closed valves. *(Claude's call: the 4,500 rpm anchor.)*
2. **Engine-speed chart.**
   - The line runs off the left screen edge and fades in from it over about the leftmost quarter of the screen. *(Claude's call: the length of the fade.)*
   - No grey baseline. At the right only the red upright pen line, with the current level as a red dot on it (was a triangle).
   - The pen and the "Effort %" words stand on the right 22 dp margin on every phone, however the engine drawing is scaled.
   - Marked moments: a full-height pole with a pennant at the top. The user's own: solid, no words. The app's own ("Fully warm"): outlined, with its words.
   - The button while recording says "Mark moment" (was "Something felt off").
3. **The Recorder page goes:** `RecorderCanvas`, the recorder drawing in `EnginePainter`, `RecorderStrip` and its tests, statistics used only by it, and the Engine/Recorder tabs in a replay. It can come back from git history (last on branch `cardiag-app` before D41).
4. **No tabs or pager.** Past drives are their own screen, opened by a history-clock icon at the top right. Its bar: back arrow and "Drives". Live → Drives → Replay; Back returns one step, keeping the list's place.
5. **Top bar:** the square, then one status: "Not connected", "Connecting", "Connected", "Recording 00:42" (red), "Saved, 00:42" (4 s), "Recording paused" with its time, the history icon at the right. The sample drive instead has the back bar "← Sample drive" (with "Recording 00:12" while recorded); the arrow and Back end it and save any recording (added by the user while it was built). The car's name is gone: a listen-only adapter cannot read it from the car. The code that held it (`carTitle`, the profile's `title`) is deleted. *(Claude's call.)* The replay's bar is unchanged.

The website (`website/page.html`) changes the same way.

## Approaches considered

For the air: in step with the pistons (chosen); keep idle speed and steepen above it (faster than the pistons, blurs at 60 Hz). For the top bar: one line with the car's name; two lines; icon on the left; a minimal bar that speaks only while recording. The user chose a status word always, without the car's name.

## Non-goals

No change to recording, marking, voice, sharing or the replay's seek bar. Listen-only stays (D2).
