# The live screen rework, 21 December 2026

How one day's feedback on the Cardiag app became decisions D41, D42 and D43: what was asked, what was found, which options were drawn, what the user chose and why, and what is still open. The decisions themselves are in [DECISIONS.md](../DECISIONS.md); this is the story around them, in the order it happened.

## Where it started

The app had one live screen paged by tabs: **Engine** (animated pistons above an engine-speed line), **Recorder** (a chart recorder with one row per message type) and **Drives** (past drives, each playable on the same screen, D39). The top named the car, "Hyundai Verna, 1.6 L diesel", once its messages were recognised (D40). The website `website/page.html` is the reference the app must match exactly.

After using it, the user gave five points:

1. The air in the piston animation doesn't speed up with the engine.
2. Like the air pipes, the engine-speed line should run to the left edge of the screen.
3. Remove the Recorder; it can come back from git history.
4. So the tabs and paging go, and past drives move to an icon at the top.
5. So the top bar can be rethought.

The user's rule for the work: never guess, always discuss, and approve anything visible from pictures.

## 1. The air: it did speed up, just not where it mattered

**Found.** A simulation of the app's own gas code showed the air *did* get faster, 3.5 times from idle to 4,500 rpm. But a fixed floor in the formula (`40 + rpm/2600 × 150`) squeezed that into the high end. Between 1,500 and 2,500 rpm, where most driving happens, the air sped up only 45 % while the pistons sped up 67 %. The air also followed the *real* engine speed while the pistons ran at a third of it (D39). The two were never in step.

**Options drawn.** (a) Air proportional to the slowed engine speed, in step with the pistons. (b) Keep idle as it was and steepen above it. (c) A side-by-side demo.

**Chosen:** (a). Claude's call was to keep the red-zone speed as before, so idle became 112 drawing units a second (was 181).

## 2. The speed line: three rounds of drawings

**Round one.** Two ways to reach the left edge: crisp, or fading out towards it. The user chose the fade, and added: only one upright line at the right, with the current level on it, and no other line. The grey baseline went.

**Round two.** The drawing showed the red pen line with its triangle marker. The user asked for the triangle to become **a dot on the line**, and for the pen to stand on the right 22 dp margin on every phone. On short screens the drawing shrinks, so the pen used to stop short of the margin.

**Round three, marked moments.** Shown with and without their upright lines. The user's answer reframed the question. "Felt off" sounded negative, so the button became **"Mark moment"**, and a mark became **a flag**. Of two flag shapes the user chose a full-height pole with a pennant. The user's own flags are solid with no words. The app's own ("Fully warm") are outlined and labelled.

## 3–4. Removing the Recorder, and where past drives live

Removing the Recorder page took with it `RecorderStrip`, its tests, the frequent-type ranking in `CarCheck`, the recorder drawing, the tabs and the pager. Every one of them was deleted outright, with nothing left in the code unused.

**Navigation, chosen:** Live → Drives → a past drive, with Back going one step at a time and the list keeping its place. The Drives screen's bar reads **"← Drives"** (the user preferred it to "← Your drives"). From four icon candidates the user chose the **history clock**.

## 5. The top bar: the car's name could not stay

**Drawn first.** Three ways to fit the clock icon next to the car's name and the recording time.

**The user's question changed everything:** *can we reliably read the car's name from OBD-II?* No. The adapter only listens. The name was never read from the car; it came from `verna.json` once the Verna's message pattern was recognised. Reading the VIN would need asking (service 09), which needs the transmitter, and the transceiver chip's driver is faulty (D22). Even a VIN gives the maker but not the model, without a lookup table. So the name went, along with the code that held it.

**Drawn second.** A minimal bar that speaks only while recording, or a short status always. The user chose **a status always**: "Not connected", "Connecting", "Connected", "Recording 00:42" in red, "Saved, 00:42", "Recording paused, 00:42".

## Building, reviewing, and one more change from the user

A short design note and plan were written ([design](../superpowers/specs/2026-12-21-live-screen-rework-design.md), [plan](../superpowers/plans/2026-12-21-live-screen-rework.md)). Then the work was built in `:core`, `:ui`, `:app` and the website, and checked on a small emulator, where the drawing is limited by height.

Two independent reviews ran in parallel, one of the code and one of the screens. They agreed on one real fault: the pennants and the "Fully warm" words were cut off at the top by the new fade layer. The UI review also found **banding in the red wash** under the speed line. This was older and came from drawing each level of redness as its own shape. It was fixed by drawing one shape with a gradient, as the website does. Smaller fixes followed: a grey clock when nothing is connected, and a longer line history for wide screens.

While it was being built, the user added one point. The **sample drive** is reached from the live screen, so it should have a back arrow instead of "End". Asked what should happen while the sample is being recorded, the user chose to keep the arrow; it saves the recording and ends the sample.

Then came the release build on the phone, the merge into `cardiag-app` and the push. That is **D41**.

## The air, twice more

**"It doesn't feel as high."** The user wondered whether the speed should scale by four, for four cylinders. Working it out from the drawing: one of the four cylinders is always drawing in, so the air should keep pace with a piston, and that was 4.6 times D41's speed. Fully literal physics would be four times faster again, because the pipe is drawn a quarter as wide as a cylinder, and no eye could follow that. Fast air would flicker as dots, so each dot became a streak as long as it moves while a camera shutter is open, the same blur the pistons already use. That is **D42**.

**"Tie it to the number of cylinders."** A three-cylinder car tomorrow should scale by itself. In general, each cylinder draws in for half a turn of every two, so on average *cylinders / 4* of them are drawing in at once. The scope the user chose: the car's profile gains `cylinders` and `firingOrder`, and the air speed, the firing times and the EGR return are worked out from them. The drawing keeps room for four and refuses any other number until a second car can be read.

**"Now it's too much."** Rather than guess, a throwaway demo of the website ran five speeds side by side: D41's, 0.35, a half, 0.7 and a piston's full pace. The user chose **a half**. That is **D43**.

## Keeping the code good

At the end of the day the user asked that the codebase stay really good. An independent architecture review found no bug, and the three modules still kept to their jobs. But the day's changes had left some seams. Where the user was (the car, the list, a drive being played) was spread over three files. The engine was handed its car in two pieces. The cylinder count was written down twice. The bar shared by every screen lived in the car screen's file. All of it was fixed: one `Navigation` class with one Back, the engine holding its car, the firing order alone giving the count, and `Bars.kt`. Tests were added for each. The architecture is described in [cardiag-app/README.md](../../cardiag-app/README.md).

## What is still open

- Not yet tried in the car: the faster air, the fading line, flags, the clock icon and Back.
- The new layer under the speed line has not been timed on the phone.
- The live screen forgets its 4-second "Saved" if a drive ends while Drives is open. Drives is not reopened after Android ends the app.
- "Engine speed" is faint when nothing is connected (older).
- The firing order 1-3-4-2 is the usual one for an inline four, not yet checked against Hyundai's manual.
- The Recorder can be brought back from git history if it is ever wanted.

## How the day worked

Every visible choice came from a drawing or a live demo, never from a description alone. Claude's own calls were named as such and recorded in the decisions. Twice the user's question uncovered something the plan had assumed: that the car's name could be shown, and what "air speed" should be tied to. Both times the answer came from looking at the code and the physics, not from guessing.
