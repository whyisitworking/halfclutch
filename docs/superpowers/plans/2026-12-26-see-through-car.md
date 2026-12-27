# See-Through Car, Implementation Plan

**Status (2026-12-27):** Done: built, reviewed, on the user's phone and merged into main. Pictures: `docs/design/see-through-app-views-2026-12-27.png` and `see-through-app-cases-2026-12-27.png`. Left: 6 to 10 % of the frames are late for 120 while the view moves.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the see-through car takes the engine drawing's place in the app, with that drawing as its fourth view, wherever the engine is drawn today: live, in a lesson's example, and when a past drive is played.

**Architecture:** the car's shapes and projection are plain Kotlin in `:ui`, checked number by number against the web demo's `car.js`. A painter puts them on Android's canvas and keeps the body as a stored picture, redrawn only while the view moves. `EngineState` stays the one thing that moves with the car's messages; it learns the pedals and the gear. `EnginePainter` and `GasDots` stay as they are and draw the fourth view.

**Tech stack:** what the app already uses (Kotlin, Compose, `android.graphics.Canvas`, JUnit 4). No new library, no 3D engine, no model file.

**Spec:** [D78](../../DECISIONS.md), and `website/car.js` as it is now, with its pictures in `docs/design/see-through-four-views-2026-12-26.png` and `see-through-engine-zoom-2026-12-26.png`. `car.js` settles every size, shade and place not named here.

## What the user will see

- The car where the engine was. Swipe it sideways, or tap it, for the next of four views; the view's name and four dots stand under it. The fourth is today's engine, and one zooms into it. It opens in Driver's door, and afterwards in the view used last.
- Pedals, lever and gear in use from the car's own messages. Its engine has the engine drawing's parts and measures (crankshaft with webs, ringed pistons, tapered rods, valves, faint pipes); the cylinders redden with work, and what turns fast blurs.
- Words, buttons, the thin line, recording, the coach and History keep working as they do.

## What the car can and cannot tell

| Shown | From | When it is not known |
|---|---|---|
| Accelerator | how far, 0 to 100 % | pad empty |
| Clutch, brake | pressed or not | pad empty |
| Gear 1 to 4 | engine speed for each km/h, the coach's own limits | a dot on the knob, no gear in ink |
| N | standing still, engine running, clutch up | |
| Gear with the clutch down | not known; also not in a past drive for now | a dot |
| Above 4th | **not known yet**: no recorded drive has a stretch in 5th or 6th | a dot |
| Load | the same value that reddens the engine today; its scale is unchecked | no red line |

The demo guesses 1st below 11 km/h and keeps 4th above 4th. The app must not: it shows the dot.

## Global constraints

- **Read-only unchanged** (D2, D52). Nothing new is asked of the car.
- **120 frames a second** stays requested. Never 60.
- **No install on the user's phone without asking, each time.**
- Unknown is null, never zero (`LiveSnapshot`'s rule).
- Nothing is allocated for a frame while the view stands still: arrays, paints and paths are reused.
- `samples/` is never edited. `website/car.js` is not changed by this plan. It draws six gears, as the user's car has.
- The working tree already holds much uncommitted work in the same files. It is committed first, with the user's OK, and this work starts on a branch from there, in a worktree of its own.
- **The coach session works in the same folder (D77, 2026-12-26).** Its files: `core/.../coach/*`, `DriveRemarks.kt`, `LiveWords.kt`, `ReplayWords.kt`, `DriveText.kt`, `Sentence.kt`, the comment lines of `ReplayScreen.kt`, and their tests. Nothing is committed until it has finished and its tests pass. This plan touches two of them, `Ticks.kt` (Task 3) and `ReplayScreen.kt` (Task 5): only after its work is committed.

## Review focus

1. A phone that is slower than the Mac: the swipe redraws the body on every frame. Expected: no stutter (Task 2's measurement).
2. A past drive dragged along its line: pedals and gear must be that moment's, with nothing carried over from before (Task 3, Task 4).
3. Paused, or animations turned off: the swipe must still work though the drawing rests (Task 5).
4. A small phone with large text: car, name and line must not overlap (Task 5).
5. A swipe that begins at the screen's edge is Android's back gesture and must stay so (Task 5).

## Files

| File | |
|---|---|
| `core/.../live/Gears.kt` | new: the gear from three values; `Ticks` takes its limits from here |
| `core/.../live/LiveSnapshot.kt`, `LiveStats.kt`, `CarState.kt` | pedal, clutch, brake and gear for the screen, live and past |
| `ui/.../engine/CarScene.kt` | new: shapes, three views, projection, order. No Android in it |
| `ui/.../engine/CarPainter.kt` | new: a scene on a canvas; the stored body |
| `ui/.../engine/CarMotion.kt` | new: eased pedals, lever, wheels, road; the gear held through a change |
| `ui/.../engine/SeeThroughCar.kt`, `CarViewChoice.kt` | new: the composable, name and dots; the view chosen, the swipe and the tap |
| `ui/.../engine/EngineCanvas.kt`, `EngineMotion.kt` | `EngineState` also carries the car's pose |
| `ui/.../LiveScreen.kt`, `LiveSizes.kt`, `ReplayScreen.kt` | the car's place |
| `website/car-shapes.mjs` | new: writes the test's reference from `car.js` |
| `EnginePainter.kt`, `GasDots.kt` | not changed |

---

### Task 1: The car's shapes, the same as the demo's

**Files:** create `CarScene.kt`, `website/car-shapes.mjs`, `ui/src/test/resources/car-shapes.txt.gz`, `CarSceneTest.kt`.

**Produces:**
- `enum class CarView(val title: String) { LOW("Low at the door"), DOOR("Driver’s door"), EYES("Driver’s eyes"), ENGINE("Engine") }`
- `class CarPose { var clutch, brake, pedal, load, leverX, leverY: Float; var crank, wheel, road: Double; var swept, hot: Float; var gear: Int?; var running: Boolean }`
- `class CarScene { fun lay(at: Float, pose: CarPose); fun body(at: Float) }`, `at` from 0 to 3. It fills reused arrays with shapes in drawing units, 390 x 346, in drawing order.

- [x] `car-shapes.mjs` runs `car.js` under Node with a canvas that only writes down what is drawn. It stores every point, colour name, width and opacity for `at` = 0, 0.5, 1, 2, 2.4 and 2.74, in two poses: 2nd gear pulling; clutch and brake down.
- [x] Test `everyShapeIsTheDemos`: same count and order, points within .5 unit, widths and opacities within .01. Run it: fails.
- [x] Port the shapes from `car.js`. Run `./gradlew :ui:testDebugUnitTest`: passes.
- [x] Test `noGearKnownLeavesAllGearsPale` (`gear = null`): no gear in ink. (Passes.)

### Task 2: On the canvas, and measured on the phone. **The gate**

**Files:** create `CarPainter.kt`; modify `StillActivity.kt` (`--es show car`, for the stage only).

**Consumes:** Task 1. **Produces:** `class CarPainter(colors: PaperColors) { fun prepare(scale: Float); fun draw(canvas: Canvas, scene: CarScene, at: Float) }`

- [x] The painter fades the panels at the top and foot and stores the body as two bitmaps, as `car.js` does with its sheets. They are redrawn when `at`, the scale or the colours change.
- [x] Pictures on the emulator, all views and the zoom at 2.4 and 2.74, day and night, beside the demo's. Look at each pair.
- [x] **Ask the user**, then install the `benchmark` build on their phone. Count frames with `dumpsys gfxinfo`: 30 s standing still in each view, 10 swipes between the car's views, and 10 zooms into the engine and out.
- [ ] **Goal:** 95 of 100 frames drawn within 8.3 ms, in both. If only the swipe misses it, store the body at half size while the view moves. If the still view misses it, stop and bring the numbers to the user before going on.
- [x] Measured on the OnePlus 13 (CPH2649), 1440 wide, 2026-12-27, about 1,000 frames each; middle / 95 of 100, in ms:

  | | app's work | drawing | late frames |
  |---|---|---|---|
  | The three car views | 1.8 / 2.4 | 4.7 to 5.0 / 6.1 to 6.3 | .1 to .3 % |
  | Today's engine | 1.2 / 2.0 | 4.6 / 6.7 | .1 % |
  | Swiping between views | 5.6 / 7.3 | 3.5 / 4.3 | 2.0 % |
  | Zooming | 5.0 / 7.4 | 3.7 / 6.3 | 2.2 % |

  The app's work and the drawing run side by side, so each must fit into a frame. The phone gave 90 frames a second after a touch and 60 when idle, to today's engine too, at 16 % battery; **120 was not reached, so it is not proven.** The still views have room for it; the swipe and the zoom are close.
- [x] Make the moving body cheaper. Measured first, on an emulator: working out the shapes takes .14 ms, so sorting less would gain nothing; painting the picture takes the time, and the fine picture at the end of each swipe held a frame up for 12 ms and more. So the moving picture has at most 1.2 pixels a unit (on the user's phone some 40 % of the pixels it had), and the fine one is painted beside the screen's thread. The worst frame of the app's work fell from 94 to 23 ms in a swipe and from 81 to 35 in the zoom.
- [x] Time it again on the phone, at 120: 6 to 10 % of the frames are late while the view moves (TIMELINE, 2026-12-27).
- [ ] Commit, with the numbers in TIMELINE.md.

### Task 3: Pedals and gear for the screen

**Files:** create `Gears.kt`, `GearsTest.kt`; modify `LiveSnapshot.kt`, `LiveStats.kt`, `CarState.kt`, `Ticks.kt`; extend `LiveStatsTest.kt`, `CarStateTest.kt`.

**Produces:**
- `object Gears { fun of(rpm: Float?, kmh: Float?, clutch: Boolean?): Int? }`; 0 is neutral.
- `LiveSnapshot` gains `pedal: Float? = null` (0 to 1), `clutch: Boolean? = null`, `brake: Boolean? = null`, `gear: Int? = null`.

- [x] Tests for `Gears.of`: `(2000, 16, false)` is 1; `(2000, 30, false)` is 2; `(2000, 51, false)` is 3; `(2000, 73, false)` is 4; `(2000, 100, false)` is null; `(2000, 30, true)` is null; `(800, 0, false)` is 0; `(0, 0, false)` is null; `(1000, 5, false)` is null; any null in gives null.
- [x] Limits: 95 to 160, 57 to 84, 34 to 45 and 24 to 31 rpm for each km/h, above 7 km/h. They move here from `Ticks`, whose results must not change: the coach's tests stay as they are and pass.
- [x] Test `aPastMomentHasItsOwnPedals`: press the clutch at 10 s and release it at 12 s; asked for 11 s after the whole drive was read, it is down. `CarState` then keeps pedal, clutch and brake for a past drive too.
- [x] `./gradlew test` passes.

### Task 4: Moving with the car

**Files:** create `CarMotion.kt`, `CarMotionTest.kt`; modify `EngineCanvas.kt` (`EngineState`), `EngineStateTest.kt`.

**Consumes:** `LiveSnapshot` (Task 3), `CarPose` (Task 1). **Produces:** `EngineState.pose: CarPose`; `CarMotion.step(dt: Float, s: LiveSnapshot, still: Boolean, jumped: Boolean)`

- [x] Easing as in `car.js`: pedals 14 a second, lever 8. The crank turns at a third of the real speed in every view, as the engine does today; both drawings read the one crank, the car's one turn ahead. Load on the red line is `(effort - .10) / .70`, from 0 to 1.
- [x] Test `thePistonsMeetInTheZoom`: at 2.74 each piston's crown and crank pin is within 6 units of the engine drawing's, each web's end within 13 (that drawing has the webs simpler), and the same cylinder fires, for eight positions of the crank.
- [x] Test `aGearIsHeldThroughAFlicker`: 3rd, then null with the clutch up, stays 3 for 1 s and is then null. With the clutch down it is null at once.
- [x] Test `theRoadGoesAsFastAsTheCar`: at 36 km/h the road moves 10 m in a second, at 72 km/h 20 m; standing, nothing. The wheels turn with it.
- [x] Test `aJumpCarriesNothingOver`: more than 500 ms between two moments sets pedals, lever and gear at once.
- [x] Test `withAnimationsOffNothingTurns`: with `still`, crank, wheels and road stand; pedals show at once.
- [x] The existing `EngineStateTest` cases on resting, waiting and fading pass unchanged.

### Task 5: In its place on the screen

**Files:** create `SeeThroughCar.kt`; modify `LiveScreen.kt` (`EngineOver`), `LiveSizes.kt`, `ReplayScreen.kt`, `CardiagApp.kt`; extend `LiveSizesTest.kt`; create `CarSwipeTest.kt`.

**Produces:** `@Composable internal fun SeeThroughCar(state: EngineState, view: CarViewChoice, colors: PaperColors, still: Boolean, modifier: Modifier)`; `class CarViewChoice(first: CarView, private val keep: (CarView) -> Unit)`, one for live and past, kept in the app's settings under `carView`.

- [x] Sizes at the usual text size, 390 wide: the car begins 14 below `content` and is 346 high; the view's name begins 24 below it, 20 high; the line begins 2 above the name's foot. When room is short, the room round the line goes first, then the car shrinks.
- [x] `LiveSizesTest`: on both phones at all three text sizes, car, name, line and row stand one under the other without overlap; the car stays at least 230 high, and 210 under a phone's own bars. In a window too short for a car of 80, as in half a split screen, the car and its name are left out.
- [x] Swipe as in the demo: 230 units of finger for one view, more than 40 settles on the next, a quarter of the way past the ends. A touch that moves less than 8 in any direction is a tap; one during a glide counts from the view chosen; after Engine it goes back to Low at the door. `CarSwipeTest` pins these numbers.
- [x] The zoom as in `car.js`: the stroke eases to the engine drawing's, the round shapes go flat, the pipes get their outlines, the walls' hatching and the injectors come, the red line through the crankshaft fades, the camera arrives at 2.74, the car's panels are gone by 2.7, and the engine drawing fades in from 2.72 to 2.98. Only one of the two is drawn outside that stretch.
- [x] The view moves by its own animation, not `EngineState.advance`, so it works while the drawing rests. With animations off it changes at once.
- [x] No `systemGestureExclusion`: a swipe from the edge stays Android's back.
- [x] For a screen reader: "The car, seen through, Driver’s door", and a "Next view" action.
- [x] The car fades in with the connection, dims as words arrive and stands faded while the cable is out, as the engine does.
- [x] Emulator pictures: live, recording, a coach comment, a past drive, a small phone at the largest text, night. **Show the user before going on.**

### Task 6: Finish

- [x] `./gradlew test :app:assembleDebug` passes.
- [x] README, DECISIONS (D78's status) and TIMELINE say what is true now.
- [x] An independent review of the whole branch; its findings fixed.
- [x] **Ask the user** before installing it on their phone.

## Not in this plan

- The gear that comes next, shown while the clutch is down in a past drive.
- 5th gear and above, until a drive has been recorded in them. Then one line of limits in `Gears`.
- Cars other than this one.
