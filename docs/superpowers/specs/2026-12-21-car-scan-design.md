# Asking the car: a full scan, then asking all through each drive

Date: 2026-12-21. Status: approved by the user, 2026-12-21.

**Status (2026-12-22):** built (D46, 2026-12-21) and first run on the car on 2026-12-22; the screens and the Mode 22 sweep then superseded by D54. Notes in *italics* after a sentence mark what changed; the original text is kept.
- **Built as written:** the address sweep and the widened guard, the scan per module, scans stored apart from drives, sharing a scan with the VIN masked, drives that keep asking with back-off, and drive shares with the asked replies.
- **Changed since:** D51 and D61 (a pending wait per reply id; firmware `V1015`), D52 (services 06, 0A, 18, 19 and a third sweep question), D53 (Scan moved to the row of actions), D54 (a Scans page of sessions shown as steps; no recorder paper; the 0000–FFFF Mode 22 sweep is an optional long sweep started on purpose; continue only on the same car).
- **Not built:** nothing in this spec is missing apart from what D54 dropped. Showing scan results in plain words was a non-goal here and is now review milestone M5.

## Why

Going to the car is hard, and it takes several trips each time something needs discovering. The user wants one visit to gather everything the car will tell us, so that working out what it all means can happen at home from the recordings, with no more discovery trips.

## What the user asked for

- **A full scan** of everything the read-only services allow, on **every module the OBD port can reach**, not only the engine ECU. Reaching other modules widens the board's guard; this is the user's choice (2026-12-21) and is recorded as a new decision before any code.
- **Asking all through each drive:** after a scan, the app keeps asking for every block that answered, while idling, revving and driving, and records the replies, so the meaning of the bytes can be worked out later from how they change.
- **A Scan button** starts the scan. It does not start by itself when the board is plugged in. Drives ask by themselves once a scan exists.
- **Any car,** not only the Verna (the user, 2026-12-21). A car the app does not recognise has no speed or rpm it can read, so the user confirms instead.
- **No gaps that would need another trip:** on a module that accepts Mode 22, every id 0000–FFFF is asked (the user, 2026-12-21). *(Narrowed by D54: only when the user starts the optional long sweep, with the engine running.)*

## Goals

1. One button press with the car parked gives a complete map of which modules answer and which questions each one answers, with every byte of every answer kept.
2. Every drive after that records the answers to those questions over and over, beside the broadcast messages, in the same raw log.
3. Nothing leaves D2's read-only services: 01, 02, 03, 07, 09, 1A, 21, 22. *(Widened by D52: also 06, 0A, 18 and 19.)*
4. If anything looks wrong on the bus, the app falls back to listening only, keeps recording, and writes down why.

## Non-goals

- Working out what the bytes mean. That is later work on the recordings, at home.
- Any service outside D2. No diagnostic sessions, tester present, security access, writes, routines or clearing codes.
- 29-bit ids, other bus speeds, or a second bus. The port has one bus at 500 kbit/s, 11-bit (D13).
- Showing scan results nicely on the phone. A plain list is enough; the reading happens at home.
- The ESP32 adapter. This is the RP2350 board with the Waveshare transceiver.

## Anti-goals (failure even if it works)

- The app sends a frame on an id the car uses for its own messages. That could be taken by a module as a real message.
- A drive's recording is lost or damaged because asking failed. Listening and recording must survive anything the asking does.
- A scan or a drive that is shared contains the car's VIN.
- The app keeps asking after the bus shows trouble.

## Constraints

- **The transmit path is new.** The new transceiver passed the bench loopback on 2026-12-21 (365 of 365). No request has gone out to the car from the RP2350 yet. The first request of the first scan is that first try.
- **The car:** 11-bit, 500 kbit/s. The engine ECU answers at 7E0/7E8 with KWP2000 on CAN; Mode 21 and 1A work, Mode 22 is refused with 0x11 (D13). On 2026-12-12 it answered 37 Mode 21 ids and 12 of 1A 80–9F (D16). Every useful reply is multi-frame.
- **The car's own ids:** the Verna broadcasts 17 ids, all at or below 0x690 (`verna.json`). Wheel speeds are not among them, so other modules may not be on this bus at all. The sweep finds out.
- **Architecture (D27, D36):** the phone decides what to ask; the firmware stays nearly unchanged. `:core` is plain Kotlin, `:ui` is Compose, `:app` is Android. `BoardSession` today can send only `C N V L F`. The reader thread owns the board; `DriveClerk` alone writes drives.
- **Firmware today (D22):** `O` enables transmit; `t` frames must be single-frame requests for D2's services to 7DF or 7E0–7E7; the board sends one flow control per multi-frame reply, to the request id, for a first frame from the request id + 8 within 1.5 s; a frame not sent within 100 ms makes the board silent with `F80`.

## Approaches

**A. The phone asks and the board guards (chosen by the user).** A new part of `:core` decides what to ask, sends `O` and one `t` request at a time through `BoardSession`, and puts multi-frame replies back together as `canlog.py` does. Every request and every reply frame goes into the raw log with the broadcast messages. The firmware changes only its guard and flow control. This is the split D27 chose, and it can be tested against the pretend board.

**B. The board runs the scan itself.** Rejected by D27: much new firmware on a transmit path one day old, and hard to test off the car.

**C. Scan from the Mac with `canlog.py`, the phone only polls.** Needs the laptop in the car, which is the extra trip the user wants to avoid.

**Starting it:** the user chose a Scan button over starting by itself on plug-in.

## The design

### 1. New decision: the address sweep (widens D22's guard)

Recorded as D46 before any code. D2's services do not change.

- **Sweep:** two requests, Mode 01 PID 00 (`02 01 00`, "which values do you support") and then 1A 80 (`02 1A 80`, for a KWP2000 module that ignores Mode 01), to each 11-bit id from 0x700 to 0x7F7, **skipping every id the board has heard on the bus**. The ids are swept upwards, so a module's reply id is heard before the sweep reaches it and is then skipped. Any reply in 0x700–0x7FF within the window counts as a module, a refusal (`7F 01 xx`) included. 7DF is asked once as well, as before.
- **After the sweep,** the full scan goes only to modules that answered.
- **Firmware guard:** a physical request id is allowed if it is in 0x700–0x7F7 and the board has not received a frame with that id since it was switched on. The board keeps this "heard" set itself (2048 bits), so the guard does not depend on the phone. 7DF stays allowed.
- **Flow control:** as today, but for any allowed request id: one "continue to send" to the id asked, for the first first-frame from that id + 8, within the same windows. A module that replies on another id still has its single-frame replies recorded; its multi-frame replies would stop after the first frame. The scan notes this so it can be handled later. (Claude's call: the +8 rule is the ISO 15765-4 and Hyundai convention, and taking any id could answer someone else's conversation.)
- **Firmware version:** `V1012`. The app asks only of a board at 1012 or newer; an older board is recorded from, listening only, as now. *(Superseded: the app asks only of `V1015` (D61).)*

### 2. The scan

Started by the **Scan** button. Available only with the board connected and no scan already running.

**Which car, and whether it is parked:**
- **A car the app recognises (the Verna, D40):** Scan is enabled only when its broadcast speed is zero, and the engine state comes from its broadcast rpm and coolant temperature.
- **Any other car:** pressing Scan asks two things first: "Is the car parked?" (Scan goes no further without a yes) and "Is the engine running?" (the pass label). The app cannot tell if such a car moves, so it does not pause for that.
- **Telling cars apart (Claude's call):** a car is known by the set of ids it broadcasts, the fingerprint `CarCheck` already uses (D40). Step 0, scans and the drive question list are kept per car. The VIN would be surer but is exactly what must never travel, so it is kept only inside that car's scans.

**Step 0 for an unknown car** asks 7DF instead of 7E0, since its engine ECU's id is not known yet.

**Step 0, the first-request check, run automatically at the start of a scan until it has passed once for this car:** one request, Mode 01 PID 00 to 7E0, with the engine off. It passes if the reply arrives, the board reports no fault for 2 s after it, and the broadcast messages carry on at their usual rate. If it fails, the scan stops, the app stays listening only, and the reason is shown and saved.

**Step 1, sweep:** as above, about 500 requests, well under a minute (since D52 three questions an id, about 740).

**Step 2, per module that answered**, in this order, one request at a time:

| Service | What is asked | Requests |
|---|---|---|
| 01 | PIDs 00, 20, 40 … E0 (support lists), then every PID they list | up to ~40 |
| 02 | freeze frame: PID 02 frame 0, then each supported PID, frame 0 | small |
| 03, 07 | stored and pending trouble codes | 2 |
| 09 | 00, then each supported info type (VIN, calibration ids, …) | up to ~10 |
| 1A | 00–FF | 256 |
| 21 | 00–FF | 256 |
| 06, 0A, 18, 19 (D52) | 06 support lists and each listed MID; 0A; `18 00 FF 00`, `18 02 FF 00`; `19 01 FF`, `19 02 FF`, `19 0A`, `19 03`; then `19 04` and `19 06` for each code of 19 02 (at most 32). Before 22, so trouble codes never wait behind the long 22 sweep | 8 + the listed 06 tests, plus 2 a code |
| 22 | first a probe of F190, F187, F189, F18C; if all four are refused with 0x11 (service not supported), stop; otherwise every id 0000–FFFF, the F1xx range first *(superseded by D54: the scan asks the probe only; the full range is the optional long sweep)* | 4, or 65,536 |

About 600 requests per module that does not support 22, or roughly a minute at 50 ms spacing plus reply time. A module that supports 22 adds 65,536 requests, roughly an hour or more. The engine ECU refuses 22, so this happens only if another module accepts it.

**A long scan** is run by the recording service, like a drive, so it keeps going with the screen off and the app in the background, and the phone stays awake. When it reaches the full 22 sweep, the status line suggests starting the engine so the battery is not drained. (Claude's call.) *(Superseded by D54: Start long sweep stays disabled until the engine runs, and the sweep pauses if it stops.)*

**Each result** is one of: answered (with every byte, and the declared length), refused (with the negative response code), no reply, or cut short (the reply stopped part-way). A "please wait" (`7F xx 78`) extends the wait as the firmware does.

**Pass label:** each scan records the engine state at the start, read from the broadcast messages: engine off (0 rpm) or running, with rpm and coolant temperature. The user is expected to press Scan twice: once with the engine off and once at idle. After an engine-off scan, the status line says "Start the engine and scan again" until an idle scan exists. *(Gone since D54: the app has no such hint; checked in the code on 2026-12-22.)* (Claude's call: blocks that change between the two passes show which bytes are live, which narrows the decoding later.)

**Pause and resume:** the scan stops if a recognised car moves, the bus goes silent, or the board faults. Leaving the Scan screen does not stop it; its Pause does. Continue resumes from the next unasked request in the same scan. *(Changed by D54: Continue is the play icon on the running step, allowed only when the same car is plugged in (VIN, else car key); a dropped link is named and the app waits for the user.)*

### 3. Asking during drives

Once a car has at least one finished scan, every drive asks while it records. The question list is made from the newest scan of each engine state:

- every Mode 21 and 22 block that answered on any module, except the identification blocks (22 F180–F19F) and any block whose scan reply holds the VIN's bytes;
- every Mode 01 PID that answered, except the support lists;
- **not** 09 or 1A (identification and the VIN, which do not change; D27's rule that VIN requests happen only in scans), and not 02, 03 or 07. *(D52 adds 06, 0A, 18 and 19 to what drives never ask.)*

**Order (Claude's call):** round-robin through the list, one request at a time, as fast as replies come. Blocks whose bytes were identical in the engine-off and idle scans are asked one round in ten, because they are probably fixed. Mode 01 PIDs are asked every round. The measured rate is recorded; nothing promises a rate.

**Backing off (from the 2026-12-19 design, unchanged):**
- a board transmit fault while the bus is alive: listening only for the rest of the drive, noted in it; two such drives in a row turn asking off until a new scan passes step 0;
- a fault or silence around key-off or cranking (the bus goes silent within 3 s, or, on a recognised car, the engine is starting): expected, not counted;
- ten missed replies in a row with the bus alive: stop asking for 60 s; after three such pauses, listening only for the rest of the drive;
- one request that never answers: dropped from that drive's list.

Asking never delays reading. Requests are sent from the reader thread between reads; the reader never waits on a reply.

### 4. Storage

- **Drives:** nothing new in the folder. The requests (as `t` lines marked as ours) and the reply frames go into `raw-N.log.gz` like any other message, in `canlog.py`'s format, so `canlog.py replay` rebuilds the blocks. `drive.json` gains the asking summary: on or off, why it stopped, requests sent, replies, misses, measured rate.
- **Scans:** their own folder per scan, apart from drives, never counted as a drive (as the 2026-12-19 design said): `scan.json` (time, engine state, board version, step 0 result, modules found, status), `raw.log.gz` (every frame during the scan, broadcast included), and `results.csv` (one row per request: module, service, id, outcome, code, declared length, bytes in hex).
- **The VIN** may sit in scan replies (09 02, 1A 90 and perhaps others). Scans are kept whole on the phone.

### 5. Sharing

- **A scan** can be shared as a zip of its three files, with the VIN found in any reply replaced by `X`s, in `results.csv` and the raw log alike. The VIN to look for is taken from the scan's own 09 02 or 1A 90 reply. (Claude's call.)
- **A drive's share** gains the asked replies. If the VIN is still found in one, it is masked with `X`s rather than the share refused. This widens D37 ("only what the car broadcasts by itself"); the asked blocks are the point of the recording. Drives never ask for the VIN; sharing still checks for it everywhere, as the 2026-12-19 design says.

### 6. The screens

Scanning is a flow of its own, apart from the live screen, so the app stays simple (the user, 2026-12-21).

- **Live screen:** a **Scan** icon in the top bar, beside the clock. Pressing it opens the Scan screen and starts the scan sequence. *(Superseded by D53 and D54: Scan is the first entry of the row of actions above the big button, and it opens the Scans page; a scan starts only from New scan session.)* Nothing else on the live screen changes. While a drive asks, the live screen shows nothing new.
- **The Scan screen** is one step deeper than the live screen, like Drives: Live → Scan, and Back returns one step (`Navigation`, D41). It holds:
  - the questions for a car the app does not recognise ("Is the car parked?", "Is the engine running?"), before anything is sent;
  - one status line, for example `Engine off · 412 of 600 · 1 module`, then `Scan done · 1 module · 52 answers` and the next step if one is due ("Start the engine and scan again");
  - a Pause / Continue / Scan again control;
  - **as its main content, if it fits well, the recorder view** *(built as D49, then removed by D54: a session is shown as numbered steps)* that D41 took off the app (the `RecorderStrip` paper, recoverable from git before commit `dced19d`), showing the scan as it happens: for example a row per module with a mark per question, beside the broadcast rows. How it looks is left to the designers (the user, 2026-12-21);
  - past scans of this car, each with Share. *(Changed by D54: the Scans page lists every scan session; Share is on a session's page.)*
- Past scans are not mixed into the Drives list.

```
 ← Scan                                ⏸
 Engine off · 412 of 600 · 1 module

   (recorder view: what is asked and answered, as it happens)

 Earlier scans
 21 Dec, 18:40 · engine off · 1 module · 52 answers    Share
```

### 7. Testing

- **Firmware host tests:** the heard set, the widened guard (allowed, heard, outside the range, 7DF), flow control for a non-7E0 id, no flow control for a reply on another id.
- **`:core` tests, against the pretend board:** a pretend car with an engine ECU and one more module, answering, refusing, staying silent, cutting short, saying "please wait", and faulting. A test checks that nothing outside D2's services and the allowed ids is ever sent, as ELM Check's guard test does.
- **`canlog.py`:** `replay` rebuilds blocks from a drive that asked from more than one module.
- **On the car, in order:** step 0 with the engine off; the engine-off scan; the idle scan; a short drive with asking; a long drive.

## Decided by the user

- Approach A; scan with a button, not on plug-in (2026-12-21).
- Scanning is a separate flow: a Scan icon in the live screen's top bar opens a Scan screen, with the recorder view as its main content if it fits; its look is for the designers (2026-12-21). *(Superseded by D53 and D54.)*
- All modules reachable from the port, which needs the guard widened (2026-12-21).
- Any car, with the user confirming "parked" and "engine running" on a car the app does not recognise (2026-12-21).
- Every Mode 22 id on a module that accepts the service (2026-12-21). *(Narrowed by D54 to the optional long sweep.)*
- Keep asking during drives so meanings can be worked out later (2026-12-21).

## Claude's calls, open to correction

- The sweep's two questions (Mode 01 PID 00, then 1A 80), its range (0x700–0x7F7) and skipping heard ids, enforced by the board.
- Flow control only for replies on request id + 8.
- The list of what each scan asks, the 22 probe, and skipping 22 when the probe is refused.
- Two passes, engine off and idle, and the hint to run the second. *(The hint is gone since D54.)*
- During drives: no 09, 1A, 02, 03 or 07, no identification or VIN-bearing blocks; probably-fixed blocks asked one round in ten.
- Cars told apart by the set of ids they broadcast.
- Long scans run in the recording service, with a hint to start the engine before the full 22 sweep. *(The hint is superseded by D54's disabled Start long sweep.)*
- Scans in folders of their own; VIN replaced in shared scans; drive shares widened to include asked replies.
- Past scans live on the Scan screen, not in the Drives list.

## Left to the builder

- Class names and where the scheduler sits in `:core`, inside the D36 rules.
- How the pretend car is built.
- The exact wording of the status line, within the examples above.
- The look of the Scan screen and of the recorder view inside it (the designers', per the user).
- Request spacing and timeouts, starting from 50 ms and the firmware's windows, tuned on the car.
