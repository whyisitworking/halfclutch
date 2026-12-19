# Live screen: approved design (2026-12-19)

**Build from [live-screen-paper-2026-12-19.html](live-screen-paper-2026-12-19.html)**, the latest approved version, with the Record button (D31) and paper background (D32). The other screens are in [app-screens-2026-12-19.html](app-screens-2026-12-19.html) (D33). The rest of this page describes the first approved version; "Changed since" lists the differences.

The user approved this design exactly as it is. The reference is [live-screen-2026-12-19.html](live-screen-2026-12-19.html), a read-only copy. Do not edit it; try changes in a new file and record the user's approval.

SHA-256: `024b854e5a7dbe2cb8cb92ab682f7f01892d199f219de1c4fb6680bf58d16921`

If this page and the HTML disagree, the HTML wins. Sizes are in the mock-up's units: a 390-wide phone with a 390 × 500 drawing area (treat as dp).

## Layout, top to bottom

1. Recording status (red square) and elapsed time.
2. The drawing: two pages, swiped sideways.
3. Two labelled tabs, **Engine** and **Recorder**, with a 4-unit bar that follows the swipe.
4. Three numbers: rpm; bar, fuel rail; °C coolant.
5. One status sentence, then message count, types and errors.
6. "Something felt off", 72 high. It reads "Moment saved" for 1.8 s after a press.

Only item 2 changes between pages.

## Colours

| Role | Day | Night |
|---|---|---|
| Paper | #eceee8 | #121617 |
| Ink | #14181a | #dfe2d8 |
| Secondary text | #454d4e | #a3aba6 |
| Rules | #b9beb8 | #363d3e |
| Crankshaft fill | #d3d7d0 | #283032 |
| Red | #d9381e | #f0553a |
| Fresh air | #4d7690 | #7fa9c2 |

## Type

Barlow for text (500 and 600), Barlow Condensed for the numbers (600, 36) and message ids (500, 14). Figures in the HTML's text are tabular.

## Behaviour

- **Engine line, both pages:** height is engine speed. Colour and thickness are load: ink and 2.2 thick up to 38 % load, easing to red and 5 thick at 88 %. The Engine page also has a red wash under the line.
- **Same load colour** on the piston crowns and the exhaust pipe. The burn deepens and lasts longer with load.
- **Engine:** four cylinders firing 1-3-4-2, valves and injectors timed to the stroke, EGR plate turning with the EGR command, red dots for recirculated exhaust. Shown 22 times slower than real.
- **Recorder:** one row for each of the 17 message ids. Timing is shown 6 times slower than real. Paper moves at 62 units a second.
- **Marks, both pages:** the user's are solid ink flags ("Felt off"); the app's rare surprises are outlined flags ("Fully warm").
- **Plugging in:** Recorder shows first and its rows start one by one; the app moves to Engine once the engine runs, unless the user has touched the pages.
- **Reduced motion:** the demo starts paused and pages change without sliding.

## Changed since

- D31 replaces items 1 and 6 of the layout: a Record button first, then "Something felt off" with a stop button. Included in the latest approved version.

- D32 replaces the day colours: a plain warm off-white, #f3efe6. The frozen HTML files still show a grain; the user did not want it, so ignore it. Current values are in the design document, section 8a.

## To adjust later

- The user would like the pistons to move a little faster, if that is not too intensive.
