# Cardiag app: design

**Date:** 2026-12-19. **Status:** approved by the user on 2026-12-19 (D35), including the items marked (call).

**Status (2026-12-22):** partly built, and much of it superseded. Notes in *italics* after a sentence mark what changed; the original text is kept.
- **Built:** connecting and recording (USB, the recording service, crash-safe drive folders, the notification's Mark), raw frames and motion at 10 Hz (air pressure when the phone has the sensor), recording health, the live screen, marks by button press, the driver's words by long press (D38), the drive list (History), sharing one drive as a zip with the VIN removed, the storage warning below 500 MB, and the simulated board.
- **Built differently:** the screens (one screen with an action row instead of Home, pages and tabs: D37, D41, D53); asking the car (a scan of every module, then drives that keep asking: D46, D52, D54) in place of the parked check, sampling modes and the scan described here.
- **Not built:** voice to text; automatic marks other than "Fully warm"; the "short" label for drives under 30 s; drive notes; deleting a drive with undo; selecting and sharing several drives; one drive's detail page; phases and statistics; the LLM package; the trouble-codes list screen; comparing a scan with the previous one; confirmed/likely/unknown per scan answer; everyday and focus sampling modes and areas; first-time setup and settings; slope from motion; the firmware's `Z1` and 10-second silence rule (section 8). The drawing gate of section 8b has no recorded result.
- What remains is tracked as milestones M3–M7 in [REVIEW-2026-12-22.md](../../REVIEW-2026-12-22.md).

Items marked **(call)** were settled by Claude, not stated by the user. Everything else was asked for or chosen by the user in conversation.

## 1. Why

Service centres have tools but test only in a garage. Ordinary drivers meet the problem on the road but have no tools. This app joins the two: it records the car in real driving, an LLM studies the recording, and the driver hands the technician a simple report naming the area to service ("the EGR is being commanded open longer than expected; inspect and clean it").

The user also wants to optimise their own car with AI and showcase the result.

**Success looks like:**
1. The user plugs in, presses Record and drives normally; the drive is recorded without further attention.
2. One shared file is enough for an LLM to produce a sensible technician report.
3. After a service, a second recording can show whether it helped.

## 2. Goals, non-goals, anti-goals

**Goals**
- Dormant until the board is plugged in, then alive by itself.
- Once Record is pressed, record the drive in the background, screen off.
- A live screen that is engaging, intuitive and calm.
- Scan every code the engine ECU supports, including Mode 21.
- Record a chosen area (EGR, fuel, cooling…) at the highest rate the car allows.
- Share one self-explaining package per drive, or for several drives, with any LLM.

**Non-goals for the first version**
- Diagnosis inside the app, API keys, accounts, cloud, or importing a finished report.
- GPS. Other cars (but see the car profile, section 7).
- Bluetooth ELM327 adapters. ELM Check stays as it is. *(Superseded by D60: ELM Check is to be archived; D55 rules out ELM327 adapters.)*
- Clearing codes or anything else outside D2.

**Anti-goals: it has failed if**
- it needs attention while driving;
- it presents a guess about a byte as a fact;
- it disturbs the car or keeps asking after a fault;
- a drive is lost because the app crashed or the cable came out;
- the live screen looks like an engineer's log.

## 3. Constraints

**The car:** CAN 11-bit, 500 kbit/s. Only the engine ECU answers (request 7E0, reply 7E8). Mode 21 and service 1A work; Mode 22 is refused (D13). 37 Mode 21 ids and 12 service 1A options answered the scan (D16). Only 11 standard values have been read. Mode 21 byte meanings are candidates, not facts. *(Out of date since the first scan from the phone on 2026-12-22: other modules answer too (D54 names 7C6, 7D1 and 7D2).)*

**The board** (firmware `V1011`, checked in `firmware/`): *(Superseded: the board now runs `V1015` (D61), and the app asks only of a `V1015` board.)*
- Appears as a USB CDC serial device with the generic Pico SDK identity, 2E8A:0009, shared with other RP2350 projects. The app must therefore confirm the board with `N` (reply `NCDG1`) and `V`.
- Sends frames only while the host asserts DTR.
- Commands end in CR. `L` listen-only, `O` allows requests, `C` close, `F` status (bit 0x01 frames dropped, bit 0x80 transmit fault). Replies are interleaved with frames. A refused command returns BEL.
- A request is `t7E08` + 8 bytes: an ISO-TP single frame. The board echoes it back once it is really on the bus, sends the flow control itself, and tracks **one request at a time**. The app must never have two outstanding. *(Superseded by D51 and D61: the board keeps a pending wait per reply id.)*
- A frame not sent in 100 ms makes the board go silent and set 0x80.
- No timestamps. The LCD is unaffected by any of this.
- **The transmit path has never worked on real hardware.** It waits for the new transceiver (D26). Listening works. *(Superseded: with the Waveshare transceiver the board asked the car in the scan of 2026-12-22.)*

**Volume:** the captured bus traffic is about 1,070 frames a second, 29 kB/s as text: about 105 MB an hour, or about 13 MB an hour gzipped (measured on one engine-off capture; driving will compress less well). This is far too much to give an LLM, so the package must be a summary.

**The phone:** it powers the board over USB, so it will normally not charge while connected. The app must be light on battery.

## 4. Approaches considered

| Approach | Trade-off |
|---|---|
| **A. New app, phone does the thinking (chosen by the user)** | Firmware stays simple; new car knowledge is an app change. Timestamps are phone arrival times, slightly uneven. |
| B. New app, board schedules and timestamps the requests | Steadiest sampling, but major firmware work on an unproven transmit path. |
| C. Grow ELM Check | Reuses most code at first, but its core is AT commands and one reply at a time. |

The app reuses ELM Check's tested pieces by copying them where they fit: the request list, the Mode 01 scaling, the ISO-TP reassembly rules and the read-only guard.

## 5. How it behaves

### Connecting
1. Unplugged, the app does nothing: no service, no polling, no notification. Opening it shows a quiet resting screen with past drives, the demo, and how to connect. *(Superseded by D37: one screen that sleeps and wakes; no resting Home screen.)*
2. Plugging in the board opens the app through Android's USB-attached intent. The first time, Android asks permission; the user can tick "always".
3. The app confirms the board and opens it listen-only.
4. **Connected with the app open is enough for full live telemetry (the user, D31).** Every live value works whether or not a recording is running, including values the app asks for once asking is unlocked.
5. The foreground service runs while recording. If the app is closed and nothing is being recorded, it stops listening and asking. **(call)**
6. If the device is not our board, or its firmware is too old, it says so plainly and stays quiet.

### Recording a drive
- **Recording starts only when the user presses Record (D31).** Until then nothing is saved, the microphone stays off and taps do nothing.
- While recording, the Record button becomes "Something felt off" *(renamed "Mark moment" by D41)*, with a stop button (square symbol) beside it. Stop ends the drive at once and Record returns. **Starting or stopping changes only the buttons and the status at the top; nothing else on the screen changes (the user).** The message count and the paper therefore run from connection, not from Record.
- A drive also ends by itself when the bus has been silent for 60 seconds or the board is unplugged. The next one needs Record again. **(call)**
- If stop is pressed by accident, pressing Record within 60 seconds continues the same drive, with the gap recorded. **(call)**
- Anything under 30 seconds is kept but marked "short". **(call)**
- If the cable comes out and returns within 60 seconds, the same drive continues, with the gap recorded. **(call)**
- Recording carries on with the screen off and other apps in use. An ongoing notification shows the drive time and has a **Mark** action.
- The app never asks the car anything while the bus is silent.

### What gets recorded
1. **Every frame**, gzipped.
2. **Answers to requests**, whole, with the raw bytes kept even when a decoded value exists.
3. **Trouble codes** (services 03 and 07), read when a drive starts and every 5 minutes. **(call)** The freeze frame (service 02) is read if a stored code exists. *(Superseded by D46 and D52: trouble codes and freeze frames are read only in a scan; drives never ask these.)*
4. **Motion**: acceleration and turn rate in the car's frame as best estimated, plus air pressure if the phone has the sensor. Slope is estimated from these, assuming the phone stays still relative to the car; if it is moved, the app recalibrates and marks that stretch unreliable. Climbs are reported only when the estimate is steady, and as approximate. Stored at 10 Hz. **(call)** No location permission is requested.
5. **Marks**: the moments the user marks and the ones the app marks itself (see Marking a moment).
6. **Health of the recording**: gaps, dropped frames, faults, missed replies.

### Marking a moment
**Changed by D38 (2026-12-20): taps are dropped.** The on-screen button and the notification's Mark action mark a moment, beside the automatic marks. A long press on the button also records the driver's words, in place of the four taps. Everything about taps below and elsewhere in this document no longer applies; the rules for speaking and voice to text do.

Chosen by the user (D29, D30): taps heard by the microphone, plus automatic marks. The on-screen button and the notification's Mark action stay.

- **Three taps:** mark the moment. **Four taps:** mark it, then record the driver speaking and turn the words into text.
- The taps are quick and even, on the dashboard or window, with quiet before and after. Any other count does nothing, so a rumble strip is not taken for taps. The quiet after means the mark is confirmed about a second late; it is stamped at the first tap.
- A four-tap with one tap missed still leaves a mark. Three even knocks are likelier by chance than four, so some false marks are expected and accepted. **(call)**
- **Known risk:** percussion in music. The user can teach the app their tap while parked. **(call)**
- **Feedback:** one soft beep for a mark; two for "speak now", and one when recording stops, so nobody needs to look. **(call)**
- **Speaking:** recording stops after 2 seconds of quiet, or 20 seconds at most. If nothing is said, only the mark is kept. **(call)**
- **Voice to text:** done on the phone, offline, since the app has no internet permission. It runs after the drive, so a slower and more accurate model can be used. The driver speaks only English (the user, 2026-12-19). First candidate: an English-only Whisper model bundled with the app; Android's own on-device recogniser is the alternative. The choice is made by testing both on the driver's voice in the car. **(call)**
- **The recording of the words is kept** on the phone with the drive, so a wrong transcript can be replayed and corrected. Only the text goes into the LLM package, labelled as the driver's words, transcribed by machine. **(call)**
- **Lead-in:** the mark covers the 15 seconds before it as well, since people react late. **(call)**
- **Automatic marks:** the app marks a sudden jerk or engine behaviour that does not fit, such as a dip in engine speed. They make no sound and use the outlined flags of the approved design, kept apart from the user's solid ones in the package. Thresholds are set from real drives. **(call)**
- **Microphone:** used only while recording a drive. Sound is checked on the phone and discarded, except the words spoken after four taps. If permission is refused, everything else works. **(call)**
- **If taps prove unreliable on a real drive:** a small Bluetooth button is the fallback.
- **Test first:** a phone recording of a real drive with sets of three and four taps, spoken notes, music, bumps and indicators, checked on the computer for missed and false marks.

### Asking the car safely
- Every request passes a read-only guard in the app, then the board's own guard. Allowed services are D2's: 01, 02, 03, 07, 09, 1A, 21, 22. *(Widened by D52: also 06, 0A, 18 and 19.)*
- **Asking unlocks in steps (call):** listen-only until the user runs a short parked check. Step one is a single request with the engine off. Step two is two minutes of requests with the engine idling. Asking during drives is allowed only after both pass with no fault. A failed check leaves the app a listen-only recorder that still works. *(Superseded by D46: no separate parked check; a scan's first check (one request, engine off) runs until it has passed once for the car, and drives ask once the car has a finished scan.)*
- The app polls `F` once a second and reacts as follows. **(call)**
  - **Transmit fault while the bus is alive:** listen-only for the rest of that drive, noted in the recording. Two such drives in a row require the parked check again.
  - **Fault or silence around key-off or cranking** (the bus goes silent within 3 seconds, or the engine is starting): expected, not counted as a fault.
  - **Ten missed replies in a row with the bus alive:** stop asking for 60 seconds, then try again. After three such pauses, listen-only for the rest of the drive.
  - **One request that never answers:** dropped from that drive's list. It is not a fault.
- **Scans and the parked check are their own sessions, not drives. (call)** Starting one closes the current drive. They are stored separately, never counted in drive statistics, and listed apart. VIN requests (09 02, 1A 90) are sent only in a scan, so a drive's log never contains a reply to one. Sharing still checks for the VIN everywhere.

### Sampling
- One scheduler sends one request at a time and decides what is next.
- **Everyday mode** (default) rotates through the supported standard values, with fast-changing ones (RPM, pedal, air flow, rail pressure, EGR) asked more often than slow ones (temperatures), and one Mode 21 block between rounds.
- **Focus mode** takes one or more areas chosen by the user and gives them nearly all the time. The app shows the **measured** rate per value, never a promised one. The achievable rate is unknown until the transmit path works.
- A choice of areas applies to the next recording, which then returns to everyday mode. **(call)**
- First areas, limited to values this ECU supports **(call)**:
  - **Air and EGR:** air flow, commanded EGR, intake temperature, load, RPM.
  - **Fuel:** rail pressure, load, pedal, RPM.
  - **Warm-up and cooling:** coolant, intake temperature, RPM, speed.
  - **Electrical:** module voltage, RPM.
  - **Unknown data:** the Mode 21 blocks that look live (01-07, 27, F1), raw, for decoding later. It is named as unknown rather than guessed into another area.
- Turbo and DPF are not offered yet: no source for either is known on this car.

### Scan
- Asks for Mode 21 00–FF and service 1A 80–9F on the engine ECU (the 288 requests from D16), plus the Mode 01 and 09 support lists. *(Superseded by D46, D52 and D54: a scan finds every module that answers and asks each one; see [2026-12-21-car-scan-design.md](2026-12-21-car-scan-design.md).)*
- Needs the parked check to have passed, since it asks the car questions. Until then Home says "Do the parked check first". **(call)** *(Superseded: there is no Home (D37) and no parked check (D46).)*
- Available only when the speed is zero and the bus is alive. It stops if the car moves. Pausing and resuming works. **(call)** *(Changed by D54: a scan is a session of three steps; a stopped one is continued only on the same car.)*
- Each reply is shown as: answered, refused (with the reason) or silent. Results are compared with the previous scan.
- Each found code shows what is known: **confirmed**, **likely** or **unknown**.

### The live screen
It exists to feel good, not to be studied. The approved drawings (section 8a) fix its look and content. While moving, it never demands interaction. While the app can only listen, values that must be asked for are absent rather than shown as zero; broadcast values follow the rule in section 7.

### Drives and sharing
- A list of drives with date, length, kind of driving and number of marks. Each can be given a note, such as "EGR cleaned today", which later comparisons use.
- **Share** works on one drive or several. Two outputs: **(call)**
  1. **LLM package (default):** one Markdown file, at most about 150 KB, readable by any LLM without tools.
  2. **Full data:** a zip with the package plus the raw log, readings, motion and marks, for an LLM or person who can run code. The raw log uses `tools/canlog.py`'s format, so `replay` reads it.
- Sharing uses Android's share sheet. Nothing leaves the phone any other way; the app does not request internet permission. **(call)**
- **The VIN is removed from everything shared**, including replies in scans and raw frames. **(call)**

### Inside the LLM package
1. **Instructions to the LLM:** write a one-page technician report and a short plain-language note for the owner. Rank findings; give the evidence and a confidence level for each; suggest inspection before replacement; use only the meanings given; say clearly when nothing looks wrong or the data is not enough.
2. **The car:** model, engine, ECU. No VIN.
3. **The recording:** length, conditions, gaps, faults, what was and was not sampled.
4. **Value dictionary:** name, unit, source, area, and confirmed/likely status. It notes traps, such as commanded EGR being what the ECU asks for, not the measured valve position.
5. **Drive in phases:** cold start, idle, city, cruise, hard acceleration, climb, overrun, with a statistics table for each.
6. **Moments:** data around each mark (30 s before to 30 s after), new trouble codes, and the few most unusual stretches.
7. **Trouble codes** at start and end.
8. With several drives: the same phases side by side, with the user's notes.

If space runs out, unusual stretches are cut first, then phase detail. Marks, codes and the recording's limits are never cut.

Phases and statistics come from fixed, tested rules, not from a model. In a drive with no requests, the package says only what it can support.

## 6. Structure

A new Android project in `cardiag-app/`, package `dev.cardiag`, with the working name **Cardiag**. Kotlin and Compose, with ELM Check's toolchain and SDK levels. **(call)**

| Part | Job |
|---|---|
| Link | USB serial and its simulated twin, behind one interface |
| Protocol | Board commands and frame lines in and out; no Android |
| Diagnostics | Guard, request/reply matching, reassembly; no Android |
| Scheduler | What to ask next; everyday, focus and scan plans |
| Car profile | What ids, blocks and bytes mean |
| Recorder | Drive lifecycle and files; crash-safe |
| Analysis | Phases, statistics, moments, package writer; no Android |
| Service and screens | Foreground service; Compose UI showing its state |

Everything without Android is unit-tested on the computer. The frame path must keep up with at least 2,000 frames a second, twice the measured load, without blocking on storage or drawing.

**Storage:** one folder per drive in the app's private storage, written continuously and flushed at least every 5 seconds, so a crash loses seconds and not the drive. Nothing is deleted automatically. Below 500 MB free, the app warns and stops the raw log but keeps the readings. **(call)**

## 7. Car profile

One data file bundled with the app holds everything specific to the Verna: bus, ECU, standard values, Mode 21 ids, broadcast ids, areas, and each signal's source, scaling, unit, area and status (confirmed, likely, unknown). No other code mentions the Verna. A second car means a second file.

The first version carries the candidates from TIMELINE's 2026-12-12 watch entry as **likely**. A "likely" value may move the live visual and help split a drive into phases, but it is never printed as a number on the live screen, and the package labels it. **(call)**

**How a value becomes confirmed (call):** it agrees with a known standard value recorded at the same time, over a range and not at one point. This is judged from recordings on the computer, and the profile is then updated. The app does not promote values itself.

**Engine speed is the first to confirm.** Broadcast id 316, bytes 2-3 (little-endian, divided by 4), reads 0 in two engine-off captures and 789-793 rpm in two captures with the engine apparently idling. It enters as likely, so listen-only mode has a live engine from the start. The parked check records both sources to settle it. *(Settled by D37: the user compared the line with the rev counter; engine speed is confirmed.)*

 Recording blocks beside known values is also how later meanings get confirmed.

## 8. Working without the hardware

A simulated board, used for development, tests and a **demo** in the app:
- speaks the same protocol, including BEL, `F` flags, interleaving and faults;
- replays the real capture `captures/can-20261218-232009.log` as background traffic;
- answers scans from `docs/reports/2026-12-12-scan1.csv`, with the parts the clone cut off filled in and flagged as made up;
- drives a scripted trip (cold start, city, climb, cruise) with an optional fault, such as EGR staying open.

Demo drives are labelled as demo on screen and in the package. *(Superseded by D37: parts of real drives in `samples/` are the sample drive; D59 decides to remove the sample drive from the app (not built).)*

**Small firmware additions, not blocking the app (call):**
1. `Z1` adds the standard SLCAN millisecond timestamp to each frame. Off by default, so `canlog.py` is unaffected.
2. With `O` active, the board goes silent if it hears nothing from the host for 10 seconds. A phone app that dies may not drop DTR, which is what the board relies on today.

**Proving it on hardware, in order:** demo on the phone; board on the phone with no car; listen-only in the car; the parked check; a scan; a short drive; a long drive with the screen off.

## 8a. Interface decisions so far

- Presence, chosen by the user: **quiet, with rare surprises**. Mostly still; now and then it notices something real, such as the engine reaching full warmth.
- The user likes two centrepieces, "the car's voice" and "the engine breathing", and asked to see them. Six moving mock-ups are in [docs/design/live-screen-concepts.html](../../design/live-screen-concepts.html). From these the user leans towards the precise, white-paper look: the moving pistons of B, and the chart recorder of A (2026-12-19).
- **Look chosen by the user (2026-12-19):** the white, precise drawing. They loved the first combined screen ([live-screen-combined.html](../../design/live-screen-combined.html)) but found its recorder compressed, and asked for pages with the other elements static, and for the engine line to be emphasised on the engine page through colour and subtle cues, without overcomplicating it.
- The current version was approved by the user exactly as it is (D28, 2026-12-19) and is frozen in [approved/live-screen.md](../../design/approved/live-screen.md). Two pages, **Engine** and **Recorder**, changed by swiping or by two labelled tabs. *(Superseded by D41: one screen, no Recorder page, no tabs. Since D37 `website/page.html` is the reference for the look, not the frozen files.)* The recording status, three numbers, note and "Something felt off" button stay put. Approved with it:
  - the engine line appears on both pages: its height is engine speed, its redness and thickness are load;
  - the burn, piston crowns and exhaust pipe redden with the same load value; a steady cruise stays in plain ink;
  - on plugging in, the Recorder page shows first and the app moves to Engine once the engine runs, unless the user has touched the pages;
  - the user's marks are solid black flags and the app's rare surprises are outlined flags, on both pages;
  - a night version uses the same drawing in light ink on dark.
- **Record button (D31):** approved and frozen in [live-screen-paper-2026-12-19.html](../../design/approved/live-screen-paper-2026-12-19.html) (D33). The status at the top reads "Not recording" with an empty square, then "Recording" with a red one and the elapsed time. *(Superseded by D41: "Not connected", "Connected", "Recording 00:42" and so on.)* After stopping it reads "Saved" with the length for 4 seconds. Nothing else in the approved design changes.
- **Paper (D32):** the light theme has a plain, warm off-white background, not bright white, and no texture (the user, 2026-12-19). Background #f3efe6, secondary text #48483f, rules #bdb8aa, crankshaft fill #d8d3c6. Night is unchanged.
- **The remaining screens** are approved and frozen in [app-screens-2026-12-19.html](../../design/approved/app-screens-2026-12-19.html) (D33):
  - **Home:** the same engine at rest until the board is connected, then Past drives and Scan for codes. System Back from the live screen leads here. Scanning is unavailable, with the reason shown, until connected. *(Superseded by D37: no Home. Scan and History are in the live screen's row (D53).)*
  - **Scan:** one space per code on recorder paper. Tick height is the length of the answer, a dot is a refusal, a ring is an unclear answer. One button: Start, Pause, Continue. The answered codes are also shown as a list with full-size touch targets. *(Superseded by D54: a Scans page of sessions, each shown as steps, with no recorder paper.)*
  - **Past drives:** each drive shows its whole engine line, with load in red and its marks. Several can be selected and shared together. *(Built as History (D41, D53); selecting several is not built.)*
  - **One drive:** the line, every marked moment, the driver's words with play and correct, and a note.
  - **Share:** the AI file or everything; what is inside and what is left out; the file can be read before sending.
- **The last screens** are approved and frozen in [app-screens-more-2026-12-19.html](../../design/approved/app-screens-more-2026-12-19.html) (D34): first-time setup, teaching taps *(dropped by D38)*, the parked check *(replaced by the scan's first check, D46)* (with a failed one), choosing areas, live while only listening, five problem messages, settings, no drives yet and deleting with a 10-second undo, words being written down, and the list of answered codes. **(call)**
  - While only listening, the three large numbers are messages a second, types and errors. Load, rail pressure, temperature and the EGR figure are absent.
  - Home needs a small settings icon in its top bar, which the approved drawing does not have. *(Superseded: there is no Home (D37).)*
- Load is a value the app must ask for (Mode 01). While the app can only listen, the line stays in plain ink and the load figure is hidden. **(call)**

## 8b. Drawing the engine and the graphs

**Proposed (call):** Compose's `Canvas`, kept out of recomposition. A separate drawing surface is the fallback, chosen by measurement and not by guess.

Measured on the mock-up, per frame: the Engine page makes about 570 drawing calls, 228 of them single dots; the Recorder page about 60, holding roughly 1,200 line points. *(The Recorder page was removed by D41.)* This is a count of work, not a timing on a phone.

Rules for the build:
1. The frame clock is read only inside the draw block, so a frame runs neither composition nor layout ([Compose phases](https://developer.android.com/develop/ui/compose/phases)).
2. Frames from the car never touch the screen directly. The service keeps one latest snapshot; the screen reads it once per drawn frame.
3. Dots are drawn in one batch per colour. The walls and their hatching are drawn once and reused as a picture.
4. Recorder lines go out in one batch. They are never closer than in the approved picture (one every 60 ms), however busy the car is, and the paper moves by whole pixels as one piece: more or uneven lines flicker (the user, 2026-12-19).
5. Paths, paints and arrays are reused, so drawing allocates nothing per frame. Text is measured once.
6. The background is a plain colour. There is no texture.
7. The screen is asked for 120 Hz while the live drawing shows (changed from 60 Hz by D37). Nothing is drawn when the live page is not visible. Recording does not depend on drawing.

**Gate, on the user's phone with the simulated board at 2,000 frames a second:** a release build, ten minutes, at most 1 % late frames at 60 a second and no lost car messages; battery use is recorded. If it fails after rules 1-7, the same drawing code moves to a `SurfaceView` with its own thread. OpenGL, Vulkan and pre-made animation formats are not planned: the scene is small and flat, and its motion must follow live values.

## 9. Order of work

1. This document is approved. The interface is already designed and approved (D28, D31-D34).
2. An implementation plan is written.
3. The two least certain parts are tried first: the drawing speed test on the user's phone (section 8b), and tap detection and voice to text on a real drive recording.
4. Build in this order, against the simulator: link, recorder and live screen; marks, taps and spoken words; drives, package and sharing; parked check, asking and scan; focus mode; firmware additions.
5. Steps that ask the real car wait for the new transceiver. Listening and recording do not. *(Done: the board asked the car in the scan of 2026-12-22.)*

## 10. Left to the builder

File formats beyond those named, libraries (including the USB serial one), exact sampling ratios, phase thresholds, module split and test tools.
