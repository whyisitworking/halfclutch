# Timeline

The latest state is at the top. Each dated block lists what happened, linking to [DECISIONS.md](DECISIONS.md) entries by number. Update "Now" and "Next" whenever something changes.

## Now (as of 2026-12-21)

- **ELM Check** (`elm-check/`) is built, unit-tested (31 tests pass) and installed on the user's phone. It has been run four times on the car with the ₹200 clone (2026-12-12). Neither its six retry settings nor manual flow control (D15) gets a full Mode 21 block through. It now also has a **Scan** (D16), run on the car once (2026-12-12), and a **Watch** (D17), run on the car once (2026-12-12).
- **The car, as measured (D13):** ISO 15765-4 CAN, 11-bit, 500 kbit/s; only the engine ECU (7E8) answers. It speaks KWP2000 on CAN: Mode 21 local IDs 01–05 and service 1A 90 reply; Mode 22 is refused as "service not supported".
- **What the engine ECU offers (scan, 2026-12-12):** 37 Mode 21 ids and 12 service 1A options answer. It identifies itself as a Bosch EDC17. Details in the 2026-12-12 entry and [reports/2026-12-12-scan1.txt](reports/2026-12-12-scan1.txt).
- **OBD port (photo, 2026-12-12):** contacts in pins 4, 5, 6, 12, 14 and 16. One CAN bus (6 and 14), no K-line (7), no second bus on 3/11 or 1/9. Pin 12 is a manufacturer-specific line of unknown purpose; leave it unconnected.
- **The ₹200 clone fails** for extended data: it holds only five frames (34 bytes) of any reply, whatever the frame spacing, line length or block size. Three-frame replies (VIN, 1A 90) are fine. Short replies are fine (185 of 185 RPM reads, 9.2 replies/s).
- **Hardware on hand:**
  - a ₹200 classic-Bluetooth ELM327 clone (reports "ELM327 v2.1"; fails multi-frame replies, see above);
  - a Waveshare RP2350-LCD-1.47 (not used for CAN, see D5).
- **Transceiver bought (2026-12-18):** an SN65HVD230 module for the RP2350 (D18). The user has opened the ELM327 clone's shell to tap its OBD pins, and is buying a breadboard and jumper wires. The user has a 10 kΩ resistor for the R3 pull-up (the user's reading, 2026-12-18). Nothing is wired yet.
- **Perfboard built and firmware flashed (D20, 2026-12-18):** sockets, transceiver and R3 are soldered; R3 stands in column 9. The user's meter checks passed (no 5V–GND short). The listen-only firmware is on the board and answers over USB (`V1010`, `F00`); `canlog.py` opened the port and ran a 5 s capture with 0 frames, as expected with no bus attached. Not yet done: looking at the screen, the bootloader voltage check on GP1, attaching the clone's three wires, any run on the car. Pin order on the RP2350 header is now confirmed from Waveshare's own diagram.
- **First capture from the car (2026-12-18):** the RP2350 on the tapped clone logged 16,091 frames in 15 s (about 1,070 a second) from 17 broadcast ids, engine off. Receive side, transceiver and tap all work. No diagnostic frames yet: the phone was not asking. Whole Mode 21 blocks are still unconfirmed.
- **Transceiver chip faulty (D22):** its receiver works but its driver never drives, confirmed on 2026-12-19 by a clean loopback test on a bare bus with Rs at ground, after the wiring, TX signal, supply and ground were all verified by meter. The firmware's transmit path is therefore still unproven on real hardware. Next (decided 2026-12-19): design a proper PCB in KiCad, discussed first in a separate session. Meanwhile the option remains to replace the chip (TI SN65HVD230DR from a reliable distributor) or the module, loopback-test it on a bare bus, then reattach the clone's CAN wires. The clone's CAN-H and CAN-L wires are currently unsoldered.
- **New transceiver passes the loopback test (2026-12-21):** the Waveshare CAN board, wired to the RP2350, echoed 365 of 365 pulses on a bare bus. The transmit path works at the bench. Not yet done: a first guarded request on the car.
- **RP2350 kept, Waveshare CAN board arrived (D26, D44):** the Waveshare SN65HVD230 CAN Board has arrived. The user replaced its right-angle header with 4 straight pins pointing down and removed its 2-pin header and screw terminal. On 2026-12-21 the user chose a new layout (D44): a 9 × 14 double-sided, plated-through dot board, the RP2350 on top in sockets, the CAN board hanging underneath, chip down. Drawn in [dotboard-waveshare.png](dotboard-waveshare.png), with nets and meter checks in [CIRCUIT.md](CIRCUIT.md). Not built. The ESP32-S3-Zero prototype below is put off, not cancelled.
- **Next adapter decided (2026-12-19; D23, D24, D25):** wireless, on a Waveshare ESP32-S3-Zero, with a perfboard prototype first and a PCB after it works. Recommended prototype transceiver board: Adafruit CAN Pal (TJA1051T/3), not yet confirmed by the user. Nothing is bought and no ESP32 firmware exists yet. The RP2350 adapter stays as built, with its faulty transceiver.
- **Mac logger (D19):** `tools/canlog.py` is written and its 17 tests pass, including a capture over a fake serial port. It has never run against the real adapter.
- **Cardiag, the Android app (D27, D36, D37):** the first of five parts is built ([roadmap](superpowers/plans/2026-12-19-cardiag-roadmap.md), [how to build and run it](../cardiag-app/README.md)). An earlier build recorded three real drives in the car without a loss. The single-screen version that replaced it recorded three more, up to 40 minutes, also without a loss (2026-12-20). Past drives can be played on the same screen (D39). Since D41 there are no pages: one live screen, past drives behind a clock icon, and no car name at the top. The second part has begun: a long press records the driver's words.
- **Scan screen drawn (D49), not built:** its look on the website, every state pictured in `docs/design/scan-2026-12-21-*.png`.
- **Driving coach and lessons designed (D47, D48), not built.** Phonon 31M speaks on the user's phone 6–7x faster than real time (2026-12-21). Waiting on a parked pedal test, done with the phone alone, to confirm the clutch and brake bits.
- **The Vgate was never ordered.** The Vgate iCar Pro BT3.0 was never ordered (the user corrected this on 2026-12-12; D6 had recorded it as ordered).
- **DIY adapter:** Waveshare RP2350-LCD-1.47 + SN65HVD230 + can2040, connected over USB (D10), with the transmit line wired and listen-only enforced by firmware (D12). Listen-only firmware in `firmware/`, with an LCD status screen on the second core (D11), compiles for the RP2350 and its core passes host tests; it has never run on the board. No hardware is built yet. The ESP32-S3 plan (D9) is shelved.

## Next

1. Confirm and extend the first byte meanings (see the 2026-12-12 entry) with more focused Watch sessions:
   - only ids 01 and 04 in the box, for a cycle of about 1.5 s instead of 3 s;
   - a slow pedal sweep with the engine off and ignition on;
   - steady holds at higher engine speeds, with marks;
   - a cold start, to pin down the temperature scaling over a wide range.
2. Still unmatched: engine speed, rail pressure, air flow and load. They may sit in the bytes the clone cannot read (beyond byte 34), or need better data.
3. For whole Mode 21 blocks: capture with `canlog.py` while Watch runs on the phone (the tap and receive side work as of 2026-12-18). Background: tap the clone's OBD pins 6, 14 and 5 with soldered wires, so the clone asks and the RP2350 listens (listen-only, existing firmware). Route chosen 2026-12-18; the user will not buy another adapter or a Y-splitter.
4. Optional: BLE support in ELM Check (needed for the Vgate 2S or an ESP32-S3).
5. DIY adapter (D10):
   - buy an SN65HVD230 module (plus a spare) and an OBD plug or extension cable;
   - wire the circuit ([CIRCUIT.md](CIRCUIT.md)) including the R3 pull-up, confirm GP0 and GP1 are labelled on the board's header, check CTX sits at 3.3 V in the bootloader, then build and flash ([firmware/README.md](../firmware/README.md));
   - first run on the car, listen-only, and capture a log;
   - check the LCD status screen on the real board (colours, offset, orientation) and adjust;
   - frame timestamps;
   - sending read requests: guard and flow control wired in on 2026-12-18 (D22); first transmit is on the car, no bench test.
6. A software-stack discussion (deferred by the user at the start).
7. Waveshare module on the RP2350 adapter (D44):
   - take off its 120 Ω resistor (R2) and confirm CAN-H to CAN-L reads tens of kΩ;
   - lay it under the dot board with its pins through row 5, and check its CAN-H/CAN-L holes land on row 12;
   - build the 9 × 14 board: two 9-way sockets, R3 in column 9, the module and its two legs underneath, the runs (one diagonal on the underside) and the three OBD wires in row 14;
   - run the meter checks in CIRCUIT.md, then check GP1 reads about 3.3 V in the bootloader and after boot;
   - ~~repeat the loopback transmit test on a bare bus~~ passed 2026-12-21 (365 of 365);
   - first guarded request on the car (`canlog.py ask`).
8. ESP32-S3-Zero prototype (D23, D24), put off by D26:
   - the user confirms the parts (Adafruit CAN Pal, the LISTEN/TALK switch, the OBD plug, USB power) and buys them;
   - measure the ESP32-S3-Zero's hole diameter and thickness, and the OBD plug's pins, when they arrive;
   - port the firmware: `firmware/core/` unchanged, new board code on the ESP32-S3's TWAI controller, first over USB serial with `canlog.py`, then Wi-Fi;
   - bench-test the transmit path (TWAI self-test with loopback) before the car;
   - then the PCB (D25).
9. Scan and asking (D46): write the build plan, then firmware `V1012`, the app's Scan screen (look drawn on the website, D49) and asking during drives; then on the car: step 0 with the engine off, the engine-off scan, the idle scan, a short drive.
9. Drives on storage (D45, proposed): the user decides. If agreed, first time how long a one-hour drive takes to play and to draw its line on the phone.
9. Driving coach (D47): the parked pedal test with the phone (steps in the coach spec, "Before building"), then the build plan, then the coach; lessons (D48) after it.
9. Cardiag Android app (D27): compare speed and temperature with the dashboard, and pull and replug the cable a few times. On the same drive, long-press the button and speak a few times, at different speeds and with music, to collect the voice samples that decide the voice to text. Then the rest of plan 2 (voice to text, automatic marks) and plan 3 (a drive's details and the file for an LLM). Taps are dropped (D38).

## 2026-12-21

- **The Scan screen drawn on the website (D49, the designers' calls).** A Scan icon beside the clock opens `← Scan`: one status line, the recorder paper with the car's broadcast rows above and a row per module below (a tick per question, tall when answered, red pen only while asking), the two questions for an unknown car, and earlier scans with Share. Every state is pictured in `docs/design/scan-2026-12-21-*.png`. Not built in the app.
- **Driving coach and lessons designed and approved (D47, D48).** A live coach with ten fixed rules, three voice levels, a summary after the drive and a picture-in-picture window; and six lessons, each learn, practise, review. Screens approved from drawings. Designs: [coach](superpowers/specs/2026-12-21-driving-coach-design.md), [lessons](superpowers/specs/2026-12-21-driving-lessons-design.md). Not built.
- **Phonon 31M passed the speed test on the phone.** Gradium's `bench`, built for Android with NDK 28, on the OnePlus (Snapdragon 8 Elite), idle on a cable: a 4.5 s sentence starts in 37–67 ms and is ready in 0.59–0.72 s (6.3–7.6x real time), with 2 or 4 threads. Not tested hot, in the car or on older phones. The user chose the Imogen voice for now. Model and voices are Apache 2.0.
- **Scan and asking designed and approved (D46).** A Scan icon on the live screen opens a separate Scan screen. It sweeps the diagnostic ids for modules, asks each one everything D2 allows (all of 1A and 21, and every Mode 22 id where 22 works), and after that each drive keeps asking for the blocks that answered. Any car; the board's guard is widened to 0x700–0x7F7 for ids the car does not use. Design: [2026-12-21-car-scan-design.md](superpowers/specs/2026-12-21-car-scan-design.md). Not built.
- **Loopback test passed on the Waveshare CAN board.** The user wired the new transceiver to the RP2350. On the bare bus (no car), firmware `V1011` ran the `D` loopback test 73 times: every run echoed 5 of 5 pulses (365 of 365), with the receive pin falling within 1 µs and recovering in 9 µs. The driver's error counter rose by exactly one per pulse, so the receiver saw each one. The old chip had echoed none on a bare bus (2026-12-19). The transmit path now works at the bench; no request has been sent to the car yet.
- Looked at how drives are stored. The compressed raw log suits recording and sharing; nothing keeps decoded values or summaries, so every question re-reads the whole log (about 110 MB of text per hour unpacked). Proposed a decoded file and a summary per drive, and a database only later (D45).

- **The day's design work is told as a story** in [story/2026-12-21-live-screen-rework.md](story/2026-12-21-live-screen-rework.md): the five points, the drawings, the user's choices and why.
- **Architecture review and its fixes (Claude's calls).** An independent review found no bug and the module boundaries intact, and seven things worth fixing, all done:
  - where the user is (the car, the list of drives, a drive being played) is now one small class, `Navigation`, with one Back, so no impossible state can be written;
  - the engine holds the car it draws, instead of taking two pieces of it separately;
  - the profile's cylinder count was dropped, since the firing order already gives it;
  - the EGR rule is written once;
  - the margins, top bar and its icons that every screen shares moved to `Bars.kt`, with one icon button;
  - the action list moved to where the whole app is put together;
  - tests were added for navigation, the firing order and flags.
  
  240 tests pass. Navigation was checked on an emulator, and the build is installed on the user's phone as a release build.
- **Wiring for the Waveshare CAN board chosen (D44).** The board has arrived; the user changed it to 4 straight pins pointing down and took off its 2-pin header and screw terminal. On those pins it is too tall to go under the RP2350, so the D26 plan (upright in a socket) no longer fits. Three single-sided sketches were drawn (under a raised RP2350, beside it, in line past its end); the user turned them down because the new board is double-sided with plated holes. Chosen: the CAN board hangs under a 9 × 14 dot board, chip down, beneath the RP2350, with one diagonal run on each side where 3.3 V and GND swap. No track cuts, no link wires. The user read the pin order on the delivered module (TX, RX, GND, 3.3V from the left, chip facing you, pins at the top) and found CAN-H on the right, not on the left as Waveshare's photo suggested. Drawing: [dotboard-waveshare.png](dotboard-waveshare.png); nets, the pads that must stay apart and the meter checklist: [CIRCUIT.md](CIRCUIT.md). Not built. Still estimated: the module's size and where its CAN-H/CAN-L holes fall.
- **The air was made faster (D42), then set to half of that (D43)** from a demo of five speeds, the user's choice. Fast air is drawn as streaks. The number of cylinders and the firing order now come from the car's profile, and the air's speed and the firing are worked out from them; the drawing still has room for four only. Same on the website. 234 tests pass; installed on the user's phone as a release build.
- **The live screen was reworked from five points of the user's feedback (D41),** each settled from drawings: air in step with the pistons, the speed line from the screen's edge to the right margin with flags on poles, "Mark moment", no Recorder page and no tabs, past drives behind a clock icon, a top bar without the car's name, and a back arrow for the sample drive. The website changed the same way. An independent code review and a UI review found the flags cut off at the top (fixed), banding in the wash under the line (older; fixed to match the website) and smaller faults, most fixed. Not fixed: the live screen forgets the 4-second "Saved" while Drives is open, Drives is not reopened after Android ends the app, and "Engine speed" is faint when nothing is connected (older). 231 tests pass (the Recorder's own tests went with it). Checked on a small emulator, and installed on the user's phone as a release build; not yet tried in the car, and the extra drawing layer under the line has not been timed.
- **First try in another car, a friend's Honda City:** with the adapter in its OBD port, the board's screen said "NO BUS", which means it received no valid message at 500 kbit/s. The car is a 2022 City, the engine was running and the plug was seated twice. Most likely the car has a gateway that passes only diagnostic answers to the port, which community reports describe for many newer cars (not confirmed for this model). If so, Cardiag can read that car only by asking standard read-only questions (service 01), which needs the new transceiver. Not yet checked: which pins the port has.

## 2026-12-20

- **The app no longer assumes the Verna (D40):** it recognises the car by its messages and treats any other as unknown, to try it in a friend's Honda City. A replay also says "Recording" when a drive is being recorded meanwhile (D39). A code review found 3 important and 5 minor faults; two important ones were fixed, the third (a VIN that a car may broadcast) is written down in D40; of the minor ones, a single stray message id still hides the values until the next silence, and a replay remembers types it does not show. A UI reviewer checked all spacing. Tested on an emulator with a pretend other car; not yet with a real one.
- **Three more real drives recorded in the car** with the single-screen version: 24 s, 10.0 min (about 2.5 km, up to 75 km/h) and 40.3 min (about 10.6 km, up to 49 km/h). No gap, no damaged line, nothing dropped by the board, the usual 17 message types. The first use of that version in the car, and the longest recording so far (2,595,011 messages, 12.5 MB). Copied to `captures/phone-drives/` and checked byte for byte. Distances come from the road speed, which is still "likely".
- **Past drives can be played (D39)**, pistons at a third of real speed, the screen stays on with the adapter, and the message count is gone. An independent review found 3 important and 10 minor faults, all fixed; the fixes were not reviewed again. 224 tests pass. Tried on an emulator with the real 40-minute drive, and installed on the user's phone as a release build. Not yet tried there: how long that drive takes to read, how smoothly it plays meanwhile, and the screen staying on with the real adapter.
- **Looked at what others have built** ([research](research/research-prior-art.md)). Claude with an ELM327 is common, and every part of Cardiag exists somewhere; no one product was found with the whole chain. Two public sources decode Mode 21 blocks on related Hyundai diesels, which gives hypotheses to test on `2103` and `211B`.
- **The long press records the driver's words** ([plan 2a](superpowers/plans/2026-12-20-cardiag-2a-spoken-words.md)). The sound is kept beside the drive and never shared. An independent review found 4 important and 6 minor faults, all fixed; 204 tests pass. The end of speech was checked with computer voices in made-up road noise: whole sentences were never cut off, and a single short word was sometimes missed. Not yet tried with a real voice or in the car. Voice to text comes next, chosen on recordings from a real drive.
- **Taps dropped (D38).** The user marks moments with the on-screen button, which already works. A long press on it also records spoken words (next entry).
- **Second strict review of the app, and its fixes.** An independent reviewer graded the code B on the whole (architecture B+, drawing A-, Compose and documentation B-), with no critical fault, 13 important ones and 19 minor ones. Fixed since, among others: damaged lines are now counted in the drive, an adapter that hangs is reopened, a failed share says so, a continued drive gets a new line, a missing permission is named, colours no longer rebuild the screen, and storage is written in larger pieces. 179 tests pass. The fixes have not had a third review. On the phone, on battery, the builds from before and after the fixes drew equally fast (Engine about 60 to 65 frames a second, Recorder about 73), which is slower than the 90 measured earlier that day. The cause was found later the same day: see the next entry.
- **Why the app draws 60 frames a second and not 120.** The phone holds the app to 60 about 2.5 seconds after the last touch, whatever the app asks for. The panel itself often stays at 120: the user saw a steady 120 on Android's refresh-rate overlay, and with that overlay showing 120 the untouched app drew 60.1 to 60.3 frames a second in three 10-second counts. The user finds the motion very smooth as it is. Touched every second, both pages drew 120 a second with no late frame; left alone, 60. Charging makes no difference. The earlier figures of 90, 73 and 60 to 65 most likely mixed touched and untouched time. So D37's 120 Hz is not met while the phone is left alone. Nothing in the app was changed.
- **First real drives recorded with Cardiag.** Three recordings (14.7, 7.5 and 5.2 minutes) through the RP2350 adapter and the phone: 1,750,187 messages, 17 types, no damaged lines, no gaps, at most 20 ms between messages. The phone path, the re-soldered CAN wires and the app all work in the car. Copied to `captures/phone-drives/` (not in git).
- **Several values can be read by listening alone.** The bytes fit the layout Hyundai commonly uses on this bus (recalled, not looked up), and fit each other:

  | Value | Message and bytes | Evidence |
  |---|---|---|
  | Engine speed | 316, bytes 2-3 little-endian / 4 | 0 with the engine off, about 780 at idle, up to 3,512 |
  | Road speed, km/h | 316, byte 6 | its changes match what the phone's motion sensor felt (r = 0.94, 0.83, 0.91); engine speed / road speed falls into the same steps in different drives (28.3, 40.6, 67.8 rpm per km/h) |
  | Engine torque, % | 316, byte 1 x 0.390625 | follows the pedal (r = 0.73 to 0.89) |
  | Accelerator pedal, % | 329, byte 6 x 0.3906 | 0 when idling and coasting |
  | Coolant, deg C | 329, byte 1 x 0.75 - 48 | rose from 76 to 88 in the third recording, then held 82 to 94 when warm |
  | Battery, volts | 545, byte 3 x 0.1015625 | 12.9 engine off, 14.6 running |

  All are **likely** until checked against the dashboard or Mode 01. The scale of torque, pedal and voltage has no independent check yet.
- **The app was rebuilt from the user's feedback on these drives (D37).** One screen that sleeps and wakes, the car's name at the top, real speed, temperature and effort, pistons at a quarter of real speed, dramatic heat, a sample drive cut from the first trip, and sharing a drive as a zip. Split into three modules. 162 tests pass. On the user's phone: no late frame in 4,164; it was read then as the phone limiting the app to 90 Hz, which was wrong (see the entry on 60 and 120 frames a second).
- **A demo page** plays parts of the real drive in any browser: `website/index.html`.
- With the engine stopped, the torque byte reads about 52 %, so effort counts as 0 below 40 rpm.
- After the key is turned off, only the engine computer's messages go on for about 19 s; the others (2C0, 350, 4F0, 580, 690, 5A0-5A2) stop.

## 2026-12-19

- **New Android app discussed and designed (D27).** The user described an app that wakes when the board is plugged in, records real drives, scans for codes and hands the data to an LLM for a technician report. Design written; not yet approved.
- **Live screen look narrowed (D27).** The user leans towards the white, precise mock-ups: moving pistons plus chart recorder. Both are combined in [design/live-screen-combined.html](design/live-screen-combined.html), which the user loved.
- **Live screen split into two pages (D27).** At the user's request: Engine and Recorder pages, with the rest of the screen static and the engine line coloured by load. Approved by the user exactly as drawn and frozen in [design/approved/live-screen.md](design/approved/live-screen.md) (D28). Piston speed may be raised later. 
- **Marking a moment decided (D29).** Exactly four taps heard by the microphone, plus marks the app makes itself. Refined the same day (D30): three taps mark, four taps mark and record the driver's words, which become text on the phone. Not tested; first step is a sound recording from a real drive.
- **Record button added to the live screen (D31).** At the user's request, recording starts with a button instead of by itself. Drawn in [design/live-screen-record-button.html](design/live-screen-record-button.html), awaiting the user's reaction. The driver will speak only English (D30).
- **Remaining app screens drawn.** Home, scan (with the Verna's real results), past drives, one drive and share, in [design/app-screens.html](design/app-screens.html). The user loved them; frozen as the approved look (D33). The light theme became warm paper (D32). Product facts are written in [../PRODUCT.md](../PRODUCT.md).
- **Last app screens drawn** in [design/app-screens-more.html](design/app-screens-more.html) and approved by the user (D34). The animation's drawing load was counted and a rendering approach proposed (Compose Canvas with a measured fallback; design document, section 8b). Not timed on a phone.
- **Cardiag part 1 built (D36).** Listens, shows the live engine and records drives; includes a demo. 157 automated tests pass. Tried on an emulator and, with a pretend board, on the user's phone. The project is in git, pushed to the private repository https://github.com/whyisitworking/cardiag; the car's VIN is kept out of it. Later that evening the user plugged the real RP2350 adapter into the phone, with no car: Android offered the app, the app identified the board (V1011 or newer) and reported a silent bus, as it should. Not yet run in a car.
- **Engine speed probably found in the broadcast traffic.** Id 316 bytes 2-3 (little-endian / 4) read 789-793 in captures `can-20261218-232856.log` and `-232905.log` and 0 in the other two. This fits idle speed; to be confirmed against Mode 01.
- **Live-screen mock-ups made** at the user's request: two ideas in three moods, [design/live-screen-concepts.html](design/live-screen-concepts.html). The choice is open.

- **Wiring checks passed.** With a meter, the user confirmed continuity from the GP1 socket contact to the module's CAN TX pad, no shorts from TX to GND or RX, about 10 kΩ from TX to 3.3 V (R3), the module's resistor at about 10 kΩ with one end on ground, and 3.3 V on the TX pad when powered. The Rs voltage could not be probed with the RP2350 seated.
- **Loopback self-test added and run.** New firmware command `D`: with the bus silent for 2 s (refused otherwise), it pulls GP1 low for 20 µs five times and watches GP0. Result at the bench, clone out of the car: `idle=1 echoed=0/5`. The transceiver does not drive the bus when its TX pad goes low, so the fault is in the module. Photos from 2026-12-18 show the module's one resistor beside the chip's CANH side.
- **Chip-leg measurements (module parts side, pads at top; L = left legs, R = right legs, top to bottom).** To the CAN TX pad: R4 = 0 Ω, R2 = 9.93 kΩ. To GND: R3 = 0 Ω, L4 = 9.91 kΩ. So the chip sits with pin 1 at the bottom right: R4 = D (1), R3 = GND (2), R2 = VCC (3), R1 = R (4), L1 = Vref (5), L2 = CANL (6), L3 = CANH (7), L4 = Rs (8). The TX trace is intact, VCC and GND reach the chip, and Rs has 10 kΩ to ground (slope-control mode). Everything measurable is correct, yet the driver does not drive. Left: a chip that does not accept 10 kΩ on Rs as "on" (clone or counterfeit part), or a dead driver. Next: bridge the module's resistor so Rs goes straight to ground, then retest. Caveat on the loopback test: the unpowered clone was on the bus and may load it, so a bench failure alone is not proof.
- **The transmit path works intermittently.** Added firmware command `H` (hold the transmit pin low for 2 s; same silent-bus rule as `D`) and ran it every 4 s for 3 minutes at the bench while the user metered the wires: CAN-H 1.03 V and CAN-L 1.37 V, steady (low because the unpowered clone loads the bus). The board's own log shows the receive pin not following for the first 32 cycles, then following on and off from about 130 s, then on all of the last 7 cycles. Six quick `D` tests straight after: 5/5, 5/5, 3/5, 0/5, 0/5, 0/5. So the chip's driver is not dead and the firmware does drive the pin; something marginal switches the driver on and off: a poor joint, or the Rs pin sitting near its standby threshold with 10 kΩ. Measured loopback delay at the bench was 5–7 µs, which may be the loaded bench bus and has not been measured on the car.
- **Five-minute monitor: no joint found.** 584 loopback tests over 300 s, twice a second, all failed, with no change of state while the user handled the board. With the end-to-end continuity already verified by the user, a pressure-sensitive joint is now unlikely. Reading can2040's transmit code also shows what the car result means: had the chip driven even one dominant bit, the receiver would have logged parse errors; it logged none in about 600 attempts, so the driver was fully off on the car while the receiver worked. That is the chip's standby (listen-only) state, set by the Rs pin. Leading explanation: this chip does not treat 10 kΩ on Rs as "on". Next: tie Rs straight to ground by bridging the module's resistor.
- **Rs bridged to ground; driver still off at the bench.** The user bridged the module's resistor (L4 to GND now near 0 Ω). Bench results after the bridge: 20 loopback tests and over 100 two-second holds with no echo; CAN-H and CAN-L steady on the meter; the TX point confirmed by meter to swing between 3.3 V and 0 V. So the signal reaches the chip, the chip has power and ground, Rs is at ground, the receiver works and the driver does not drive. Remaining doubt: both bench tests have a confound (the unpowered clone loads the bus; a chip with a dominant time-out would hide a 2 s hold from a meter), so one request on the car is the clean confirmation. Otherwise the module is to be replaced.
- **Decision: replace the transceiver.** The user chose to replace the module without a further car test. Preferred route: a TI SN65HVD230 chip from an authorised distributor, swapped onto the existing module, or a Waveshare-branded board. Not yet ordered. Test the new part with the `D` loopback before reattaching the clone's CAN wires.
- **The "faulty chip" verdict is not yet proven.** Prompted by the user asking whether the clone is doing something: every test since the Rs bridge was at the bench with the unpowered clone still wired to CAN-H and CAN-L. An unpowered transceiver can clamp the bus through its protection diodes (the idle levels of 1.03 V and 1.37 V, against an expected 2.3 V, show it is loading the bus), which can stop the receiver seeing the driver and can push the driver into current limit. That also fits the one minute when the loopback worked, after many long holds. The only clean tests were on the car, and those were all before the bridge. So the bridge may already have fixed it. Clean test needed before buying anything: loopback with the clone's two CAN wires off the module, or one request on the car.
- **Clean bench test failed: the chip's driver does not drive.** The user unsoldered the clone's two CAN wires from the module, leaving a bare bus. With Rs at ground: 20 loopback tests, 0 of 5 echoed each time, and a 2 s hold with the receive pin not following. The clone is ruled out. With the wiring, TX signal, supply, ground and Rs all verified by meter, the transceiver chip itself is at fault. Replace it.
- **Bare-bus meter check, and decision to design a PCB.** With the clone's CAN wires off, two more one-minute runs of the hold pattern: 32 holds and 32 loopback tests, none echoed, and the user's meter showed CAN-H and CAN-L steady. The user decided to design a full PCB for the adapter in KiCad, in a separate session, with a discussion before any design work. Open choices for that discussion: keep the Waveshare RP2350 board or use an ESP32 NodeMCU, and USB power or power derived from the OBD port's 12 V. An existing project of the user's, "light-painting", already has the Waveshare RP2350 board as a KiCad part.

- **PCB discussion, and a change of plan (D23, D24, D25).** A separate session read the project and the user's light-painting KiCad project (its RP2350-LCD-1.47-A symbol and footprint match the board used here: two rows of 9, 17.78 mm apart), then researched from datasheets and sellers' pages. Decided by the user: go wireless on a Waveshare ESP32-S3-Zero (D23); build a perfboard prototype first (D24); the PCB follows, with a buck chip, an OBD connector on the board and JLCPCB assembly (D25, direction only). Main findings: the SN65HVD230's bus pins are rated only −4 to +16 V; a 7805 would overheat at Wi-Fi currents; the ESP32-S3-Zero's 5V pad is USB VBUS with no diode and its pins blip low at power-up; JLCPCB cannot supply an OBD connector; five assembled boards land near ₹7,700. Research notes are in [research/](research/). Not done: nothing bought, no schematic, no ESP32 firmware. The KiCad MCP server was not connected in that session.
- **Change of plan for now (D26):** the user ordered a Waveshare SN65HVD230 CAN Board (Amazon.in B00KM6XMXO) and chose to keep the RP2350 adapter for the time being. A first layout added the module to the existing perfboard; the user then allowed a from-scratch design, so a new 8 × 14 board was drawn with the module upright past the end of the RP2350 ([perfboard-waveshare.png](perfboard-waveshare.png), with a 3D view in [perfboard-waveshare-3d.png](perfboard-waveshare-3d.png)). At the user's request all three OBD wires land together in row 14, with two short links up to the module's screw terminal. Nothing built.

## 2026-12-18

- **First transmit attempts on the car (D22).** Three single requests (`01 0C`), each abandoned by the 100 ms give-up; nothing reached the bus. Added a diagnostic command `E` (driver counters and a read-back of GP1): `try=108 tx=0 err=0`, GP1 low in 5% of samples during attempts. Receive is unaffected (about 1,070 frames a second before and after). Suspects: an open joint between the GP1 socket pin and the module's TX pad, or the SN65HVD230 in standby because its Rs pin (pin 8) is not pulled to ground on this module variant.
- **LCD rotated 180°** in `display.c` at the user's request and flashed. Not yet confirmed on the screen.

- **Transmit enabled in the firmware (D22).** The user did not bring the phone and wants the RP2350 to do the asking, laptop only. Added guarded requests (`t` after `O`), automatic flow control (`core/tester.c`), a 100 ms transmit give-up, and `canlog.py ask`. Firmware version string is now `V1011`. Host tests pass. A Mac-side script for driving the clone over Bluetooth was started and dropped.

- **First capture from the car.** Clone plugged in and tapped, RP2350 on the MacBook, `tools/canlog.py capture --seconds 15`: 16,091 frames, 17 ids (0A0, 0A1, 18F, 260, 2A0, 2C0, 316, 329, 350, 4F0, 545, 580, 5A0, 5A1, 5A2, 5E4, 690). Fastest ids repeat every 10 ms. Log: `captures/can-20261218-232009.log`. Id 316 bytes 2–3 read 0, consistent with the usual Hyundai engine-speed position and the engine being off (not confirmed). No 7E0/7E8 frames, as nothing was asking. Next: run ELM Check's Watch on the phone while capturing.

- The user bought the SN65HVD230 module, opened the ELM327 clone's shell, and is buying a breadboard and jumper wires. This settles the route: tap the clone's OBD pins 6, 14 and 5, with the clone asking and the RP2350 listening.
- Wrote `tools/canlog.py` (D19): logs every frame from the adapter and rebuilds whole diagnostic replies by listening to both 7E0 and 7E8. Tested with frames recorded from the car on 2026-12-12 (the VIN reply and the first five frames of 21 01). Not yet run against the board.
- Breadboard wiring picture added to [CIRCUIT.md](CIRCUIT.md) (`breadboard.png`). Board pin positions in it are illustrative, not checked against the real boards.
- The user switched from a breadboard to separate-pad perfboard and asked for the smallest layout, with the RP2350 in sockets and the transceiver flat with its headers removed. Layout drawn (D20, [perfboard.png](perfboard.png)). Waveshare's pin diagram was fetched this time and confirms GP0/GP1 next to 3V3 and GND. The module is the 4-pin (3.3V, GND, RX, TX) board with a screw terminal sold by Robu.
- The user soldered the perfboard and sent photos of both sides. Sockets and module fit as drawn; R3 was placed outside the socket in column 9; this module has CANH on the left. Open before first power-up: continuity checks between the runs, especially 5V to GND, which looks possibly bridged in the photo.
- The user reported that all meter checks pass, with no short between 5V and GND. Flashed `firmware/build-rp2350/cardiag.uf2` with picotool (loaded and verified); it replaced a program called "light-painting" that was on the board. The board then answered `V` with `V1010` and `F` with `F00`, and `tools/canlog.py capture` ran against the real adapter for the first time (0 frames, no bus connected).
- The user found a 10 kΩ resistor for R3, which is within what the circuit allows (4.7 kΩ or 10 kΩ). Tools needed: soldering iron, multimeter, USB-C data cable.

## 2026-12-14

- The user asked whether a CJMCU-2551 (MCP2551) module would do. It would for listen-only, but it is a 5 V part and out of spec for transmit from a 3.3 V pin. The user chose the SN65HVD230 instead and is ready to order it (D18). [CIRCUIT.md](CIRCUIT.md) is unchanged, since it already assumes that part.
- Shopping list given: two SN65HVD230 modules, a 4.7 kΩ resistor, jumper wires. How the adapter reaches the car's bus (soldered tap on the clone's pins, or an OBD plug) is still open.

## 2026-12-12

- **First run on the car.** The user ran ELM Check with the ₹200 clone (engine running, 14.4 V) and shared the report. Verdict: not reliable for Mode 21/22.
  - Passed: reset, identity ("ELM327 v2.1"), rejecting made-up commands, protocol detection, the 3-frame VIN read, ECU addressing (`AT SH` and `AT CRA` really work) and acceptance of the flow-control commands.
  - Failed: Mode 21 01–05 each stopped at exactly 34 bytes (the first frame plus four consecutive frames) of 40, 41, 75, 38 and 38. Repeating 1A 90 (19 bytes, 3 frames) 15 times gave 7 clean and 8 bad.
  - Speed: 9.2 replies/s on RPM, none lost in 20 s.
- What the run says about the car is recorded in D13. The VIN's tenth character gives model year 2017.
- The cut at the same point every time has two likely causes, not yet told apart: the clone's receive buffer holds about five frames, or its flow-control frame gives a block size of 4 and it never sends the next one. The 2101 read took 853 ms, which fits either. The shared transcript ends partway through that read.

- **Correction:** the user said the Vgate iCar Pro was never ordered. D6 and the 2026-12-10 entry below recorded it as ordered; D6 now carries the correction.
- Added a spaced-frames retry to ELM Check (D14). When extended replies come back cut short, it retries them with its own flow-control frame: first with no gap, then asking the ECU for 10, 25 and 50 ms between frames. A setting that reads everything cleanly stays on for the stability run, and the verdict becomes "only when the ECU is told to space its frames". Added a third simulator profile that needs this setting. 15 unit tests pass; installed on the phone. Not yet run on the car, so whether the clone honours the setting is unknown.

- ELM Check now saves every report, including stopped and failed runs, to the phone at `Android/data/dev.elmcheck/files/reports/` (a dated file plus `latest.txt`), and shows the path on screen. Pull it with `adb pull /sdcard/Android/data/dev.elmcheck/files/reports/latest.txt`. Built and installed; the phone was locked, so no run was made to confirm a file appears.
- For runs at the car the user will bring the MacBook and connect the phone by USB. Wireless debugging over the phone's own hotspot is not expected to work.

- **Second run on the car**, with the retry build. The saved report was pulled over ADB, which confirms report saving works; a copy is in [reports/2026-12-12-clone-run2.txt](reports/2026-12-12-clone-run2.txt).
  - Every retry failed the same way: 34 bytes, under our own flow control and under 10, 25 and 50 ms gaps.
  - The reads got slower as the gap grew, and the 75-byte block slowed by more than the 40-byte one (about +380 ms against +200 ms at 50 ms). So the adapter did send our flow control and the ECU did send every frame, spaced as asked. The clone received them and printed only the first five. It is not being overrun; it has a fixed limit, either on frames held or on output length (five lines is about 140 characters).
  - Each cut-short read takes 0.8 to 1 s, the adapter waiting out its timeout.
  - 1A 90 was clean 15 times out of 15, so the 8 bad repeats in the first run did not recur. The ECU sometimes sends a "response pending" frame (7F 1A 78) first. Speed and stability passed at 8.6 replies/s.
- Added two more retries to tell the two limits apart (D14): spaces off (`ATS0`), and flow control asking for four frames at a time (`30 04 00`). The parser now reads 11-bit CAN lines printed without spaces. 16 unit tests pass; installed on the phone.

- **Third run on the car**, with the two extra retries; report in [reports/2026-12-12-clone-run3.txt](reports/2026-12-12-clone-run3.txt).
  - Spaces off: still exactly five frames, so the limit is a count of frames, not output length.
  - Four frames at a time: the first frame and four more arrived in about 150 ms instead of 850 ms, then nothing. The ECU sent its block of four and waited; the clone never sent a second flow control.
  - Conclusion: the clone holds five frames per request and no adapter setting changes that. The first 34 bytes of each block do read correctly and repeatably.
  - Speed and stability: a warning this time, one timeout and one error in 166 RPM reads (1.2%); 1A 90 clean 15 of 15.

- The user approved extending the read-only guard for manual flow control (D15). ELM Check now tries it after the six settings fail, in two variants, and repeats the stability read the same way if it works. Added a simulator profile that holds five frames. 18 unit tests pass; installed on the phone. Not yet run on the car.

- **Fourth run on the car**, with manual flow control; report in [reports/2026-12-12-clone-run4.txt](reports/2026-12-12-clone-run4.txt).
  - The clone does support `ATCAF0` and `ATCFC0`: the raw request went out and the ECU answered with its first frame alone, as intended.
  - Every flow-control frame the app then sent got NO DATA, in both variants. The app's frame left about 130 to 180 ms after the ECU's last frame.
  - Likely cause, from memory of ISO 15765-4 and not checked against the standard or on the bus: an OBD ECU waits only about 75 ms for flow control before abandoning the reply. A Bluetooth round trip through the phone takes longer than that. The DIY adapter's listen-only log could confirm it.
  - Conclusion: the clone cannot deliver whole Mode 21 blocks by any method available over Bluetooth. Speed and stability passed (9.1 replies/s, 1 NO DATA in 184).

- Built the **Scan** in ELM Check (D16), at the user's request: Mode 21 ids 00–FF and service 1A options 80–9F on the engine ECU, 288 requests, paced, resumable and saved to file. Ran it on the phone against the five-frame simulator: all 288 requests done, the report and CSV were written, and the long block showed its full length with the first 34 bytes. 26 unit tests pass. Not yet run on the car.

- **First scan on the car** with the clone, engine running: all 288 requests in 51 s. Report in [reports/2026-12-12-scan1.txt](reports/2026-12-12-scan1.txt), data in [reports/2026-12-12-scan1.csv](reports/2026-12-12-scan1.csv).
  - **49 answered:** 37 Mode 21 ids and 12 service 1A options. 32 came back whole; 17 were cut short by the clone, with their full length known.
  - **Mode 21 blocks that look like live data** (38 to 75 bytes, starting FF FF FF FF): 01, 02, 03, 04, 05, 06, 07, 27 and F1. Also 0C (50 bytes), 0E (37), 26 (33, read whole) and 08 (114, contains the text date "14-07-16" twice).
  - **Small Mode 21 values** (1 to 4 data bytes, read whole): 09–0B, 0F–1E, 21, 25; 22 is 18 zero bytes.
  - **Identification, service 1A:** 8C reads "ME(D)/EDC17 SB_V05.01.00/1766:ED…", confirming the Bosch EDC17 guessed in D1. 8D "P610.VC0B", 8E and 93 "C0RB40IMNVIHIA5U", 8F starts "00000010:1037550520:P610C01I", 90 the VIN, 91 "39111-2A842" (looks like the Hyundai part number). 21 FA starts "Hattori.Bosch.p_0610.SwitchOver.".
  - **Refused:** 220 with "id not supported"; 17 with code 0x79 (21 89–8A and 90–9E), meaning not looked up.
  - **Two scan weaknesses found:** the ECU's "please wait" frame (7F xx 78) counts towards the clone's five frames, so 21 9F gave 27 bytes of 88; and for 1A 80 the adapter returned after the "please wait" frame, before the real reply, which the scan logged as an error. 1A 8A gave no reply.

- Built **Watch** in ELM Check (D17), at the user's request. Ran it on the phone against the simulator: 225 cycles in 18 s, the CSV and a marker row were written, and Stop finished cleanly. 31 unit tests pass. Not yet run on the car, where a cycle of the default 12 blocks is expected to take 2 to 3 s.
- Scan fix: when the ECU says "please wait" and the reply then comes back missing or short, the request is asked once more with the adapter's longest timeout. Untested on the car.

- **First Watch session on the car**, parked: 38 cycles in 119 s (about 3.1 s per cycle), 873 rows, no marks. Log in [reports/2026-12-12-watch1.csv](reports/2026-12-12-watch1.csv). It covers ignition on with the engine off, a start (voltage dipped to 10.5 V), idle near 780 rpm and a few blips to 1,200 rpm.
  - The ECU supports these Mode 01 values: RPM, speed, load, throttle, pedal, air flow, rail pressure, coolant and intake temperature, commanded EGR, module voltage.
  - Blocks 0C, 0E and 26 never changed; block 05 barely. Blocks 01, 04, 06, 07, 27 and F1 have many changing bytes.
  - **Candidate meanings**, from matching block bytes to Mode 01 values taken up to 3 s apart. Offsets count from the start of the reply, so 0 is `61` and 6 is the first byte after `FF FF FF FF`. All need confirming:
    - `21 01` byte 21: battery voltage, about raw × 0.1 V (correlation 0.99).
    - `21 01` byte 16: accelerator pedal, same scale as the standard value (raw × 100 / 255 %). Byte 17 is half of byte 16 throughout, which fits a second pedal sensor.
    - `21 01` byte 10: commanded EGR, raw × 100 / 255 % (correlation 0.94).
    - `21 01` byte 13, `21 04` byte 29, `21 F1` byte 10: coolant temperature, roughly raw − 53 °C. `21 01` byte 12 and `21 04` byte 8: intake air temperature, roughly raw − 52 °C. Both moved only a few degrees, so the scale is not settled.
    - `21 01` byte 9 rises with engine speed (0 with the engine off, about 26 at idle, 30 at 950 rpm) and byte 23 with air flow, but neither fit is good enough to name.
  - Nothing matched rail pressure, air flow or load well.

- The user sent a photo of the OBD port. The socket is mounted with pin 16 at the top left. Contacts are fitted in pins 4 and 5 (grounds), 6 (CAN-H), 14 (CAN-L), 16 (battery) and 12; the rest are empty. Read from one photo, so worth a second look in person. This confirms the single bus expected in D8.
- The user ruled out buying another adapter or a Y-splitter; only a transceiver for the RP2350. Discussed tapping the clone's pins against running the RP2350 alone; no decision yet.

## 2026-12-11

- Decided to build on the RP2350-LCD-1.47 with can2040 over USB, with transmit allowed behind a jumper and a guard (D10). Started `firmware/` with host-tested ISO-TP and guard code. The guard and ISO-TP tests pass on the host (126 checks). Redrew the circuit for USB power: [CIRCUIT.md](CIRCUIT.md).
- Wrote the listen-only board firmware: can2040 in silent mode, a frame queue, and SLCAN over USB serial. Host tests pass (4 test programs, 1,400 checks) and it builds to `cardiag.uf2` with Pico SDK 2.3.1. Not yet run on the board. The user asked for an LCD status screen using the second core; planned as a later step.
- Chose GP0 for CAN RX and GP1 for CAN TX, based on community pin tables for this board (LCD on GP16–GP21). To be confirmed against the board itself.
- Added the LCD status screen with LVGL 9.2.2 on core 1 (D11), plus host-tested bus statistics. The firmware links at about 398 kB of the 520 kB RAM after trimming LVGL. Host tests: 5 programs, 1,439 checks, all passing. Not yet run on the board.
- Built a desktop preview of the status screen (`firmware/sim/`): it renders the board's own UI code to images in [ui-preview/](ui-preview/overview.png). Split the screen code (`ui.c`) from the LCD hardware code so both share it. Firmware rebuilt and host tests still pass.
- Reduced the circuit to the minimum for listen-only: board, transceiver and OBD plug, six wires, CTX left unconnected. [circuit.svg](circuit.svg) now shows this; the transmit-ready version was kept alongside it (later replaced, see the next entry).
- The user asked for the transmit line to be wired as part of the finished board (D12). [circuit.svg](circuit.svg) now shows CTX to GP1 with a 4.7 kΩ pull-up and no jumper; the firmware holds GP1 high from the start of `main`. Confirmed from the SDK's register definitions that GP1 has a pull-down at reset, which is why the pull-up is required.
- Added a live SDL window to the desktop simulator (`firmware/sim/live.sh`), driven by a pretend bus. It starts and exits cleanly; the keyboard controls were not exercised.
- The user decided to build the DIY module on an AYWHP ESP32-S3 N16R8 board (D9). Checked the board and its CAN (TWAI) support, and designed the circuit ([CIRCUIT-esp32.md](CIRCUIT-esp32.md)).
- Drew the schematic ([circuit-esp32.svg](circuit-esp32.svg)). Discussed BLE versus Wi-Fi for the link to the phone: Wi-Fi is faster and ELM Check already has a Wi-Fi transport; no decision recorded yet.
- Corrected the parts list: the buck is now an LM2596 (40 V), because the P6KE24A clamps at about 33 V, above the MP1584EN's 28 V limit. The user's P6KE39A (clamps at about 54 V) does not suit either buck. Discussed a USB-powered minimal build.
- Considered using the RP2350-LCD-1.47 over USB with the can2040 library instead of the ESP32 (no decision recorded yet). Read the can2040 source at commit 2988d4f (2026-02-26): passing `gpio_tx = -1` to `can2040_start()` gives a silent mode that neither transmits nor acknowledges but still reports frames acknowledged by other nodes. This is newer than the last tagged release (v1.7.0). No patch is needed for listen-only. Not yet tried on hardware.
- Asked about the ESP32-S3-DevKitC and how many CAN buses Indian cars have. The ESP32-S3 is recommended over the RP2350 (D8). We expect one bus at the OBD port.
- Started this decision and timeline log.

## 2026-12-10

- Moved the project from a scratch workspace to `~/Documents/Projects/cardiag/elm-check`, and installed it on the phone via adb.
- The user confirmed their adapter is classic Bluetooth, a ₹200 clone.
- Asked about building an adapter on the RP2350-LCD-1.47 with PIO CAN and no transceiver. Rejected (D5).
- Researched the cheapest reliable adapter (forums; Reddit and Amazon.in were blocked for automated access). Compared the Veepeak Mini (about 29 Dec) with the Vgate iCar Pro (17 Dec). Ordered the Vgate (D6).
- Discussed why good adapters are rare, whether a DIY RP2350 + transceiver build would be reliable, and what others' DIY builds found:
  - the WiCAN receive-overflow problem;
  - a VW ID.3 ESP32 dongle;
  - a Tata Nexon ESP32 logger.
- Discussed passive listening versus active scanning to discover codes (D7), and the parts needed: transceiver count, and an OBD male port or extension cable.

## 2026-12-09

- Project start: researched dongles on Amazon.in and Flipkart for Mode 22 access (D1).
- Discussed costly versus generic ELM327s, whether the Vgate 2S supports everything, and whether a cheap clone can read the codes (D3).
- Built ELM Check, an Android app (D4):
  - a transport layer, a response parser with ISO-TP reassembly, and a read-only guard (D2);
  - nine adapter checks and a fake ELM simulator;
  - verified in the emulator: the genuine profile passes everything at about 38 replies/s, and the bad clone gets a red verdict.
