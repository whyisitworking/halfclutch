# Decisions

Each entry records what was decided, why, and what would change it. Newest at the bottom. Add a new entry rather than rewriting an old one; mark superseded entries as such.

---

## D1. Goal: read the Verna's data, including manufacturer extended data (2026-12-09)

**Decision:** Use an OBD-II adapter on the Hyundai Verna 1.6 CRDi to read live data, including manufacturer Mode 21/22 data, and look for places to optimise.

**Car facts we're working from (not all confirmed):**
- Engine D4FB diesel, most likely the 2011–17 "Fluidic" Verna.
- ECU probably Bosch EDC17.
- Expected bus: ISO 15765-4 CAN, 11-bit IDs, 500 kbit/s.
- Engine ECU at 7E0 (request) / 7E8 (reply); gearbox at 7E1 / 7E9.
- Hyundai of this era likely uses KWP2000 Mode 21 (local IDs) more than UDS Mode 22. Unconfirmed until we probe the car.

**Status:** Active.

## D2. Read-only, always (2026-12-09)

**Decision:** Everything we build stays read-only: no diagnostic sessions, security access, writes, routine control or clearing codes.

**How it's enforced:** `ReadOnlyGuard` in ELM Check only allows services 01, 02, 03, 07, 09, 1A, 21 and 22 (and, since D15, flow-control frames). Any DIY firmware listens only (hardware listen-only mode).

**What would change it:** Only a deliberate decision by the user, recorded here as a new entry.

**Status (2026-12-22):** Active, and widened. D10 and D22 let the RP2350 firmware send guarded read requests instead of only listening. D46 let it ask every module the port reaches, not only the engine. D52 added services 06, 0A, 18 and 19. The allowed services are now 01, 02, 03, 06, 07, 09, 0A, 18, 19, 1A, 21 and 22. ELM Check's `ReadOnlyGuard` still has the old list (D60).

## D3. A cheap ELM327 clone might work, so test it rather than guess (2026-12-09)

**Decision:** Build a small Android app, **ELM Check**, that tests whether a given adapter is good enough for extended data, instead of assuming cheap clones fail.

**Why:** Clone quality is a lottery. Version strings and chip labels (e.g. "v1.5", "PIC18F25K80") prove nothing, according to Car Scanner's developer. The real failure modes are:
- ignoring `AT SH` / `AT CRA`, so it can't address a specific ECU;
- dropping consecutive frames, which breaks multi-frame replies;
- answering OK to every command (fake OKs);
- length limits and slow replies.

ELM Check tests exactly these.

**Correction recorded:** Early advice to look for "v1.5 PIC18F25K80" was wrong and was withdrawn.

**Status:** Built, tested in the emulator, and installed on the user's phone. Run on the car with the ₹200 dongle on 2026-12-12 (result in D13).

**Status (2026-12-22):** moved to `archive/elm-check/` by D60.

## D4. ELM Check: platform and design (2026-12-09)

**Decision:** A native Android app in Kotlin and Compose, chosen by the user over a desktop or Python tool.

- Lives at `elm-check/`, package `dev.elmcheck`.
- AGP 9.2.1, Kotlin 2.4.0, minSdk 26, targetSdk 36.
- Connects over classic Bluetooth SPP or Wi-Fi, and has a built-in simulator with GENUINE and BAD_CLONE profiles.
- Nine checks, then a verdict: GOOD, ADAPTER_OK_CAR_SILENT, BAD or NO_CAR. The report can be shared as text.
- **Not supported yet:** BLE adapters (Vgate iCar Pro 2S, Veepeak BLE versions, an ESP32-S3 build).

## D5. Building our own adapter on the RP2350-LCD-1.47 without a transceiver: rejected (2026-12-10)

**Decision:** No.

**Why:**
- can2040 (PIO software CAN) does support the RP2350, and one PIO block runs one bus.
- But CAN needs a **transceiver** to produce the differential CAN-H/CAN-L signalling at the right voltages and to protect the microcontroller.
- Connecting GPIO pins straight to the bus is unsafe for the board and can disrupt the car's network.

The user then gave up on DIY and asked for the cheapest working adapter (D6).

**Superseded in part by:** D8, a DIY build *with* a transceiver, as a listen-only logger.

## D6. Commercial adapters: ordered the Vgate iCar Pro (classic Bluetooth, BT 3.0) (2026-12-10)

**Decision:** Order the **Vgate iCar Pro BT3.0**, arriving **17 December 2026**. The Veepeak Mini was the forum favourite but wouldn't arrive until about 29 December.

**Shopping rules (from Car Scanner's developer and forums):**
- Avoid adapters with "mini" in the name, anything under $10, Bluetooth addresses starting 11:22:33 or 00:00:00, and the brands KONNWEI, Micro Mechanic, THINMI and KUULAA.
- Good adapters are rare in India because importers stock the cheapest clones, the good brands have thin distribution, and listings are full of copies using the same names.

**The fallback:** If the ₹200 dongle passes ELM Check, use it until the Vgate arrives.

**Correction (2026-12-12):** the order was never placed. The Vgate remains the first choice if an adapter is bought; nothing is on order.

**Note:** The classic Bluetooth (BT 3.0) version works with ELM Check today. The 2S is BLE and would need BLE support (D4).

## D7. Finding codes: scan by requesting, and decode broadcasts passively (2026-12-10)

**Decision:** Use two complementary methods.

1. **Active scan (needs an ELM327 or diagnostic access):**
   - Request Mode 21 local IDs 00–FF, service 1A, and selected Mode 22 ranges on 7E0/7E1.
   - Record which ones reply, and with how many bytes.
   - Pace it and make it resumable, and keep it read-only (D2).
   - This answers "which IDs exist". It does not tell you what the bytes mean.
2. **Passive sniff (needs a raw CAN interface):**
   - Log all broadcast frames on pins 6/14 while driving, with event markers.
   - Decode by correlating changing bytes with known values (RPM, speed, pedal), starting from comma.ai's `opendbc` `hyundai_i30_2014.dbc` (0x316 EMS1, 0x329 EMS2, 0x43F/0x440 TCU, 0x4B0 WHL_SPD, 0x4F0 CLU1).
3. **Y-splitter trick:** Log the bus passively while Car Scanner polls Hyundai-specific values. That reveals request/response pairs whose meaning Car Scanner already knows.

**Why both:** Broadcast traffic only covers what modules share with each other. Values like injector corrections, rail pressure set-points and DPF data usually need requests.

## D8. DIY listen-only logger: ESP32-S3 + SN65HVD230 (under consideration, 2026-12-11)

**Leaning towards:** ESP32-S3-DevKitC (WROOM-1-N16R8) with one SN65HVD230 transceiver.

**Why the ESP32-S3 instead of the RP2350:**
- It has a built-in hardware CAN controller (TWAI), with a real listen-only mode and acceptance filters.
- It has Wi-Fi, and 8 MB of PSRAM for buffering a busy bus.

**Caveats:**
- **BLE only**, no classic Bluetooth, so ELM Check would need BLE support (D4).
- Don't use GPIO 35–37 on the N16R8: the octal PSRAM uses them.
- One CAN controller. A second bus would need an MCP2515 module plus another transceiver.
- Remove the 120 Ω termination resistor (R2) on each SN65HVD230 module. The car already terminates the bus.
- The original ESP32-WROOM-32 is an alternative: it adds classic Bluetooth and has the same TWAI controller.

**How many buses:** Pre-2018 Indian-market cars usually expose one CAN bus at the OBD port (pins 6/14), often wired straight to the powertrain bus with no gateway. So: **one transceiver, plus spares.** An OBD-port photo will confirm it; contacts on pins 3/11 or 1/9 would suggest a second bus.

**Parts list:**
- ESP32-S3-DevKitC (N16R8)
- 2–3 SN65HVD230 modules
- OBD male-to-female extension cable (to tap into the bus without cutting the car's wiring)
- 1 A inline fuse
- 12 V→5 V buck converter (OBD pin 16 is always-on +12 V; ground is pins 4/5)
- Optional: microSD module and a push-button for marking events

**Status:** Went ahead as D9.

## D9. Build the ESP32-S3 logger; circuit fixed (2026-12-11)

**Decision:** The user is building the DIY module from D8, using an **AYWHP ESP32-S3 DevKitC-layout board (WROOM-1-N16R8)** and an SN65HVD230 module. The circuit is in [CIRCUIT-esp32.md](CIRCUIT-esp32.md).

**What was checked:**
- The ESP32-S3 has one built-in CAN controller, which Espressif calls TWAI. It is officially supported in ESP-IDF and the Arduino core, and handles classic CAN at 500 kbit/s with a listen-only mode. It does **not** support CAN FD (not needed for this car), and it has no transceiver, so the SN65HVD230 is required.
- "N16R8" is not an Espressif DevKitC-1 variant. The AYWHP board is a third-party copy built around the WROOM-1-N16R8 module (the module itself is an Espressif part). Copies normally share the DevKitC-1 pinout; the 5V pin and RGB LED wiring vary. Nothing specific to the AYWHP brand was found online, so it gets checked on arrival.
- CJMCU-230 transceiver modules are sometimes fitted with counterfeit chips that fail at 500 kbit/s. Buy spares, or the Waveshare SN65HVD230 board.

**Circuit choices:**
- CAN RX on GPIO4, TX on GPIO5, button GPIO6, battery sense GPIO7, microSD on GPIO10–13.
- **Jumper JP1 on the transmit line, left open.** With it open the transceiver cannot drive the bus, so listen-only (D2) is enforced in hardware as well as firmware. Closing it to send Mode 01/21/22 requests needs a new decision here.
- Power from OBD pin 16 through a 1 A fuse, reverse-polarity diode, TVS and buck converter. Pin 16 is always live, so unplug when parked or deep-sleep on low battery voltage.

**Status:** Superseded by D10 for the board and the link. The power, protection and transceiver wiring still apply if the board is ever powered from the car.

## D10. DIY adapter: RP2350-LCD-1.47 + can2040 over USB, with gated transmit (2026-12-11)

**Decision:** Build the DIY adapter on the **Waveshare RP2350-LCD-1.47** the user already owns, not the ESP32-S3 (D9). It connects to the phone or laptop by **USB**, which also powers it.

- **CAN bus layer:** the **can2040** library (software CAN on the RP2350's PIO), pinned to commit `2988d4f` (2026-02-26) or later. We use it as-is and do not write our own PIO CAN.
- **Our own code, test-first on the host:** ISO-TP, the read-only guard and the USB protocol. It lives in `firmware/`.
- **Transceiver:** still an SN65HVD230 module with its 120 Ω resistor removed (D5 stands: no transceiver, no bus).

**Transmit is allowed, in two steps:**
1. **Listen-only first.** can2040 started with `gpio_tx = -1` (its silent mode: no transmit, no acknowledge), and jumper JP1 open so the transceiver cannot drive the bus. *(The jumper was dropped in D12.)*
2. **Querying later.** With JP1 closed, the firmware may send read requests. Every outgoing frame passes a guard that allows only single-frame requests for services 01, 02, 03, 07, 09, 1A, 21, 22 to 7DF or 7E0–7E7, and ISO-TP flow-control frames to 7E0–7E7. This is D2 unchanged: sending a read request is still read-only.

**This replaces** the "DIY firmware listens only" line in D2 and D8.

**Why:**
- The board is already here; only a transceiver and an OBD cable are needed.
- USB is the fastest and simplest link, and removes the buck converter, fuse and protection parts.
- can2040 is maintained, supports the RP2350, and has a real silent mode (checked in its source).
- Writing our own CAN transmitter was rejected: its failure modes only show on a live bus, where a bug can disturb the car.

**Known gaps:**
- No Wi-Fi or Bluetooth on this board.
- ELM Check has no USB transport yet.
- can2040 is GPLv3, so distributed firmware would have to be GPL too.
- CAN RX is GP0 and CAN TX is GP1, chosen from community pin tables; Waveshare's own pin table could not be fetched, so confirm against the board.
- First transmit tests happen on the bench against a second node, not on the car.

The circuit is in [CIRCUIT.md](CIRCUIT.md).

**Status (2026-12-22):** Built (D20, 2026-12-18), and in use on the car: it sent the 3,109 questions of the first scan on 2026-12-22. The jumper was dropped by D12 and the bench test by D22. The guard's ids were widened by D46 (0x700–0x7F7, unheard ids only) and its services by D52. The firmware now runs `V1015` (D61).

## D11. Status screen: LVGL on the second core (2026-12-11)

**Decision:** Use the board's 1.47" LCD for a status screen, drawn with **LVGL 9.2.2** running entirely on **core 1**. CAN reception and USB stay on core 0.

- **Why a second core:** drawing to the LCD takes milliseconds per update. On its own core it cannot delay the CAN interrupt or the USB stream.
- **How the cores share data:** core 0 writes plain 32-bit counters; core 1 only reads them. No locks.
- **What the screen shows:** bus status (LISTENING / NO BUS), frames per second, total frames, distinct IDs seen, dropped frames, driver overruns and whether a USB host is connected. Decoded values such as RPM come later, once we know the car's messages.
- **Layout:** portrait, 172 × 320.
- **LCD pins:** ST7789 on SPI0: DC GP16, CS GP17, SCK GP18, MOSI GP19, RST GP20, backlight GP21 (from community sources, see CIRCUIT.md).

**Constraints found while building:**
- The firmware runs wholly from RAM for CAN timing, so LVGL's code also sits in RAM. With LVGL's defaults it overflowed RAM by 46 kB. It is trimmed to labels only, no theme and no rounded corners, and now uses about 398 kB of 520 kB.
- A richer UI (charts, more fonts) will need either more trimming elsewhere or moving non-critical code back to flash.

**Preview:** `firmware/sim/preview.sh` renders the same screen code on the desktop; see [ui-preview/overview.png](ui-preview/overview.png).

**Status:** Compiles and links, and the layout is checked in the desktop preview. Never run on the board, so the panel's offset, colour inversion and orientation are unverified.

**Status (2026-12-22):** runs on the board: it showed "NO BUS" in the Honda City on 2026-12-21. The panel's offset, colour and orientation are still not checked, and the 180° rotation of 2026-12-18 is not confirmed. Decoded values are not shown yet. D61 added the `LISTEN ONLY`, `ASKING` and `SILENT: TX FAULT` looks, awaiting the user's look.

## D12. Transmit line wired permanently; listen-only enforced by firmware (2026-12-11)

**Decision:** Wire the transceiver's CTX pin to GP1 as part of the finished board, with a pull-up resistor (R3, 4.7 kΩ) to 3.3 V. There is no jumper. The user did not want a board left half-wired.

**This replaces** the jumper (JP1) parts of D10. In D10, an open jumper made transmitting physically impossible. Now the hardware can transmit, and the firmware is what keeps it silent.

**The guardrails:**
1. **R3** holds CTX high whenever the board is not driving it: in reset, in the bootloader and while flashing. The RP2350 puts a pull-down on GP1 in those states, and a low CTX would make the transceiver hold the car's bus dominant. The SN65HVD230 has no dominant time-out.
2. **GP1 is driven high** as the first act of the firmware and is never handed to the PIO.
3. **can2040 runs in silent mode** (`gpio_tx = -1`): no transmit, no acknowledge.
4. **No transmit code** in the listen-only firmware; transmit commands from the host are refused.
5. When querying is added, every frame still passes the read-only guard (D2, D10), and transmit stays off unless deliberately enabled.

**What this gives up:** a hardware guarantee. A firmware bug, or flashing the wrong firmware, could now put frames on the car's bus. Guardrails 1–4 make that unlikely, not impossible. A jumper in the CTX wire remains an optional extra.

**Unchanged:** D2 (read-only), the bench test before any transmitting firmware goes on the car.

**Status (2026-12-22):** Built on 2026-12-18 (D20). The bench test before transmitting was dropped by D22, and guardrails 3 and 4 give way while the host has opened the adapter for requests (D22).

## D13. The car speaks KWP2000 Mode 21 on CAN; the ₹200 clone is not used for it (2026-12-12)

**Measured on the car (ELM Check, 2026-12-12), confirming the guesses in D1:**
- ISO 15765-4 CAN, 11-bit IDs, 500 kbit/s.
- Only the engine ECU answers a broadcast Mode 01 request (7E8). Nothing from 7E9.
- Model year 2017, from the VIN.
- Mode 21 local IDs 01, 02, 03, 04 and 05 exist, with replies of 40, 41, 75, 38 and 38 bytes. Service 1A 90 replies with 19 bytes.
- Mode 22 (F190, F187, F189, F18C) is refused with 0x11, service not supported.

**Decision:**
- Scanning and logging target **Mode 21 and service 1A**. Mode 22 ranges are dropped from the scan plan in D7 for the engine ECU.
- Every useful reply is multi-frame (6 to 11 frames), so an adapter must handle consecutive frames reliably. The ₹200 clone does not (cut at 34 bytes every time), so it is **not used for extended data**. It is fine for Mode 01 values.
- The clone is not usable as it stands; D14 tests whether a flow-control setting rescues it.

**What would change it:** the clone reading Mode 21 cleanly once the ECU is asked to space its frames (a flow-control separation time). Untested.

**Status:** Active.

## D14. ELM Check retries cut-short replies with spaced frames (2026-12-12)

**Decision:** When an extended reply comes back with frames missing, ELM Check retries it with its own flow-control frame (`AT FC SH 7E0`, `AT FC SD`, `AT FC SM 1`), trying in order:
1. `30 00 00`: our frame in place of the adapter's, no gap. If this alone works, the adapter's own flow control was the fault.
2. `30 00 0A`, `30 00 19`, `30 00 32`: ask the ECU to leave 10, 25 or 50 ms between frames. If one of these works, the adapter was being overrun.

Each mangled request is retried three times per setting. The first setting that reads everything cleanly stays on for the stability run. The extended check then reports a warning instead of a failure, and the verdict is the new **GOOD_WITH_SPACING**.

**Why this is still read-only (D2):** flow control is part of the ISO-TP transport that every multi-frame read already uses. No new diagnostic service is sent; a unit test checks that only allowed services go out.

**Cost if it works:** a 75-byte reply at 10 ms spacing takes about 0.1 s longer, so logging Mode 21 blocks gets slower.

**Result on the car (2026-12-12):** none of the four settings helped; the clone still printed five frames. Timing shows the settings did reach the ECU, so the clone is not being overrun. It has a fixed limit on what it holds or prints.

**Added the same day:** two more retries after those four, to find which limit it is:
5. `ATS0`, spaces off, so each frame is a shorter line. More bytes getting through would mean the limit is on output length.
6. `30 04 00`, the ECU sends four frames and waits for another flow control. A clean read would mean the adapter copes with small blocks.

**Result of 5 and 6 on the car (2026-12-12):** both still gave five frames. Spaces off made no difference, so the limit counts frames. With blocks of four the ECU sent four and waited, and the clone never asked for the next block.

**Status:** All six settings tested on the car; none works. The clone holds five frames per request.

## D15. Raw frames and app-sent flow control are allowed in ELM Check (2026-12-12)

**Decision (the user's, 2026-12-12):** ELM Check may switch the adapter to raw frames (`ATCAF0`) and send two kinds of frame itself:
- a single-frame request for one of the services D2 allows, zero-padded;
- an ISO-TP flow-control "continue" frame (`30`, block size, separation time up to 127 ms, zero-padded).

Everything else is refused by `ReadOnlyGuard.checkRawFrame`: other services, first and consecutive frames, flow-control "wait" and "overflow", and any stray bytes. This is the same rule D10 set for the DIY firmware. **D2's list of services is unchanged.**

**Why:** the ₹200 clone holds five frames per request (D14). With the app sending the flow control and asking for four frames at a time, each exchange stays inside that limit.

**How it is used:**
1. The request goes out as a raw frame.
2. The app sends flow control **only after** the ECU's first frame shows a positive reply to that same request. This proves the adapter sent our bytes untouched. If an adapter accepted `ATCAF0` but ignored it, a flow-control frame could otherwise reach the ECU wrapped as a request for service 30, which is not a read.
3. Two variants are tried: the adapter's own flow control off (`ATCFC0`), or the adapter starting each reply with a block of four and the app continuing it.
4. The adapter is put back to normal (`ATCAF1`, `ATCFC1`, `ATFCSM0`) afterwards.

**Result on the car (2026-12-12):** the clone accepted `ATCAF0` and `ATCFC0` and the raw request worked, but the ECU did not continue after any flow-control frame the app sent (NO DATA every time). The app's frame arrives 130 to 180 ms after the ECU's last one; the likely cause is that the ECU waits only about 75 ms (ISO 15765-4 timing, from memory, unverified). So the method does not work over Bluetooth with this clone.

**Status:** Allowed and built; the guard extension stays. It did not rescue the clone.

## D16. Scan built into ELM Check, usable with the five-frame clone (2026-12-12)

**Decision:** Build the active scan from D7 now, on the ₹200 clone, instead of waiting for an adapter that reads whole blocks.

**What it does:**
- Asks the engine ECU (7E0) for Mode 21 ids 00–FF and service 1A options 80–9F: 288 requests, 50 ms apart. Mode 22 is left out (D13).
- Records for each: answered, refused (with the ECU's reason), no reply, or error.
- For answers, records the length the ECU declared and the bytes read. A reply the adapter cut short still counts as found; its first frame gives the full length.
- After the first cut-short reply it sets flow control to four frames at a time (`30 04 00`), so later cut-short reads return in about 150 ms instead of 850 ms, and restores the default at the end.
- Writes each result to `scan-partial.csv` as it goes. A stopped or failed scan resumes from there. A finished scan saves `scan-<time>.txt`, `latest-scan.txt` and `latest-scan.csv`.
- Stops if the adapter gives five errors in a row.

**Read-only (D2):** only services 21 and 1A are requested, plus one Mode 01 request to connect. A unit test checks this.

**Limits:** engine ECU only, 11-bit CAN only. It tells us which ids exist and their bytes, not what the bytes mean.

**Status:** Built, unit-tested and run on the car on 2026-12-12 (49 of 288 answered; see TIMELINE).

## D17. Watch: log Mode 01 values and Mode 21 blocks to CSV (2026-12-12)

**Decision:** Add a Watch to ELM Check that logs, in a loop until stopped:
- every standard Mode 01 value the ECU says it supports from a fixed list of 14 (RPM, speed, load, throttle, pedal, air flow, manifold and rail pressure, coolant, intake and oil temperature, EGR, voltage, fuel rate), decoded with the usual SAE scaling;
- the raw bytes of a chosen list of Mode 21 ids, by default the twelve that looked like live data in the scan: 01–07, 0C, 0E, 26, 27, F1. The list is editable on screen; fewer ids means faster cycles.

**Why:** the scan shows what exists, not what it means. Logging blocks beside known values lets us match bytes that move together.

**Details:**
- One CSV row per reading: time, cycle, request, name, value, unit, declared length, bytes. Saved as `watch-<time>.csv` and `latest-watch.csv` in the reports folder.
- A **Mark this moment** button adds a numbered marker row.
- Anything that does not answer in the first cycle is dropped from later cycles.
- With the five-frame clone, each block is logged as its first 34 bytes.
- The screen is kept on during any run.

**Read-only (D2):** only services 01 and 21 are requested. A unit test checks this.

**Status:** Built, unit-tested and run on the car on 2026-12-12 (first candidate meanings in TIMELINE).

## D18. Transceiver: SN65HVD230, not MCP2551 (2026-12-14)

**Decision:** The RP2350 adapter uses an SN65HVD230 module, as [CIRCUIT.md](CIRCUIT.md) already assumes. Buy two.

**Why:**
- It runs at 3.3 V, the same as the RP2350, so no level shifting on either line.
- The MCP2551 (CJMCU-2551) the user asked about is a 5 V part. It would do for listen-only with a divider on the receive line, but its transmit input wants at least 3.5 V for a high, which a 3.3 V pin does not give. That would block the later step of sending requests.
- Two, because CJMCU boards often carry fake chips that fail at 500 kbit/s.

**Status:** Chosen by the user on 2026-12-14. Bought and in use by 2026-12-18.

## D19. Mac-side logger: one standard-library Python script (2026-12-18)

**Decision:** `tools/canlog.py` reads the RP2350 adapter's SLCAN stream over USB serial and writes two files per session into `captures/`:
- `can-<time>.log`: every frame, with the time it arrived at the Mac in milliseconds;
- `blocks-<time>.csv`: each diagnostic reply rebuilt from its frames, with the request that caused it, its declared and received length, and a status (`ok`, `short`, `gap`, `refused`).

`canlog.py replay <log>` rebuilds the blocks again from a saved log.

**Why:**
- The clone asks and drops frames; the RP2350 hears all of them (the clone-tap route chosen on 2026-12-18). Something has to stitch them back into whole Mode 21 blocks.
- The raw log is kept separately so that a mistake in the stitching loses nothing.
- Standard library only (`termios`, no pyserial), so there is nothing to install.

**Read-only (D2):** the script writes only `C`, `S6`, `L`, `V` and `F` to the adapter, none of which sends a CAN frame. Anything else is refused by `check_command`, and a test checks this. The firmware refuses transmit commands as well (D12).

**Limits:**
- Times are arrival times at the Mac, not bus times; the firmware does not timestamp frames yet.
- It follows one conversation: requests on 7E0, replies on 7E8.

**Status:** Written and unit-tested on 2026-12-18. Opened the real adapter and captured for 5 s the same day, with no bus attached (0 frames). Captured 16,091 frames from the car later that day (broadcast only); diagnostic reassembly not yet run on live data.

## D20. Build on perfboard, transceiver flat under the RP2350 (2026-12-18)

**Decision:** Build the adapter on an 8 × 14 hole piece of separate-pad perfboard instead of a breadboard. The RP2350 board plugs into two 9-way sockets, screen up. The SN65HVD230 module, with its headers and screw terminal removed, lies flat between the sockets underneath it. Layout and solder runs are in [CIRCUIT.md](CIRCUIT.md).

**Why:**
- The user asked for the smallest layout, chose perfboard, wants the RP2350 removable and the module mounted flat.
- Waveshare's pin diagram puts GND, 3V3, GP0 and GP1 on four neighbouring pins, so the module's four pads reach them with four short runs that never cross.
- R3's legs double as the module's TX and 3.3V pins, so the resistor needs no holes of its own.
- The CAN wires solder straight into the module, keeping the tap short.

**Circuit unchanged:** same connections as D10/D12/D18; R3 is 10 kΩ.

**Status:** Built by the user on 2026-12-18, with R3 moved to column 9 outside the socket (see "As built" in CIRCUIT.md). The sockets and module fit as drawn. The user's meter checks passed and the firmware was flashed the same day. Connected to the car through the clone tap on 2026-12-18 and received traffic.

## D21. Not used

No decision was ever recorded under this number (checked in git history, 2026-12-22).

## D22. The RP2350 sends read requests itself; first transmit on the car (2026-12-18)

**Decision:** The firmware may now transmit: guarded read requests from the host, plus the ISO-TP flow control for their replies. The first transmit happens on the car, without the bench test D10 asked for. Decided by the user on 2026-12-18.

**This replaces** the "bench-test against a second node before it goes on the car" step in D10, and guardrails 3 and 4 of D12 while the host has opened the adapter for requests. D2 is unchanged: the same read-only services, nothing else.

**Why:** The user wants to work from the laptop alone, with the RP2350 doing the whole job. There is no second CAN node to bench-test against, and the user will not buy one. The clone stays plugged in only as the connector to the port.

**The guardrails:**
1. **Silent by default.** After power-up, after `L` or `C`, when the USB host goes away and after a transmit fault, can2040 runs with no transmit pin and GP1 is held high. Only the host command `O` enables transmit.
2. **One guarded path.** The only frames given to the CAN driver are (a) a host `t` command that is an 8-byte ISO-TP single frame for service 01, 02, 03, 07, 09, 1A, 21 or 22 to 7DF or 7E0–7E7, and (b) one "continue to send" flow-control frame per multi-frame reply to such a request. Both pass `guard_tx_frame_allowed()` immediately before transmit. Host-supplied flow control, multi-frame requests, extended and remote frames are refused.
3. **Flow control only for our own requests.** It is sent only to the ECU we asked, only for the first frame that follows our request, and only within 1.5 s (5.5 s after a "please wait"). The clone's conversations are never answered.
4. **Give up, don't retry.** A frame not sent within 100 ms makes the adapter go silent and report a fault (`F80`).
5. **The Mac tool checks too.** `canlog.py ask` builds every request with `request_frame()`, which refuses anything but those services.

**Risk accepted:** a transmit bug could disturb the car's bus until the board is unplugged, and modules might store communication fault codes, which we do not clear (D2). The first try is one request with the engine off.

**Status:** Flashed and tried on the car on 2026-12-18. The guardrails worked, but no frame went out: the transmit signal does not reach the bus (see TIMELINE).

**Status (2026-12-22):** the hardware check found the transceiver chip faulty (2026-12-19). Its replacement, the Waveshare CAN board (D26), passed the bench loopback on 2026-12-21. The first requests on the car went out in the scan of 2026-12-22: 3,109 questions, firmware `V1014`. D46 widened the request ids and D52 the services.


## D23. Next adapter: wireless, on a Waveshare ESP32-S3-Zero (2026-12-19)

**Decision (the user's):** The next adapter is built around a **Waveshare ESP32-S3-Zero**, linked to the laptop over **Wi-Fi**, with the board's native USB kept as a wired fallback. The LCD is given up: the adapter sits under the dash where nobody looks at it.

**This replaces** the RP2350-LCD-1.47 as the controller for new hardware (D10, D11, D20). The RP2350 perfboard stays as it is; its transceiver chip is faulty (see TIMELINE 2026-12-19).

**Why:**
- The user found the cable to the laptop the clumsy part of the 2026-12-18 setup and wants no cable.
- Wi-Fi carries the full bus (about 1,070 frames a second, roughly 27 kB/s) with room to spare. Bluetooth would be marginal.
- The ESP32-S3 has a hardware CAN controller (TWAI). Its listen-only mode sends no frames, acknowledgements or error signals, and the chip's errata (v1.4) list no TWAI fault.
- Native USB lets the port be done in two steps: first over USB with the existing `canlog.py`, then Wi-Fi on top.
- `firmware/core/` (guard, ISO-TP, SLCAN, flow control, queue) is hardware-independent and carries over. The board code (`firmware/src/`) is rewritten; can2040 and LVGL are not used.

**Facts about the board that the design must respect** (Waveshare pinout, schematic and drawings; Espressif datasheet; read 2026-12-19, notes in [research/research-esp32-s3-zero.md](research/research-esp32-s3-zero.md)):
- 18.00 × 23.50 mm, 9 holes per long edge at 2.54 mm, rows 15.24 mm apart, first hole 1.59 mm from the USB-end edge. Hole diameter and board thickness are not on the drawing: measure the real board.
- Top view, USB at top. Left: 5V, GND, 3V3, GPIO1–6. Right: TX (GPIO43), RX (GPIO44), GPIO13 down to GPIO7.
- **The 5V pad is USB VBUS directly**, with no diode. A second 5 V source needs a series Schottky and must sit below the laptop's 5 V.
- **Ordinary header GPIOs drive low for about 60 µs at power-up.** On the CAN transmit line that would disturb the car's bus at every plug-in, so the transceiver must be held silent by hardware from the first instant (D24).
- Proposed pins: CAN TX on GPIO5 with a 10 kΩ pull-up to 3V3, CAN RX on GPIO6. Avoid GPIO43, GPIO3, GPIO45.
- GPIOs are not 5 V tolerant.

**D2 is unchanged:** the same read-only services, and silence is the default state.

**Not yet verified:** whether the power-up blip also occurs on other resets; pin states in USB download mode; that USB serial and Wi-Fi run together.

**Status:** Decided. No ESP32-S3-Zero bought yet.

**Status (2026-12-22):** put off, not cancelled, by D26. Nothing bought.

## D24. Perfboard prototype first; PCB after it works (2026-12-19)

**Decision (the user's):** Build a perfboard prototype of the D23 adapter with a ready-made transceiver board before spending on a PCB.

**Why:** about ₹1,500 against roughly ₹7,700 landed for five assembled PCBs, and it proves the ESP32 firmware and the transmit path first. The transmit path has never worked on any hardware here.

**Proposed parts (recommended, not yet confirmed by the user):**
- **Transceiver board: Adafruit CAN Pal (product 5708).** Carries an NXP TJA1051T/3, makes its own 5 V from 3.3 V with a charge pump, has its termination on a slide switch (set OFF) and its silent pin on a pad (SLNT). Evelta, ₹560.50 incl. GST, in stock on 2026-12-19. Its Vcc must go to the 3V3 pad: fed from 5 V, its RX pin would put 5 V into the ESP32.
- **Hardware listen-only switch:** 10 kΩ from SLNT to 3V3 and a switch from SLNT to GND. Open means the transmitter is disabled in hardware. Asked of the user on 2026-12-19, not yet answered.
- **Power:** a USB power bank or car-socket USB charger into the ESP32's USB port, so the prototype has no 12 V circuit.
- **OBD plug:** DNA Tech India, shelled male ₹156.94 or bare male ₹188.80; 4 mm pin spacing, so wires are soldered on. Pins used: 5 (ground), 6 (CAN-H), 14 (CAN-L).

**Rejected for the prototype:**
- Unbranded SN65HVD230 modules: the type that failed.
- TJA1050, MCP2551 and plain TJA1051 modules, and the MCP2515 + TJA1050 SPI module: 5 V on the receive pin, and the MCP2515 is redundant with the ESP32's own controller.
- Waveshare SN65HVD230 CAN Board: usable runner-up, but its 120 Ω resistor must be desoldered, it has no listen-only pad, and it was out of stock at the cheaper sellers.

**Status:** Decided to prototype first. Parts not yet confirmed or bought.

**Status (2026-12-22):** put off with D23 by D26. The CAN Pal was not bought.

## D25. PCB direction, for after the prototype (2026-12-19)

**Not final.** These are the user's stated preferences and the findings so far; they are fixed only when the prototype works and the user confirms.

**The user's preferences:**
- A real PCB, with the OBD-II male connector soldered on it, so no clone is tapped.
- Powered from OBD pin 16 through a **buck converter chip on the PCB**, copied from the datasheet circuit.
- **JLCPCB assembles the surface-mount parts**; the user has only a large soldering iron and solders the through-hole parts.
- Used about an hour a month and unplugged otherwise, so battery drain and a power switch do not matter.

**Findings (JLCPCB parts pages and datasheets, read 2026-12-19; notes in [research/](research/)):**
- **Buck:** TI LMR51610 (C20539658), 4–65 V in, 70 V absolute maximum, about 92% efficient at this load. Front end: 60 V resettable fuse, series Schottky, SMBJ33A TVS, bulk capacitor. A 78M05/7805 was ruled out: about 1.4 W at 150 mA puts it over its 125 °C limit (free-air figures).
- **Transceiver:** NXP TJA1051T/3 (C38695): ±58 V bus pins, transmit time-out, silent pin. The SN65HVD230 (C12084) is rated only −4 to +16 V on the bus pins and has no time-out, which is thin for a 14.4 V car; this reverses D18 for new hardware. The TJA1051 needs at least 4.5 V, so it is fed from the buck's 5 V before the Schottky that feeds the ESP32.
- **OBD connector:** JLCPCB cannot supply one. It is bought in India and measured before a footprint is drawn.
- **ISO 15765-4 (2005 edition, clause 8.4):** the tester has no CAN-H to CAN-L termination; 100 Ω + 560 pF from each line to ground is specified.
- **Assembly:** qualifies for JLCPCB's economic assembly (one side, 2–50 boards). About $8 setup, $1.50 stencil, $3 per Extended part type.
- **Landed cost for five assembled boards:** about ₹7,700 likely, ₹4,000–11,000 range, at 30.98% duty and a courier fee near ₹1,000. Based on estimated part prices and one first-hand Indian delivery report.

**Status:** Direction only. Design starts after the prototype works. The KiCad project will go in `hardware/`.

## D26. Keep the RP2350 for now, with a Waveshare SN65HVD230 CAN Board (2026-12-19)

**Decision (the user's):** Keep using the RP2350 adapter for now. Replace its faulty transceiver module with a Waveshare SN65HVD230 CAN Board, which the user ordered on 2026-12-19 from Amazon.in (listing B00KM6XMXO). The new module keeps its soldered pin headers.

**What this changes:**
- The ESP32-S3-Zero prototype (D23, D24) is put off, not cancelled. The Adafruit CAN Pal recommended in D24 was not bought.
- The firmware is unchanged: GP0 receives and GP1 transmits (D10).

**How it is wired (drawn, not built):** [perfboard-waveshare.png](perfboard-waveshare.png) and the section "Rebuild around the Waveshare module" in [CIRCUIT.md](CIRCUIT.md). The user allowed a from-scratch layout, so it is a new 8 × 14 perfboard, no wider than the RP2350. The module stands upright in a 4-way socket past the end of the RP2350. Four solder runs, no wire links. The 2026-12-18 board is left as it is.

**Known about the module (Waveshare's schematic and wiki photo, read 2026-12-19):**
- Header order is 3.3V, GND, CAN RX, CAN TX, on a right-angle 4-pin header.
- A 120 Ω resistor is soldered across CAN-H and CAN-L with no jumper. It has to come off for use on the car (ISO 15765-4: a tester has no termination).
- Rs goes to ground through 10 kΩ (slope control), which is fine at 500 kbit/s.
- The bus pins are rated only −4 to +16 V (see D25); that weakness stays.

**Not verified:** that the unit delivered is a genuine Waveshare board (the Amazon page could not be opened from here; the listing was identified by a web search), and the module's size.

**Status (2026-12-22):** Module delivered by 2026-12-21. It passed the bench loopback on 2026-12-21 and carried the first scan on the car on 2026-12-22. The D26 wiring was never built. The module arrived with its pins changed; the layout is replaced by D44 (2026-12-21). The rest of this decision stands.

## D27. A new Android app for recording real drives, separate from ELM Check (2026-12-19)

**Decision (the user's):** Build a new Android app that connects to the RP2350 adapter over USB. It is dormant until the board is plugged in, records drives in the background, scans for supported codes, and shares recordings with an LLM, which writes a report for the technician.

**Chosen by the user in discussion:**
- **Car:** the Verna only at first, with everything car-specific kept in a separate profile so other cars can follow.
- **Diagnosis:** the app makes a package to share with any LLM. No diagnosis inside the app and no API key.
- **Context:** motion and slope from the phone's sensors. No GPS.
- **Structure:** the phone does the recording, scheduling and decoding; the firmware stays nearly unchanged. Rejected: scheduling on the board (major firmware work on an unproven transmit path) and extending ELM Check (built around AT commands).

- **Look (2026-12-19):** a precise drawing on white paper: moving pistons and a chart recorder, as two pages with the other elements static.

**D2 is unchanged:** the same read-only services.

**Status (2026-12-22):** Design in [2026-12-19-cardiag-app-design.md](superpowers/specs/2026-12-19-cardiag-app-design.md), approved by D35. The app is built (D36 onward) and on the user's phone. Not built from the design: voice to text, automatic marks, a drive's details and the file for an LLM.

## D28. The live screen design is approved as drawn (2026-12-19)

**Decision (the user's):** The two-page live screen, Engine and Recorder, is recorded exactly as it is. The frozen reference and its exact values are in [design/approved/live-screen.md](design/approved/live-screen.md).

**Open:** the user may want the pistons to move a little faster; to be adjusted later.

**Status (2026-12-22):** Built (D36). Changed since by D37, and the Recorder page was removed by D41. The rest of the app's design was approved by D35.

## D29. Mark moments with four taps and automatically (2026-12-19)

**Decision (the user's):** While driving, a moment is marked by tapping the dashboard or window exactly four times, heard by the microphone. More or fewer taps do not count, so a rumble strip does not trigger it. The app also marks sudden jerks and odd engine behaviour by itself. The on-screen button stays.

**Why:** Pressing a button on the screen could distract the driver. The user often drives one-handed and finds tapping easy.

**Rejected for now:** a spoken phrase, a whistle, the motion sensor as the tap detector, steering-wheel buttons, and a car control read from the bus. A small Bluetooth button is the fallback if taps prove unreliable.

**Status:** Tap counts changed by D30. Taps dropped by D38, never built; the automatic marks and the button stand.

## D30. Three taps mark; four taps mark and record the driver's words (2026-12-19)

**Decision (the user's):** Three taps only mark the moment. Four taps mark it and record the driver speaking; reliable voice to text turns that into written words. This changes the tap counts in D29.

**How, as Claude's calls:** voice to text runs on the phone and offline, after the drive. The sound of the words is kept on the phone so mistakes can be corrected; only the text is shared. The engine is chosen by testing on the driver's own voice in the car.

**Language:** English only (the user, 2026-12-19).

**Status:** Taps dropped by D38, never built. The words are still recorded, started by a long press (D38).

## D31. Recording starts with a Record button (2026-12-19)

**Decision (the user's):** The app is not always recording. The main button first reads "Record". Once recording starts it becomes "Something felt off", with a stop-recording symbol beside it. This replaces the earlier plan to start recording by itself when the car's traffic appears.

**Rule (the user's):** starting a recording changes only the buttons and the "Recording" status at the top. Being connected with the app open is intent enough to show full live telemetry.

**As Claude's calls:** before Record is pressed, nothing is saved and the microphone is off. Recording also stops by itself when the car goes silent for 60 seconds or the board is unplugged. Pressing Record within 60 seconds of an accidental stop continues the same drive.

**Status (2026-12-22):** Drawn in [design/live-screen-record-button.html](design/live-screen-record-button.html) and built (D36). "Something felt off" was renamed "Mark moment" by D41.

## D32. The light theme looks like paper (2026-12-19)

**Decision (the user's):** The light theme has a paper-like background, not an absolutely bright white.

**Clarified by the user the same day:** "By paper I didn't mean paper texture. I meant a warmish off white background." So it is a plain colour, #f3efe6, with no grain, on every screen. The night theme is unchanged.

**Status (2026-12-22):** Applied to [design/live-screen-record-button.html](design/live-screen-record-button.html) and [design/app-screens.html](design/app-screens.html), and built: the app's paper colour is #f3efe6 (`ui/Paper.kt`).

## D33. The look of the whole app is approved (2026-12-19)

**Decision (the user's):** On seeing the live screen with the Record button and paper background, and the Home, Scan, Past drives, One drive and Share screens, the user said "This is too beautiful!". This is taken as approval of their look. Frozen copies are in [design/approved/](design/approved/).

**Not covered:** the parked check, focus areas, permissions, deleting a drive, and empty or error states, which are not drawn. The design document as a whole (D27) is not yet approved.

**Status (2026-12-22):** Approved look, built in part. The live screen, Scan, past drives (now History) and sharing are built. The Home screen was dropped by D37, and the scan screens were redrawn by D49 and D54. One drive's detail page is not built; a past drive plays on the live screen instead (D39).

## D34. The last app screens are approved (2026-12-19)

**Decision (the user's):** First-time setup, teaching taps, the parked check, choosing areas, live while only listening, problem messages, settings, empty and deleting states, words being written down and the list of answered codes are approved as drawn. Frozen in [design/approved/app-screens-more-2026-12-19.html](design/approved/app-screens-more-2026-12-19.html).

**Drawing method, proposed to the user in the same discussion:** Compose Canvas, with a separate drawing surface as the fallback if it fails a timing test on the user's phone (design document, section 8b).

**Status (2026-12-22):** Look approved; the design document was approved by D35. The taps page was dropped by D38. Not built: first-time setup, the parked check, choosing areas, settings, deleting a drive and the list of answered codes.

## D35. The Cardiag app design is approved (2026-12-19)

**Decision (the user's):** The [design document](superpowers/specs/2026-12-19-cardiag-app-design.md) is approved as a whole, after the 14 most important of Claude's choices were listed to the user. This settles D27's open status.

**Status (2026-12-22):** Approved, and built in parts from D36 onward.

## D36. Part 1 of the app: how it is built (2026-12-19)

**The user's:** no more lines on the Recorder page than in the approved picture, because more of them flicker. Use the user's phone for testing (first forbidden, then allowed the same day).

**As Claude's calls, after an independent strict review (architecture C+, coding B-, "not ready to merge"; all serious findings then fixed):**
- The drawing uses Compose Canvas. Measured on the user's phone, drawing is the main cost and the movement maths is about 1 ms a frame.
- `BoardKeeper` alone decides when the board is open: while the app is in front or a drive is being recorded, never twice, never during a demo, and again by itself if it stops answering while still plugged in.
- `DriveClerk` alone writes drives. If storage falls far behind, messages are given up and the gap is written into the drive; nothing waits.
- A demo and a real drive are never joined into one.
- The live screen stays upright.

**Status:** Built on branch `cardiag-app`, pushed at the user's request to the private repository https://github.com/whyisitworking/cardiag (2026-12-19). `captures/` and `docs/reports/` stay off it because the reports hold the car's VIN. The app has recognised the real board; not yet run in a car.

**Status (2026-12-22):** run in the car on 2026-12-20: three drives recorded through the RP2350 adapter without a loss. Since then the app has grown through D37 to D61 on `cardiag-app`.

## D37. A livelier, single-screen app, using what the car broadcasts (2026-12-20)

**Decisions (the user's), after the first real drives and a preview played from them ([live-screen-real-drive.html](design/live-screen-real-drive.html)):**
- Show the values that can be read by listening: road speed, coolant temperature and engine effort, besides engine speed.
- The engine line runs to about 4,500 rpm, where the red zone starts.
- The pistons move at a quarter of real speed (they were 22 times slower). *Changed to a third by D39.*
- Draw at 120 Hz. Battery does not matter. This replaces the 60 Hz rule. (Measured 2026-12-20: the user's phone gives 120 only for about 2.5 seconds after a touch, then 60, although the app keeps asking for 120.) (Confirmed by the user 2026-12-23: 120 on Android's refresh-rate display and by eye. That 2026-12-20 reading is not to be relied on, and a lower rate is not to be proposed again.)
- The "Dramatic" intensity: cylinders flare, the exhaust glows and pulses, the engine shakes, and the whole screen warms.
- One screen. It is grey and dull when nothing is connected and comes alive when connected. The status reads "Not connected", "Connected" or "Recording". There is no Home screen. Past drives are a third page beside Engine and Recorder.
- Parts of the real drives are the demo. They are kept in `samples/` and in the private GitHub repository.

**Engine speed is confirmed:** the user compared the app's line with the rev counter and it followed closely. Speed, temperature and effort stay "likely". The screen does not label them, because the user wants it exactly like the website; `signals.json` in every shared drive says how sure each one is.

**This changes the frozen live-screen design** (D28, D33) and the rule that a likely value is never shown as a number.

**Added by the user while it was being built (2026-12-20):**
- The app must look and feel exactly like the website, which is therefore the reference.
- The car's model, engine size and fuel stand at the top instead of "Connected".
- The pistons stand just left of centre, the loop on the right reaches a little further, and the crankshaft has a flange at both ends.
- The screen stays on while recording.
- Past drives can be used and shared when nothing is connected.

**Decided while fixing the second strict review (2026-12-20):**
- A shared drive holds only the message types the car broadcasts by itself (the ids in `verna.json`). Answers to another tester could hold the car's identity, so they stay on the phone, and `raw.log` says they were left out. *Widened by D46: a shared drive also holds the diagnostic ids 0x700..0x7FF (what the drive asked and the car answered), with every VIN known on the phone, and any found in the drive's own replies, blanked as `X`s.*
- The real adapter takes the place of a running sample, unless the sample is being recorded.
- A drive that ends in silence is as long as its last message.
- The release build is shrunk by R8.

**Status (2026-12-22):** built, and the look approved by the user on 2026-12-20. This version recorded three drives in the car on 2026-12-20 (up to 40 minutes), without a loss. The sample drive is to be removed by D59 (decided, not built).

## D38. No taps: press the button to mark, long-press it to speak (2026-12-20)

**Decision (the user's):** Taps on the dashboard are not used. A moment is marked with the "Something felt off" button: a short press only marks it, a long press marks it and records the driver's words, which become text. This replaces the taps of D29 and D30.

**Why:** The user found the button easy to press, and tapping takes a hand off the steering wheel just the same.

**What follows:** no listening for taps, no page that teaches them (part of D34's screens), and no sound recording of taps in a drive. Automatic marks stay as decided in D29.

**As Claude's calls:** the mark is stamped when the finger goes down. After a long press the driver can let go: the phone vibrates and beeps twice, then listens until 2 seconds of quiet, 20 seconds at most, and beeps once. Pressing the button again ends it at once. If nothing is said within 6 seconds, only the mark is kept. Music from the phone is asked to pause meanwhile. The microphone permission is asked with the first real Record. Listening ends when the app leaves the screen. The microphone is on only then. The rest of D30 stands: English, on the phone, offline, after the drive, with the sound kept on the phone.

**Status:** Decided. The short press and the notification's Mark action already work. The long press and the recording of the words are built (2026-12-20) and checked on an emulator, but not yet with a real voice on the phone or in the car. Voice to text is not built.

**Renamed (2026-12-21):** the button says "Mark moment" since D41.

## D39. Past drives play on the live screen, and changes after the first long drive (2026-12-20)

**Decision (the user's), after driving with the app:**
- The pistons move at a third of real speed (a quarter in D37).
- With the adapter connected and the app open, the screen does not dim, recording or not.
- The line counting messages, types and errors is gone from the live screen.
- Pressing a past drive plays it on the same screen as the live car, one step deeper than the list. Only the top and the bottom differ: the top has a way back to the list, the bottom a seek bar and play/pause.

**Chosen by the user from drawings** ([replay-2026-12-20.png](design/approved/replay-2026-12-20.png), version A): the seek bar is the drive's own line, with the played part in colour and a tick for each marked moment; the tabs are Engine and Recorder only; a drive starts playing as soon as it is opened; plugging in the adapter does not leave the replay.

**As Claude's calls:** the top shows the day and time of the drive. The second line under the sentence stays for what it was also used for, saying what to do ("Then switch on the ignition."). The phone also stays awake while a drive plays, but not for the sample or a paused drive. Playing pauses when the app is left. A live car goes on being recorded while a past drive is watched, and the top of the replay then says "Recording" with its time in red (the user's choice, 2026-12-20).

**How:** the live car and a past drive are two sources of the same interface (`Instruments`), drawn by the same `CarScreen`. `DrivePlayer` reads the whole drive once, through the same code as live messages, and keeps only what the drawing needs.

**Status:** see TIMELINE, 2026-12-20.

## D40. The app works with any car, and reads only the one it recognises (2026-12-20)

**Decision (the user's):** the car's name is no longer fixed in the app, because the user wants to try it in a friend's Honda City.

**As Claude's calls:**
- The app recognises the Verna by its messages: all 17 broadcast types of `verna.json` and no other. All 13 recordings so far that hold any messages (9 from the phone, 4 from the Mac) show exactly these within a second. Only then does the car's name stand at the top and are values read out of the bytes.
- Any other car is called "Connected". The engine stands still; the numbers show messages, types and errors; the sentence says "This car is new to Cardiag. Its messages can be recorded, but not read yet." Nothing is guessed from the Verna's meanings.
- After two seconds of silence the car is checked again, because the adapter can be moved to another car while the phone stays plugged in.
- The recorder page shows the 17 most frequent types of a car it does not know.
- A share of an unknown car holds everything it broadcast (ids below 0x700, and 29-bit ids other than 18DAxxxx and 18DBxxxx), and no `signals.json`. **Some makes broadcast the car's identity number (VIN) in ordinary messages, so such a share may contain it.** This widens the rule of D37, which holds for the Verna as before. *D46 widens this too: asked replies (0x700..0x7FF) are shared, VIN blanked; 29-bit diagnostic ids still stay home.*
- Known limit: the adapter listens only at 500 kbit/s.

**Spacing, after a review the user asked for:** 8 dp more between the top bar and what is below it, and one left and right edge of 22 dp for words, charts and buttons. The room comes from smaller gaps lower down, so the engine keeps its size.

**Status (2026-12-22):** built (2026-12-20). In a friend's Honda City on 2026-12-21 the board heard nothing ("NO BUS"), so another car has not been read yet.

## D41. One screen without tabs; past drives behind a clock; no car name (2026-12-21)

**Decisions (the user's), after looking at the app, each chosen from drawings:**
- The air in the pipes moves in step with the pistons: its speed is in proportion to the slowed engine speed. Before, it grew only about 45 % between 1,500 and 2,500 rpm.
- The engine-speed line runs from the screen's left edge, like the pipes, and fades out towards it. No baseline. At the right end only the red pen line, with a red dot for the speed now (was a triangle). The pen and "Effort %" stand on the right margin on every phone.
- A marked moment is a full-height pole with a pennant at the top. The user's are solid and say nothing; the app's own ("Fully warm") are outlined and say what they mark.
- The button says "Mark moment" (was "Something felt off", which felt negative). This changes D38's wording only.
- The Recorder page is removed, and with it the tabs and the paging. It can come back from git history (the `cardiag-app` branch before D41).
- Past drives are a screen of their own, opened by a clock icon at the top right; its bar says "Drives". Live → Drives → a past drive; Back goes one step at a time.
- The top bar says only whether there is a car and whether it is being recorded: "Not connected", "Connecting", "Connected", "Recording 00:42" in red, "Saved, 00:42", or "Recording paused, 00:42". The car's name is gone, because a listen-only adapter cannot read it from the car (it came from `verna.json`). This replaces D37's "the car's model at the top".
- The sample drive is opened from the live screen, so it has a way back instead of "End": its bar reads "← Sample drive", with "Recording 00:12" in red on the right while it is recorded. The arrow and Android's Back end the sample, saving the recording if there is one.

**As Claude's calls:** the air is as fast at 4,500 rpm as before, so about 112 drawing units a second at idle (was 181); the fade covers the leftmost quarter of the screen; the code that held the car's name is deleted; the notification's Mark action says "Mark moment" too.

**After an independent code review and a UI review (Claude's calls):** the flags' pennants were cut off at the top and are whole now; the words of the app's own flags wait until they fit before the pen; the red wash under the line is one shape whose redness follows the line, as on the website, instead of bands (an older fault); the history icon is grey without an adapter, as the words beside it; the speed line keeps about 20 seconds, enough for the widest screen.

**Status:** built on branch `claude/live-screen-rework-3d2c57` (design note [2026-12-21-live-screen-rework-design.md](superpowers/specs/2026-12-21-live-screen-rework-design.md)); see TIMELINE, 2026-12-21.

**Status (2026-12-22):** that branch is merged into `cardiag-app` and removed. **Superseded in part:** the clock moved to the labelled row as History by D53. The sample drive is to be removed by D59 (decided, not built).

## D42. The air keeps pace with the pistons, and streaks when fast (2026-12-21)

**The user's:** after D41 the air still did not feel fast; the user left it to Claude to decide how best to show it.

**As Claude's calls:**
- The air moves as fast as a piston does on average (two strokes of twice the crank's throw each turn, at the slowed speed): one of the four cylinders is always drawing in, so the air keeps pace with it. That is 4.6 times D41's speed: about 516 drawing units a second at idle, 1,611 at 2,500 rpm and 2,900 at 4,500 rpm. Taken fully literally the air would be four times faster still, because the pipes are drawn a quarter as wide as a cylinder, which no eye could follow.
- Each dot is drawn as far as it went while the camera's shutter was open, the same 0.85 of a frame that blurs the moving parts. So slow air is dots and fast air is streaks. A dot waiting at a closed valve stays a dot.

**Status:** the speed was changed the same day by D43 (half of this); the streaks stand.

## D43. The engine follows the car's cylinders; the air at half a piston's pace (2026-12-21)

**Decisions (the user's):**
- How fast the air moves is tied to the number of cylinders, so that a car with another number would scale by itself. Chosen scope: the profile and the formulas, not yet the drawing.
- After seeing D42 on the phone, it felt too fast. From a demo of five speeds (D41's, 0.35, a half, 0.7 and all of a piston's pace) the user chose a half: about 258 drawing units a second at idle and 1,450 at 4,500 rpm.

**How (Claude's):**
- `verna.json` gives `cylinders` (4) and `firingOrder` ([1, 3, 4, 2], the usual order for an inline four, as the drawing has always used; not yet checked against Hyundai's manual). The profile refuses a firing order that does not name each cylinder once.
- Each cylinder draws in for half a turn of every two, so on average a quarter of the cylinders are drawing in at once, and the air in the shared pipe moves at a piston's average speed × cylinders / 4, shown at half that. The firing times (evenly through two turns, in the profile's order) and the cylinder the EGR gas goes back into (half the engine away) come from the same numbers.
- The drawing still has room for four cylinders only. An engine with another number is refused when the screen is made, in the app and on the website, until a second car can be read.

**Status:** built on branch `claude/live-screen-rework-3d2c57` and the website; 234 tests pass; installed on the user's phone; not yet in the car.

**Status (2026-12-22):** that branch is merged into `cardiag-app` and removed. `verna.json` no longer has a `cylinders` key; it gives only `firingOrder`, and the number of cylinders is its length. The firing order is still not checked against Hyundai's manual.

## D44. The Waveshare CAN board hangs under a double-sided dot board (2026-12-21)

**Decision (the user's):** Build the RP2350 adapter on a 9 × 14 hole double-sided, plated-through dot board. The RP2350 sits on top in two 9-way sockets, as before. The Waveshare SN65HVD230 CAN Board hangs on the underside, chip facing down, beneath the RP2350. Its 4 pins come up through row 5. Two legs through its CAN-H and CAN-L holes carry the bus to row 12 and hold up its far end. Layout, nets, the meter checklist and the drawing ([dotboard-waveshare.png](dotboard-waveshare.png)) are in [CIRCUIT.md](CIRCUIT.md).

**This replaces** the D26 layout (module upright in a 4-way socket past the end of the RP2350), which was never built.

**Why:**
- The module arrived and the user changed its pins: the right-angle header, the 2-pin CAN header and the screw terminal are off, and 4 straight pins point down from its underside. On those pins it stands too tall to go under the RP2350.
- The user's board is double-sided with plated holes, so parts can go on both sides. Hanging the module underneath keeps the whole adapter within the RP2350's own footprint plus R3's column, and the sockets stay standard height.
- Three single-sided sketches came first (under a raised RP2350, beside it, in line past its end). The user turned all three down for this.
- Turned over, the module's pins read 3.3V, GND, RX, TX, against the RP2350's GND, 3V3, GP0, GP1. The one swap is made by two diagonals between the same four pads, one on each side, so no run shares a pad with another net and no link wire is needed.

**Kept from earlier decisions:**
- GP0 receives and GP1 transmits; the firmware is unchanged (D10). Listen-only stays the firmware's job (D12); the transmit line is wired, so the guarded read-only asking mode (D22) can be tried once the new transceiver passes a loopback test. That matters for cars with a gateway, such as the 2022 Honda City.
- R3, 10 kΩ from TX to 3.3 V, standing outside the right-hand socket in column 9 (D20 as built).
- The module's 120 Ω resistor comes off, because the car's bus is already terminated (D26). Its Rs pin stays tied to ground through the module's own 10 kΩ, which is fine at 500 kbit/s (D26). The earlier module's Rs resistor was bridged on 2026-12-19 while it was being diagnosed; that does not carry over.
- OBD pins 5, 6 and 14 only; pin 16 (12 V) is not connected.

**From the user (2026-12-21):** with the chip facing you and the pins at the top, the delivered module reads TX, RX, GND, 3.3V from the left, and CAN-H is on the right. Waveshare's product photo had suggested CAN-H on the left.

**Not verified:** the module's size and where its CAN-H/CAN-L holes fall (about 27 × 12 mm and 7 holes from the pin row, estimated from Waveshare's photo; Waveshare publishes no drawing). The build starts by laying the module on the board to check.

**Status:** Drawn and chosen. Not built.

**Status (2026-12-27, the user):** built as drawn, with the ribbon of D50 and R3 = 10 kΩ. It is the adapter in use.

**Status (2026-12-22, the user's answers):** the Waveshare CAN board's 120 Ω end resistor (R2) has been removed, and the transceiver board is otherwise used as shipped apart from its headers (with its own Rs arrangement; the Rs bridge of 2026-12-19 was on the old module). Whether this dot board was built, how the two boards are joined, and which R3 value is fitted (D12 says 4.7 kΩ, D20 used 10 kΩ) are not recorded.

## D45. Drives on storage: add a decoded file and a summary beside the raw log (proposed, 2026-12-21)

**Proposal (Claude's, asked for by the user):** Keep the raw log as the one source of truth, unchanged. Add two files per drive that can always be made again from it, the way `shape.bin` already is. Add a database only if a later need calls for one.

**How drives are stored now (D36, plan 1):** one folder per drive holding `raw-N.log.gz` (every message, in canlog.py's text format), `drive.json`, `marks.jsonl`, `motion.csv`, `words-<t>.wav` and the cached `shape.bin`. Measured on the 2026-12-20 samples: about 1,070 messages a second at about 5 bytes each compressed. That is roughly 20 MB per hour on the phone (19 MB raw, 1.75 MB motion), or 110 MB and 3.8 million lines per hour once unpacked.

**What stays, and why:**
- The raw log, compressed and appended. At about 1,000 messages a second a database would mean that many inserts a second, more space, and more ways to lose data in a crash. The log survives a crash up to its last 5-second sync, `repair()` can rebuild the notes from it, and sharing is cheap because it already is canlog.py's format.
- `drive.json`, `marks.jsonl`, `motion.csv` and the words, as they are.

**What is missing:** gzip cannot jump to a point, and decoded values are not kept. So every question about a drive (playing it, its line, which car it was, and in plan 3 its phases and statistics, or a trend across drives) unpacks and parses the whole raw log again. Nothing removes old drives yet: the only guard is that recording stops when less than 500 MB is free.

**Proposed additions:**
1. **`values.bin`, the decoded drive.** Each value the profile can read (engine speed, road speed, coolant temperature, effort, and later ones) at 10 points a second, one column per value, plus the motion readings at the same pace. An unknown value is NaN. A header holds a format version and the drive's message count and length, as `shape.bin` does, so it is made again when stale. A few hundred KB per hour, read in one go, and any moment can be found by arithmetic. It is made on a worker thread after a drive ends, never while recording. A drive of another car gets no values (D40).
2. **`summary.json`, one small file per drive:** time spent standing, moving and in each phase, top and average speed, highest coolant temperature, time at high effort, the number of marks. Made from `values.bin`. The drive list and plan 3's statistics read only this.
3. **Afterwards, from these two:** the drive line (`shape.bin`) and playing a past drive. Playing would no longer need the whole raw log in memory. Plan 3's phases, statistics and the AI file come from them too, and so does a coach summary for a past drive, if that is ever wanted (the driving-coach design of 2026-12-21 keeps the coach off past drives for now).
4. **Old drives:** a setting for how much space drives may take, with the oldest removed first, but never a drive with marks. Built with deleting in plan 3.
5. **A database (SQLite or Room) only when needed:** when drives number in the hundreds, or when comparing drives becomes a feature. Even then it holds only what the summaries hold, and it can be rebuilt from them at any time. Before that, one small file per drive is simpler.

**Measure first:** before building, time on the user's phone how long a one-hour drive takes to (a) play from the raw log and (b) draw its line. If both are a few seconds, items 1 and 3 can wait for plan 3. Item 2 is wanted in plan 3 either way.

**What does not change:** the read-only rule (D2), sharing (D37: only what the car broadcasts by itself, no sound), the crash rules, and `DriveClerk` as the only writer while recording (D36).

**Status:** Proposed, waiting for the user's decision. Not built.

## D46. Asking the car: a full scan of every reachable module, then asking all through each drive (2026-12-21)

**Decisions (the user's):**
- The phone decides what to ask and the board guards it (approach A of the design). The firmware changes only its guard and flow control.
- Scanning is a flow of its own: a Scan icon in the live screen's top bar opens a Scan screen, which starts the scan. The recorder view that D41 removed may be its main content; its look is left to the design step.
- Every module the port can reach, not only the engine ECU. **This widens D22's guard.** D2's services (01, 02, 03, 07, 09, 1A, 21, 22) do not change.
- Any car, not only the Verna. On a car the app does not recognise, the user confirms that it is parked and whether the engine is running.
- On a module that accepts Mode 22, every id 0000–FFFF is asked.
- Once a car has a scan, its drives keep asking for every block that answered, so the bytes' meanings can be worked out from recordings without another trip.

**The widened guard (Claude's call, approved with the design):** besides 7DF, a physical request id is allowed if it lies in 0x700–0x7F7 and the board has not heard a frame with that id since power-up. The board keeps that set itself. The address sweep asks each such id Mode 01 PID 00, then 1A 80. Flow control is sent only for a first frame from the request id + 8, as before. Firmware version `V1012`.

**Why:** visits to the car are hard to arrange; one visit should gather everything the car will say.

**Risk accepted:** the first request from the RP2350 to the car is part of the first scan (step 0, engine off). D22's risk statement still applies. Some of the ids swept may belong to modules that take a Mode 01 request in an unexpected way; any reply, including a refusal, ends that id's part of the sweep.

**Details:** [2026-12-21-car-scan-design.md](superpowers/specs/2026-12-21-car-scan-design.md).

**Reply ids (Ruling Y, 2026-12-21, final review; refined by D51: one pending deadline per reply id):** the board no longer marks X+8 as heard for good when it queues a request to X; that skipped every other block of eight ids in the sweep. Instead X+8 is the "pending reply id" of the request still in flight: a request to it is refused from the moment the request to X is queued until the reply has started, the reply window is over, or 5.5 s pass (held longer by "please wait"). Ids heard from the car stay refused for good. So the sweep covers every unheard id 0x700–0x7F7 except 0x7DF. A request the board refuses is kept as "no reply" with code -1 (not sent) and is not counted as an error.

**Status (2026-12-22):** Built (2026-12-21) on branch cardiag-app. `V1012` flashed and the app installed on the phone (2026-12-21). First scan on the car on 2026-12-22 with `V1014`: 3,109 questions, four modules found (7E0, 7D1, 7C6, 7D2). Drive asking is not yet tried on a drive. **Superseded in part:** the Scan icon moved from the top bar to the labelled row by D53; the recorder view gave way to steps, and the 0000–FFFF sweep became an optional step, by D54; the services were widened by D52.

## D47. A live driving coach that speaks, with Phonon 31M on the phone (2026-12-21)

**Decisions (the user's):**
- Cardiag coaches while driving, live. Past drives are not coached.
- Ten fixed rules, each with its reason, then this engine's own figures. Rules are kept as data, so more can be added.
- A Coach switch and three voice levels: Silent, Rare (default), Often.
- A short summary after the drive: what went well, what to improve. A highlight video later.
- When another app is in front, Cardiag carries on in picture-in-picture: the engine-speed line with effort under it, rpm and % effort, the speaker icon (version B of the drawings).
- Phonon 31M runs on the phone and speaks everything, instead of recorded phrases. The voice is Imogen for now. *(Changed by the user on 2026-12-22: the voice is Lottie; on 2026-12-25: Trevor, D70.)*

**Why:** the app already reads what the driver does with the throttle, effort, engine speed and road speed; the phone adds motion. Everything but road judgement can be checked. The user, an experienced driver, will judge the advice.

**Speed test (2026-12-21):** Gradium's own benchmark, built for Android, on the user's OnePlus (Snapdragon 8 Elite): a 4.5 s sentence starts in 37–67 ms and is ready in 0.6–0.7 s, 6–7x faster than it plays. So the recorded-clip fallback was dropped. Model and voices are Apache 2.0.

**Limits kept:** it speaks only when the car is steady, never while braking, cornering, with the clutch down or with high effort; no numbers spoken while driving; nothing needs touching while driving; never a guess shown as a fact.

**Simplified by the user (2026-12-21, while building):** no confirmation gate and no extra safety rails; they add complexity. Rules run on signals marked "likely", so the clutch and brake rules and speaking don't wait for the parked pedal test. If cornering can't be told, it counts as not cornering. A voice that fails to load just stays silent. Checks are added later only if a problem shows up on the road.

**Details:** [2026-12-21-driving-coach-design.md](superpowers/specs/2026-12-21-driving-coach-design.md).

**Built with:** the rules are in `coach-rules.json`. The voice is Imogen, through Phonon 31M; `cardiag-app/tools/phonon.sh` builds the engine and copies the model into the app (neither is in git). Picture-in-picture shows about 30 seconds of line.

**Status:** Built, and merged into `cardiag-app` on 2026-12-21; not yet tried on a drive. The parked pedal test confirms the clutch and brake bits when convenient; it blocks nothing.

## D48. Driving lessons: learn, practise, review (2026-12-21)

**Decisions (the user's):**
- Lessons in the app, one skill each: throttle control, brake control, fuel-saving habits, clutch control, smooth gear changes, warm-up. Started from the live screen.
- Each lesson is learn (parked), practise (on a drive, only that skill), review (parked, against last time).
- In a lesson, events the coach would hold until later may be spoken once the car is steady.
- Only the last counted practice of each lesson is kept.
- The live screen changes with it: the sentence sits just above the button, and the engine-speed graph fades at its top and bottom as it does at its left edge. The website should follow.

**Why:** a coach that only corrects teaches slowly; a lesson explains first, then practises one thing. Longer speech is why Phonon runs on the phone (D47).

**Details:** [2026-12-21-driving-lessons-design.md](superpowers/specs/2026-12-21-driving-lessons-design.md).

**Built with:**
- Four lesson-only rules, which the coach never speaks outside a lesson: pedal-jab, sudden-lift, slowing-on-power and cold-effort. Sudden-lift's `liftPct` was tuned from 20 to 40 on the samples, where 20 found more than half of the lifts. On the samples pedal-jab found nothing and cold-effort had no chances; tune them on the first lesson drives.
- A fading speaking schedule: once a minute. After three clean chances in a row, praise stops and a mistake may be said at most every five minutes, until a mistake is spoken.
- One record per lesson and the last review, in `lessons.json` in the app's files.
- Five example clips, cut by `tools/clips.py`; warm-up has none.
- Rulings: a lesson's schedule replaces the coach's level, Silent included. Turning the coach off during a lesson drive doesn't end it; "Stop the lesson" in the coach's sheet does. It lets go of the lesson chosen or being practised: the drive makes no review and keeps no record, and the coach is back to its settings at once, so with the coach off the drive ends. A lesson chosen mid-drive applies from the next drive. An example plays only with no adapter connected. The chosen lesson survives the app being closed. A review compares upshift revs by their distance from the easy band. A lesson's `rules` are what it speaks about, and its measures may read other rules: the fuel lesson reports upshift revs from rough-shift but does not speak about gear changes (final review, 2026-12-22). The after-drive rules used by lessons have praise, said only in a lesson.
- Departures from the drawings: a static example thumbnail; a "Lesson: …" row with "Stop the lesson" in the coach's sheet; no chevrons on the list rows.
- The engine line fades at its top and bottom, in the app and on the website.
- The review is now one sheet, with the coach's own sections below it, and a lesson can be stopped from its own page (D56).

**Status:** Built (2026-12-22) and merged into `cardiag-app`; not yet tried on a drive. The Learn texts wait for the user's read as an expert. *The way in moved by D53: Lessons is the first of the labelled row above the big button, not a book icon in the top bar.* *To be changed by D58 (decided, not built): a lesson becomes the Coach's focus, with one Stop.*

## D49. The Scan screen's look: the recorder paper again, broadcast above, asking below (2026-12-21)

**The designers' calls (the user left the look to the designers, D46; the user may revise any of them).** Drawn on the website, `website/page.html`; pictures of every state in `docs/design/scan-2026-12-21-*.png`.

- **Live screen:** a Scan icon left of the clock: four corner brackets with a line across, the usual "scan" sign, in the clock's stroke. It is grey without an adapter, as the clock is. Nothing else on the live screen changes.
- **Bar:** `← Scan` on the left, as Drives has `← Drives`. On the right, a word, not an icon: `Pause` while asking, `Continue` when paused, `Scan again` when done, nothing when a scan cannot run. Words because three different actions sit in one place.
- **Status:** one bold line in the spec's words (`Engine off · 412 of 600 · 1 module`, `Scan done · 1 module · 52 answers`), and one grey line under it for the next step or the reason (`Start the engine and scan again`, `Start the engine: the next part takes about an hour`, which is the spec's prompt to start the engine before the full Mode 22 sweep so the battery is not drained). Other states: `Engine off · first check`, `Engine off · finding modules · 470 of 493`, `Paused · 412 of 600 · 1 module`, and the reasons `Board too old to ask`, `Listening to the car…`, `Park the car first`, `Not connected`. The grey lines are the designers' words.
- **Main content: the recorder view fits, so it stays.** The same paper as the recorder D41 removed: second lines, the id on the left, time running right to left into a pen on the right margin.
  - **Broadcast**, on top: a row per id, a tick per six messages, never closer than 60 ms, as `RecorderStrip` did. Drawn grey and smaller (12.5 px rows) so it is the quiet background.
  - **Asked**, below: a row per module (`7E0`, under it what it is being asked, e.g. `Mode 21`), plus a `7xx` row during the sweep. A tick per 60 ms of paper on each module's row, never closer (D36's minimum): tall and black if any question in those 60 ms was answered, as tall as the longest reply; else short and black if any was refused; else short and grey (no reply). At a question every 0.1 s that is one tick per question; the full Mode 22 sweep (about 55 ms a question, 65,536 in an hour) merges into one tick per 60 ms. Rows share the Asked block: one module gets the full height, four get a quarter each. A module row with no ticks, such as 7E0 while the sweep runs or `Done` while another module is asked, is intended: it shows which modules exist and which one is being asked.
  - **The pen is red only while the phone is asking**, with a red dot on the row being asked; otherwise it is grey. Red therefore means "the phone is talking to the car".
  - A key at the foot: answered, refused, no reply. A reply cut short is not drawn apart; it is in `results.csv`.
  - When nothing can be asked, the Asked part says why in grey (`This board only listens`, `Nothing asked yet`, `Nothing is asked while the car moves`) and the broadcast rows keep running, or appear one by one while the car is being heard.
- **A car the app knows (the Verna):** no questions. Pressing Scan goes straight to the first check (or, once that has passed, the sweep). The status starts with the engine state read from the broadcast: `Engine off · …` or `Engine running · …` (e.g. `Engine running · 412 of 600 · 1 module`), and its first check's row says `7E0`. When an engine-running scan finishes, no hint follows.
- **A car the app does not know:** the paper is replaced by the two questions, `Is the car parked?` and `Is the engine running?`, each with Yes / No, the line "Nothing is sent to the car until you start", and a full-width `Start scan` button like Record, outlined and grey until parked is Yes and the engine is answered. A No to parked shows `Park the car first`. Its first check asks 7DF, so its row says `7DF`.
- **Earlier scans** under the paper, only when there are any: `Earlier scans`, then for each a bold date (`21 Dec, 18:40`) with the rest grey under it (`engine off · 1 module · 52 answers`) and an underlined `Share` on the right. Two lines instead of the spec's one, because one line does not fit beside Share on a 390-wide phone.
- **The website** gains a "Scan" group beside "Part of the drive" and "View" while the Scan screen is open, to show each state, and `#scan=<state>` in the address opens one directly (for the pictures).

**Numbers for the app** (the page is the reference at its own size: a phone 390 wide; in the app, 1 page px = 1 dp, and widths that depend on the screen are given against its edges):
- Paper speed: 62 dp a second, as the engine-speed line. Grid: a vertical rule line (0.8 dp, `rule` colour) every second of paper, from the first broadcast row to the bottom of the Asked block.
- Margins 22 dp both sides. Id column: labels start at 22 dp; the paper starts at 78 dp. The pen stands at the right margin (width − 22 dp).
- The drawing is 520 dp tall: "Broadcast" label baseline 14; broadcast rows from 24, pitch 12.5 dp, row baseline at 24 + (i + 1) × 12.5 − 1; "Asked" label baseline 262; the Asked block from 276 to 480 (204 dp); the key's baseline at 512. Labels: section names Barlow 500 13; broadcast ids Barlow Condensed 500 12 (`soft`); module ids Barlow Condensed 600 16 (`ink`) with the line under it Barlow 500 12 (`soft`), both inside the id column (the line shrinks to fit 50 dp).
- Broadcast ticks: as `RecorderStrip` (a tick per six messages, ≥ 60 ms apart), 1 dp wide (2 dp for ids sent every 100 ms or slower), `soft` at 75 %, height 0.3–0.85 of (pitch − 3).
- Asked rows: pitch = min(102, 204 / max(modules, 2)) dp; baseline at 276 + (i + 1) × pitch − 6; id baseline at baseline − pitch + 30, its line at baseline − pitch + 45. Rule line 0.8 dp along each baseline.
- Asked ticks, one per 60 ms bucket: answered 1.6 dp `ink`, height (pitch − 26) × (0.45 + 0.55 × min(1, (bytes − 1) / 63)), so a one-byte reply stands at 45 % and 64 bytes or more at full height; refused 1 dp `ink`, 7 dp; no reply 1 dp `soft` at 60 %, 7 dp.
- Pen: while asking, 1.5 dp `red` from the top of the drawing to the bottom of the Asked block, with a 4.5 dp-radius `red` dot 4 dp above the baseline of the row being asked; otherwise 1 dp `soft`.
- The reason shown when nothing can be asked: Barlow 500 15 `soft`, centred on the paper at baseline 340, on a `paper`-coloured backing 8 dp wider each side so the grid does not cross it.

**Why:** the user asked for the recorder view as the main content if it fits. It does: the scan is a stream of questions and answers in time, which is what the recorder paper draws, and keeping the car's own messages beside it shows the car carries on while it is asked, which is what step 0 checks.

**When a scan starts (designers' call, 2026-12-21, from the review of the build).** Pressing Scan is the intent, and only the short wait to get to know the car keeps it (`Listening to the car…`, `Reading the car's speed…`). Anything that needs the user drops it: a moving car, no board, a board too old, a car said not to be parked. The bar then shows `Scan again`, and nothing is sent until it is tapped. So the first check is never sent by itself at the next red light. Opening the Scan screen asks for a scan only when this run of the app has no scan to show. A paused or finished scan opens as it is, with `Continue` or `Scan again`, and a paused scan of the plugged-in car stays listed and shareable. The moving car's grey line is now `Stop the car, then tap Scan again`, on the page too.

**Words the builder added (builder's calls, 2026-12-21; open to the designers):**
- `Ready to scan` / `Nothing is sent to the car until you start`, shown only if no scan was asked for and one may start.
- After an automatic pause, the grey line says why: `The car moved`, `The car's speed was no longer heard`, `The car went quiet`, `The board could not send`, `The adapter came out`, `The phone could not save the scan`, `It was being shared; Continue once that is done`. While it cannot go on, it says what would let it: `Park the car to continue`, `Plug in the adapter to continue`.
- `Scan stopped · first check failed`, with `The engine did not answer; nothing more is asked`, `The car's messages slowed while it was asked` or `The board could not send; nothing more is asked`.
- The time left: `Less than a minute left`, `About N minutes left` or `About N hours left`, at about 0.1 s a question.
- `Reading the car's speed…`, `The car is silent`, `Nowhere to keep scans`.
- `Tap Scan again to scan it` and `Tap Scan again once the car talks`.
- An earlier scan's grey line gains `paused` or `first check failed`.
- In place of Share: `Packing…`, `Scan in use` (a scan being written is never shared) or `No room to pack it`.
- The pause from the notification says `Pause`.

**Status:** drawn on the website; built in the app on 2026-12-21 (`ScanScreen`, `ScanPaper`, `ScanText`). Where this entry and the page's code differ, the app follows the page: the grid and the pen run to the page's foot (520 − 30), and the grid starts at the first broadcast row (24). Not on the user's phone yet.

**Superseded by D54 (2026-12-22):** the Scan screen is now a list of scans, each shown as steps. The recorder paper, `ScanPaper` and its strips are removed from the app. This look was installed on the phone with the D46 build (2026-12-21) and used for the first scan on 2026-12-22.

## D50. The OBD extender's ribbon goes into row 10, under the RP2350 (2026-12-21)

**Decision (the user's):** The car connection for the D44 board is an OBD-II extender with one end cut off, leaving an 8-wire flat ribbon. Counting from the left, wire 2 is ground, wire 3 CAN-H and wire 6 CAN-L (the user's reading). The ribbon lies flat on top of the dot board, comes in over the far end, and its 8 wires go into 8 adjacent holes of row 10, under the end of the RP2350: wire k in column k. Wire 2 lands on the ground run (c2). Wire 3 (c3 r10) reaches the CAN-H leg at c4 r12, and wire 6 (c6 r10) the CAN-L leg at c5 r12, each by one straight step and one diagonal. The five other wires sit on pads of their own. Wire 1 goes in column 1; if the count runs the other way, the user turns the ribbon over. Drawn in [dotboard-waveshare.png](dotboard-waveshare.png); details in [CIRCUIT.md](CIRCUIT.md).

**This replaces** D44's three loose OBD wires in row 14.

**Why:**
- The user asked for the ribbon to end tucked under the RP2350, with the shortest wiring, and its wires go into exactly adjacent holes.
- Row 10 is the row under the RP2350 nearest the far end, and it is free from column 1 to column 8 (the sockets stop at row 9). Eight wires fill c1 to c8.
- With wire 1 in column 1, ground lands straight on the existing ground run, which is now four pitches shorter. CAN-H and CAN-L stay on the same sides as their legs, so nothing crosses. Turned the other way, they would swap sides.
- Every wire held in a hole gives the ribbon a firm hold, and the spare wires stay insulated on pads that connect to nothing.

**Care points:** one of the spare wires may carry OBD pin 16 (12 V), and every pad in row 10 sits next to another, so each neighbouring pair there is on the meter checklist. The wire tails are trimmed flush underneath before the CAN board is fitted, since it sits about 2.5 mm below them. The extender's pin-to-wire mapping is checked with a meter before soldering.

**Not verified:** which wire carries pin 16, if any.

**Status:** Drawn. Not built.

## D51. Each reply id is pending on its own deadline; scan status is typed (2026-12-21)

**Decision (from the user's "fix everything high" after a code review):**
- **Firmware `V1013`:** the board keeps a pending deadline for every reply id 0x700–0x7FF, not one slot. A single-frame request to a physical id X (0x700–0x7F7, not 0x7DF) makes X+8 pending for 5.5 s. "Please wait" extends only that id's deadline. The entry ends when X's reply is over or its own deadline passes. A later request to another id, or to X again, never releases or shortens it. Ids heard from the car stay refused for good. There is no limit on requests in flight, so the sweep's 150 ms pace is unchanged.
- **Scan status as types:** in the app, a scan's status, first check, engine, phase, refusal and next step are types in `:core` (`ScanStatus`, `FirstCheck`, `ScanEngine`, `ScanRefusal`, `NextStep`). The decision to start a wanted scan (`ScanWish`) moved from `:ui` to `:core`. scan.json keeps the same strings, written and read in `scan/ScanStatus.kt` alone. `ScanText` still decides every word shown.

**Why:**
- With one pending slot, a request to X then one to Y released X+8 before X's reply came, so the board would have transmitted on an id a module may be about to answer on. The app's one-at-a-time asking hid this; the board is the last word (D12), so the board must hold the rule itself.
- A one-request-in-flight rule was tried first and dropped: it would refuse most of the 150 ms sweep, and its 1.5 s window races the app's own.
- `:ui` decided whether to start asking the car by matching words that `:core` wrote for the screen. Rewording a message would have silently changed behaviour, with no compiler or test to catch it.

**Cost:** 1.1 KB more RAM on the board.

**Status (2026-12-22):** built and tested on the host (`make test`, all seven suites) and the RP2350 image links. `V1013` was flashed on 2026-12-22; the board now runs `V1015` (D61), which keeps this rule.

## D52. Four more read-only services, and a third question in the address sweep (2026-12-22)

**Decision (the user's, 2026-12-22):** widen D2's list of allowed services from 01, 02, 03, 07, 09, 1A, 21, 22 to also include:
- **06** (OBD: results of the car's own on-board tests),
- **0A** (OBD: permanent trouble codes),
- **18** (KWP2000: read trouble codes by status, where Hyundai keeps its own codes),
- **19** (UDS: read trouble code information).

All four only read. Nothing else changes in D2: no diagnostic sessions, security access, writes, routines or clearing codes (14 stays refused).

The address sweep also asks **22 F190** at each unheard id, after 01 00 and 1A 80, so a module that only speaks UDS and ignores the first two questions is still found.

**Why:** Mode 03 on many cars returns only emissions codes; the manufacturer's codes sit behind 18 or 19. The user wants no second trip to the car (D46).

**What a scan asks, added per module:** 06 with its support lists and each listed test; 0A; 18 with status 00 and 02 over all groups (`18 00 FF 00`, `18 02 FF 00`); 19 01 FF, 19 02 FF, 19 0A and 19 03, then for each code from 19 02 (at most 32) its snapshot and extended data (`19 04 <code> FF`, `19 06 <code> FF`). They come after 21 and before the Mode 22 probe and its sweep, so a module that answers 22 does not keep its codes waiting an hour behind it (the coordinator's call, 2026-12-22). Drives never ask these.

**Cost:** about 45 s more per scan pass on the Verna (estimate), nearly all of it the third sweep question. Per module, at worst: a module silent to the 8 fixed questions waits out each one, about 12 s; one that lists 32 codes adds 64 follow-ups, up to about 96 s more if each waits its full 1.5 s. The board needs new firmware (`V1014`); the app asks only of a `V1014` board.

**Status (2026-12-22):** Built and flashed (2026-12-22); the app installed on the phone. Tried on the car in the scan of 2026-12-22 (`V1014`, engine off): 03 and 07 answered empty, `18 00 FF 00` answered a count of 0, and 06 was not answered. The board now runs `V1015` and the app asks only of `V1015` (D61). Firmware `V1014`, the app (asks only of `V1014`), `canlog.py` and their tests, on branch `cardiag-app`. Reply formats assumed: 06 echoes the MID (`46 <mid>`), 0A and 18 echo nothing (`4A`, `58` then a count), 19 echoes its sub-function (`59 <sub>`); a 19 02 reply is `59 02 <availability mask>` then 4-byte records (3-byte code, status).

## D53. Every action of the live screen at the bottom, with words under the icons; Lessons among them (2026-12-22)

**The user's:** the live screen's actions should all be at the bottom, as icons with text, instead of some at the top and Record at the bottom. **The designers' calls (the look is left to them):** drawn on the website, `website/page.html`.

- The top bar keeps only the status: whether there is a car and whether it is being recorded (D41). Coach, Scan and the clock leave it.
- A row of four sits between the sentence and the big button, in the user's order: **Scan**, **History**, **Lessons**, **Coach**. Each is its 24 dp icon with its name under it (14 sp, medium), at least 64 × 56 dp to press.
- **"Drives" is renamed "History"** wherever the user sees it (the user's, 2026-12-22): the row's clock, the title of the list of past drives, and "Back to history" on a past drive. Each item in it is still a drive. Names in the code (`DrivesScreen`, `openDrives`) stay.
- Lessons is D48's way in, in place of D48's book icon in the top bar, with the same icon and now its name. It is still the only way into the lessons. (The user's, 2026-12-22: lessons should be launched from the home screen.)
- The first sits on the left margin, the last on the right margin, the four evenly spaced, so the row's edges line up with the numbers above it.
- The big Record / Mark moment button (with Stop beside it while recording) stays the lowest thing on the screen, 12 dp under the row. It is the one a driver reaches for without looking, so it keeps the bottom edge, and the small buttons sit above it, not below where a reaching thumb would land first.
- The row stays while recording. Without an adapter it is grey, as the status is. Coach shows its setting as before: waves when it may speak, crossed out when off, grey then. In the app, Coach still opens its sheet (D47); on the website it only switches on and off.

**Why:** one place for every action, in reach of a thumb, with names a new driver can read instead of guessing from icons; the big button keeps its blind-reach spot (PRODUCT.md principle 1).

The website also draws the lessons page Lessons opens (D48's second drawing: the line on what a lesson is and the six lessons, Warm-up dimmed while the engine is warm). Its rows open nothing there yet; a lesson's own page is not drawn on the website.

**Status (2026-12-22):** merged into `cardiag-app` and installed on the phone; the `home-actions` branch is removed. **To be changed by D58** (decided, not built): Lessons leaves the row and becomes the Coach's focus. Earlier status: drawn on the website and built in the app on branch `home-actions` (2026-12-22): `ActionRow.kt`, with Scan, History and Coach. Lessons joined the row when D48 was merged into `cardiag-app` (2026-12-22). Checked on a Small Phone emulator: not connected, connected, recording, and each of the three opening its screen or sheet; Lessons checked on the phone.

## D54. Scans as a history of sessions, each shown as steps; the long Mode 22 sweep is its own step (2026-12-22)

**The user's, after the first scan on the car (2026-12-22):**
- **Scan opens a Scans page**, a history of scan sessions, made to match the History page. Each row says how far that scan got and whether it was completed. A **New scan session** button starts one.
- **A scan is shown as visible steps**, one after another, each saying what it does and how far it has got. **The recorder paper leaves the Scan screen** (the user: "Steps only"). This replaces D49's main content.
- **The 0000–FFFF Mode 22 sweep is no longer part of a scan.** It becomes a separate, optional step that is only started on purpose, with its time shown before it starts. This narrows D46's "every id 0000–FFFF is asked" to "only when the user starts it". The Mode 22 probe stays in the normal scan.
- **A scan that stopped part-way can be continued**, in the same record, only when the same car is plugged in, checked against a car id kept privately on the phone.
- **When the link to the board drops, the app records and shows which failure it was**, then waits for the user to tap Continue. It does not reconnect by itself.

**Confirmed by the user before the build (2026-12-22):**
- **Same car:** before Continue, the engine is asked one read-only question, `09 02` (the VIN), and the answer is compared with the VIN kept privately for that scan. If that scan never got a VIN, the app falls back to the car key (`ScanStore.carFor`, from the broadcast ids), which cannot tell two cars of the same model apart.
- **Link drops**, as the code can tell them apart, each followed by "The answers so far are kept. Check the cable, then press play.":
  1. "The phone lost the adapter": Android said it was unplugged.
  2. "The phone could not read from the adapter".
  3. "The phone could not send to the adapter".
  4. "The adapter stopped answering": no reply to the phone's status checks for about 3 s.
  The drawing's "The adapter restarted" was wrong: nothing in the code can tell a restart apart.
- **The long sweep needs the engine running.** Start long sweep stays disabled until it is (read from a known car, or answered for an unknown one), and the sweep pauses if the engine stops.
- **Old scans can be continued.** A scan made under the old plan, such as the 22 December one, is continued under the new plan. Rows that no longer fit (its 1,191 rows of 7C6's Mode 22 sweep) move to `results-set-aside.csv` in the same folder: kept, not deleted. It then reads 7D1 and 7D2.

**Why:** on the first scan the user could not tell where the scan stood or how much was left. The "about an hour" was the Mode 22 sweep of module 7C6, which had refused every one of its 1,433 questions with the same reply, so the hour would have gathered nothing. Pausing a scan in place and resuming it into the same record after starting the engine mixed two visits into one record. The link dropped 11 s after the engine started while the car's messages were still arriving at full rate (about 1,113 a second) and the board still showed it was on the bus. The app could not say which failure it was.

**The drawing (designers' calls, for the user's review, 2026-12-22):** on the website, `website/page.html`, with a "Scan" group of twelve states and pictures in `docs/design/scans-2026-12-22-*.png` (13 states) (overview: `scans-2026-12-22-overview.png`).
- **Scans page:** `← Scans`; a full-width **+ New scan session** button floats at the bottom, black, 72 dp tall with 4 dp corners like Record, the list scrolling under it (the user's, 2026-12-22, after a round and then a square + were tried), a flat grey slab without an adapter, as every disabled button (`Plug in the adapter to start a scan.`). Each row: the date in History's style (`22 December, 1:36 am`), then `Running` (red), `Stopped` or `Complete` on the right; one grey line (`At step 3 of 3 · the phone lost the adapter`, or `4 modules · 127 answers · long sweep not run`); under it a bar of three segments, one per step, filled as far as the scan got. Empty: `No scans yet. Tap New scan session to scan the car. Nothing is sent to the car until you do.`
- **A session:** the date as its title; `Share` on the right when not asking. The status as before (bold, then grey), now `Step 2 of 3 · finding modules` / `Engine off · about 4 minutes left`. Three numbered steps: **Check the car**, **Find modules**, **Read each module**. Each has a round mark: a number in grey (waiting), a red ring (running: red still means the phone is asking), a pause sign (paused), a filled tick (done). The running or paused step has a progress bar and, at the right of its name, a pause icon while asking and a play icon when paused (the user's, 2026-12-22: in the row, as an icon; play replaces the big Continue button). Play is greyed when another car is plugged in; step 3 lists each module with its id, its name if known, and where it is (`Mode 21 · 400 of 524`, `656 asked`, `waiting`).
- **Long sweep · optional** sits under the steps, apart, with its time before it starts and a full-width outlined `Start long sweep` once step 3 is done; while it runs, its heading carries the pause/play icon.
- A disabled button is a flat grey slab with no border and faint words, so it never looks like an outlined button (the user's, 2026-12-22).
- Time left uses the first scan's pace: about 0.10 s a question finding modules, 0.18 s reading them. The question counts of 7D1 and 7D2 are guesses (the first scan never reached them).

**Built (2026-12-22, branch `scans-steps`):**
- **The plan:** stops after the modules. The long sweep is `LongSweep`, asked only by a plan made for it.
- **New sessions and Continue:** New scan session always makes a new scan. Continue (the play icon) and Start long sweep go on with the chosen scan, after the car-key and VIN checks.
- **Link drops:** `BoardSession.run` returns how the link ended (`LinkEnd`), and the scan stores it. A silent pause followed within 5 s by a link drop takes the link's reason: a board that stops altogether also silences the car's messages a second before the link is given up.
- **Time left:** from the pace measured during the scan, starting from the first scan's 0.10 s and 0.18 s a question.
- **Past scans:** their progress comes from replaying their answers.
- **Removed:** the recorder paper and its strips.
- **Builder's calls, open to the user:**
  - A scan's title is its day and time as History names a drive ("Today, 1:36 am"), not always the date.
  - A module's name shows only for the engine ("Engine"). Names like "ABS" would need its identity text decoded.
  - A stopped scan's next module says "next".
  - "The app let go of the adapter" names a fifth end: the app itself letting the board go.
  - A scan made before this build that dropped its link says "The link to the adapter dropped", with "This scan was made before the app could tell how".
- **Checks:** 600 tests pass. Checked on a Small Phone emulator with the 22 December scan copied in: the list and the session as drawn (`docs/design/scans-2026-12-22-app-*.png`). The running states were not seen on the emulator (no board); the tests drive them through a pretend board. Not installed on the phone, not tried on the car.

**Status (2026-12-22):** merged into `cardiag-app` (0276786) and the `scans-steps` branch removed; 713 tests pass; the release build is installed on the phone. The Scans screens were not opened on the phone and not yet tried at the car.

## D55. Other cars: standard values for every car first; per-car tables after; friends use the user's adapter (2026-12-22)

**The user's (2026-12-22), after the first scan and before testing a Baleno and a Honda City:**
- **The standard values come straight after the Scans build (D54).** The Mode 01 values that mean the same on every OBD car are a "generic driver": engine speed (0C), road speed (0D), coolant (05), load (04) and the rest a scan finds. Any car, including one the app has no table for, then shows live numbers.
- **Friends record with the user's own adapter.** The app keeps talking only to the RP2350 board. No ELM327 support, and D12 (the read-only guard in the board's firmware) stays as it is.

**The order agreed:** (1) the Scans redesign, D54; (2) the standard values as the generic driver; (3) scan and record the Baleno and the City; (4) per-car tables, the matcher, and engine drawings by type.

**What the generic layer includes (Claude's calls from the discussion, open to the user):**
- **The screen never waits for the car.** It draws the newest known value at once. The car's own messages come first wherever a value is found in them, since they arrive 10 to 100 times a second and cost no questions.
- **A fast lane and a slow lane** of questions. The few values a screen shows are asked often; everything else, and whole Mode 21 blocks, goes in a background round for recording.
- **Faster asking, tested at the car before it is relied on:** the next question as soon as a reply ends instead of the fixed 50 ms spacing (the engine answers in about 6 ms; TIMELINE 2026-12-22), and several Mode 01 values in one question, which this engine has not been tried with.
- **Road speed from 0D for a car the app does not know,** so a running scan can pause when such a car moves (today `ScanRun` cannot read speed for an unknown car).

**Discussed, not yet decided (2026-12-22):**
- A table per car model in `verna.json`'s format (each value's location, scale, unit, status and evidence), chosen by the engine computer's identity from the scan, like a kernel loading the driver that matches a device id. A table is data only: it never makes the app ask anything new. To start with, tables ship inside the app.
- The matcher: plain Kotlin in `:core`, run on the phone after a drive and on the Mac. It writes a short findings file with no raw bytes and no VIN, which the user may share with their own Claude. Claude's judgement comes back as a table the app can import; the app checks each value against the standard ones before showing it as confirmed.
- Parts of the engine drawing that appear once a drive shows their value working, never changing during a drive, from slots designed in advance per engine type.
- Sharing tables between users: needs a server, a consent design and a check on publishing manufacturers' layouts. Later.

**Why:** the user will soon test a Baleno and a Honda City, and a friend wants the app. Today the app knows only the Verna's messages. On any other car it rightly refuses to read them (`CarCheck`), so the live screen, coach and lessons have nothing to show.

**Status (2026-12-22):** decided; nothing built. The Scans redesign (D54) it waited for is done.

## D56. Four seams of the app closed: History shows the drive, one review sheet, examples return, Stop on the lesson (2026-12-22)

**The user's (2026-12-22):** fix the weak spots found when the whole app was mapped and shown to them the same day. The map found five; this entry covers four. The fifth, opening Scan starts a scan, belongs to D54 and is built there. The look is left to the designers (house rule): drawn on the website, `website/page.html`.

- **History shows how a drive went.** Each recorded drive keeps its coach summary and its lesson review in `coach.json` in its folder (written once per coach drive, when it ends, off the board's thread; a damaged file reads as none; drives from before have none and show no line). A History row shows one grey line, under the drive's title and above its shape: the summary's headline without "Drive done: " ("Two things went well, one to improve."), or the review's headline when there is a review ("Lesson done: throttle control."). Opening the drive replays it with the same line, which opens the same sheet as at engine off. The replay's engine-off line takes the replay's sentence place for the whole replay, and its summary sheet has no "Here until your next drive." foot, which is true only of the live car. The file goes into a shared drive's zip; it holds no VIN.
- **One sheet after a lesson.** The review sheet carries the coach's own sections under "The rest of the drive", in place of a separate third step.
- **An example returns to its lesson.** An example played from a lesson's page returns to that lesson however it ends, by Back or by leaving the app, and stays on the car when a real board takes over. A sample started from the big button still returns to the car. The Mark moment button says what holding it does: "Hold to say what happened", under the label.
- **Start and stop of a lesson are in one place.** A chosen or practised lesson's page offers "Stop the lesson", outlined, doing exactly what Stop in the coach sheet does (D48). The coach sheet says "The lesson speaks on this drive even with the coach off or silent."

**Why:** the app map showed a drive's coaching vanishing at engine off, a review that took three steps, an example that stranded the driver at the car, and a lesson that could be started in one place and stopped in another.

**Rulings:**
- `coach.json` is written once per coach drive. A recording that spans two coach drives keeps the later one's; the earlier is lost. Rare.
- A real board taking over during an example keeps the car in front; it does not return to the lesson.
- The recording the summary goes to is the first one open while the coach was driving, so a recording begun mid-drive or stopped before engine off still gets it. A drive with the coach off writes nothing.

**Status (2026-12-22):** built (2026-12-22), merged into `cardiag-app` and installed on the phone; the `seams` branch is removed. Not yet seen on a coached drive. **To be changed by D58** (decided, not built): one Stop, in the Coach.

## D57. Cardiag is the car's report and the driving coach, with equal weight (2026-12-22)

**The user's, after the whole-project review ([REVIEW-2026-12-22.md](REVIEW-2026-12-22.md), Q1):** neither goal comes first. The review found that the car's report, PRODUCT.md's stated goal (drive details, the AI file, scan results in plain words), is the least built part, and the coach and lessons the most polished. Work alternates between them milestone by milestone: the review's M4 (the product made coherent) and M5 (what the car said) take turns after M0–M3.

**Follow-up:** PRODUCT.md is rewritten to name both purposes (review M1).

**Status:** decided.

## D58. One Coach, with a lesson as its focus (2026-12-22)

**The user's (review Q2):** Coach and Lessons become one place. The row keeps one entry, Coach. Inside it: Off, Watch only (a summary, no speech) and Speak (Rare or Often), replacing today's switch plus three levels; and an optional lesson as the coach's focus, chosen, started and stopped there, with one Stop. This replaces D53's separate Lessons entry and D56's second Stop, and frees a slot in the row.

**Why:** the review found one system with two front doors: Stop in two places, and the switch and Silent overlapping (four states behind two controls).

**Not yet:** the look. It is drawn on the website and shown to the user before it is built (house rule).

**Status:** decided; not drawn, not built.

## D59. One player, in History; the sample drive is removed (2026-12-22)

**The user's (review Q3, with "also remove sample"):** a lesson's example plays in History's player (seek bar, flags, never recorded), starting at the moment that matters with the lesson's flag drawn. The sample drive is removed altogether: no "Watch a sample drive" on the big button, and no pinned sample in History.

**Why:** three kinds of playback behaved differently; the sample could be recorded into History; an example could not show the mistake it teaches.

**Open for the drawing:** what the big button says with no adapter, now that the sample is gone; the demo website may keep its own sample.

**Status:** decided; not drawn, not built.

## D60. Bench commands leave the car's firmware; ELM Check is archived (2026-12-22)

**The user's (review Q5):**
- The bench commands `H`, `D` and `E` move to a separate bench firmware image that is never plugged into the car. The car's image has no path that drives the CAN pin except can2040 behind the guard (D12).
- ELM Check (`elm-check/`) is moved to `archive/` and dropped from CLAUDE.md's layout. D55 already ruled out ELM327 adapters, and its guard was stale (no 06, 0A, 18, 19) and could be bypassed through `at()`.

**Why:** `H` holds the whole bus dominant for 2 s and works only while the board is "listen-only", after nothing more than 2 s of silence, which a sleeping car's bus passes.

**Status (2026-12-22):** the bench image is built and `V1015` is flashed (D61): the car's image answers `D`, `H` and `E` with BEL. ELM Check was moved to `archive/elm-check/` on 2026-12-22.

## D61. Firmware `V1015` and the app's M0 fixes: one send context, a wait per request, a steady bus before asking (2026-12-22)

**From the whole-project review (M0; Claude's calls under the user's "Start M0", 2026-12-22).** Every change fixes a fault the review found; none widens what may be sent (D2, D52 unchanged).

**Firmware `V1015`:**
- **One place hands frames to can2040.** The guard check, the frame's queuing and the marking of its reply id as pending are one step with interrupts off. Before, a flow control sent from the interrupt could overwrite a request being queued from the main loop (can2040 allows only the callback or the other core). The cost is about 10 µs with interrupts off per request (an estimate), under can2040's limits.
- **A wait per request, not per board.** The board keeps, per reply id 0x700–0x7FF, how many requests wait on it and how many named the module, with the latest deadline. Each reply ends one wait. A first frame gets flow control while a request that named the module waits on that id (D22: never for a broadcast alone). The id stays pending until every wait on it ends. Waits start when the request is queued, not when it leaves.
- **A broadcast request (7DF) makes 7E8–7EF pending**, so no request can go out on an id where an engine computer may be answering it.
- **No asking before the bus is steady:** `O` is refused (BEL) until the car's frames have come for 3 s with no gap over 1 s. A refused `O` makes the board silent, as `L` does.
- **The guard takes the whole frame:** it refuses extended and remote frames and any non-zero byte after a single frame's request.
- **The board's screen says when it asks:** `LISTEN ONLY` (grey), `ASKING` (blue) or `SILENT: TX FAULT` (red), the fault staying until the next accepted `O`. Previews in `docs/ui-preview/5-asking.png` and `6-tx-fault.png`, **awaiting the user's look**.
- **Going silent lets frames already queued finish** (at most 5 ms) before can2040 stops, except after a transmit fault.
- **D60 built:** `D`, `H` and `E` exist only in `cardiag-bench.uf2` (it answers `N` with `NCDB1`, so the app does not take it for its own board). The car's `cardiag.uf2` answers them BEL, and the build fails if bench code is found in it.

**App:**
- **Only a `V1015` board is asked** (`ASKING_VERSION`); `V1014` and older are listened to. The app sends `O` followed by `F` and takes `O`'s answer as the last one before `F`'s, so a lost or stray answer cannot be mistaken for it. It resends `O` until accepted (a missing answer after 2.5 s). After 10 s a scan pauses with "The adapter was not ready to ask" and a drive's asking rests for 60 s.
- **`NOT_SENT`:** a request the board refused, or one to an id the car uses, is stored as `NOT_SENT` (code -1 when the board refused, empty when skipped), never as a silence. Old rows of `NO_REPLY,-1` read as `NOT_SENT`. It counts neither as an answer nor as a miss.
- **One meaning of a reply:** `Outcome.replyCame` (answered, refused, cut short, gap, other id) is used by the scan, drive asking and its back-off alike. Cut-short replies are counted apart in a drive's asking notes (`cutShort`).
- **"Please wait" restarts the 5.5 s wait from each 0x78**, at most 30 s from the request.
- **A scan press is held outside the screen** (`ScanPress`) and used once. It is dropped after 15 s of waiting on the car (not while an unknown car's two questions wait on the user), or when the user leaves the scan, so no scan starts without a tap after the small window or in the background (D49, D54).
- **A lesson's chance is counted clean when it closes**, not when it opens, so a lesson no longer fades on the chance where the mistake is made.
- **A fault in the app ends the drive with `endedBy: "app fault"`** in drive.json, and the live screen says "The drive stopped because of a fault in the app."
- **Scan times never go backwards** when the phone's clock moves (`elapsedMs` in scan.json).
- **Smaller fixes:**
  - settling waits at most 10 s;
  - the words' buffer cannot overflow;
  - a drive's files are synced before it is marked ended;
  - raw parts are numbered after the highest;
  - share failures no longer crash, and say "Could not pack it" unless there was no room;
  - phones without picture-in-picture are checked;
  - a bad saved coach level falls back to Rare;
  - the engine-off line no longer hides a problem message.

**`tools/canlog.py`:** resends `O` each second until one goes 1.5 s unrefused, and gives up after 10 s with a message.

**Not yet:** nothing tried on the car.

**Status (2026-12-22):** built and tested (see TIMELINE 2026-12-22), committed and pushed on `cardiag-app`. `V1015` is flashed on the board and the M0 app is installed on the phone. The board screen's two new looks and the new words await the user's look.

## D62. A fresh-user study steers the design (2026-12-22)

**The user's (2026-12-22):** add a stage where an agent, in the role of an ordinary user who does not understand tech much and has a lot on their mind, is introduced to the app, uses it, and says where it felt intuitive and where it was confusing or convoluted. The user called it the most important step: it may steer the design, the features and other parts of the app a great deal.

**How it runs (Claude's calls, open to the user):**
- **The persona knows only what a real newcomer would:** a friend gave them the plug and said the app helps with the car. The agent reads no code, no docs and not the website; it judges only what the screen shows and says.
- **On the emulator, never the user's phone.** The debug build's stage plays a real recorded drive on a pretend adapter (`StageActivity`), so the persona can "plug in", "drive", record, mark, scan and replay. A facilitator role sets each scene with adb; the persona's words are kept apart from the facilitator's notes.
- **Tasks are life goals, not features:** "the car felt odd on the highway; find out what to tell the mechanic", not "open Scans".
- **Output:** a think-aloud log with screenshots, every moment of confusion with how bad it was, what they expected instead, words they did not understand, what felt easy, and their top changes. Kept in `docs/research/`.
- **When:** first on the app as it is (2026-12-22), before M4 draws anything; again after each milestone that changes what the user sees. M3 changes nothing visible, so it runs alongside.
- **What it decides:** nothing by itself. Its findings go to the user as proposals; the user decides, and the house rule (draw, then ask, then build) still holds.

**Status:** decided. First study run 2026-12-22: [research/fresh-user-2026-12-22.md](research/fresh-user-2026-12-22.md).

## D63. What the first fresh-user study changes (2026-12-22)

**The user's, going through the proposals of the first fresh-user study (D62, [research/fresh-user-2026-12-22.md](research/fresh-user-2026-12-22.md)):**
- **"Is my car fine?" in one line.** A plain health line ("No warning lights stored", "1 problem stored: <plain name>") on the home screen while connected and at the top of a finished scan, with codes, modules and counts behind Details. **Its answer comes from reading the trouble codes on connect:** while parked, on plugging in, the app asks the read-only code questions once (03, 07, and the manufacturer's 18/19 as the scan does). This changes D52's "Drives never ask these" for that one parked check; the allowed services are unchanged (D2, D52).
- **Something to show the mechanic: one image** made on the phone and shared like a photo (to WhatsApp): the car, the date, stored problems in plain names, and the marked moments with the engine's numbers then. The zip stays as "raw data" for an LLM or an expert.
- **A report on every Stop, no money.** Every recorded drive ends with a short report, the lesson's result first, then the habits; a short drive says it was too short. It is kept with the drive in History. No rupee figures until fuel use is measured, so it never guesses.
- **Lessons are the coach.** One Coach with a focus, a lesson or "general"; off, quiet or speaking; one place to start and stop; one voice, with the lesson reader under the same speech gate. This settles D58's shape and the M3 question about a lesson read aloud over a coach phrase.
- **Permissions on first launch, with reasons.** On first open, parked, one short screen says why the microphone and notifications are wanted ("So you can say what happened. Your voice stays on your phone."), then the system asks. Nothing pops up while recording.
- **Advice from the focus while driving.** With a lesson or the coach on, the driving line says what to do or that it is going well, and shows that the coach is listening. The engine words (Cruising, Pulling, Working hard) stay only with the coach off.
- **Voice notes: saved, and played at their flag.** After speaking, "Voice note saved (4 s)". In a replay a flag with words plays them; the coach's own flags are saved as marks too. Text waits for voice to text (M5). This answers the review's Q4.
- **Scan screens plain, details folded.** Say first that a scan only reads and cannot change or clear anything, how long it takes, and whether the engine should run. Modes, ids, counts and the long sweep go under Details. The time-left estimate is fixed (it rose and stuck in the study). "Wake the engine" goes.
- **Smaller:** one sentence on the home screen saying what the app does; a scan's module rows either open to show what that module said, or stop looking tappable; the other-car screen puts its plain sentence first and drops "messages/s, types, errors".
- **Order:** the car first: the health line, codes on connect and the mechanic image (the study's two blockers); then the one Coach, the driving advice, the report on Stop, permissions, voice notes and the scan's wording.

**Not decided:** the user found "Practise on the next drive" confusing; with lessons as the coach's focus, how a lesson is chosen is to be drawn again rather than confirmed as it is.

**How:** each is drawn on the website and approved before it is built (house rule). The study was one role-played user: the changes are checked again by the next study (D62) and on the car.

**Drawn (2026-12-22, the designers' calls):** on the website (`website/page.html`, group "Car health"), pictured in `docs/design/health-2026-12-22-*.png` and `docs/design/mechanic-2026-12-22-*.png`. **The user's choices from the pictures:**
- The health line sits on the right of the top bar, beside "Connected": a small sign and words (a tick for none, a red dot for a stored problem with its light on, a ring for a possible one), tap for Details.
- It is hidden while recording and without an adapter; the car's own warning light still shows on the dashboard.
- A code noticed but not confirmed (pending, no light) reads "1 possible problem", in ink, never red; Details lists it under "Not confirmed yet".
- The mechanic image grows with what it lists rather than cutting anything; it stays one picture. A scan's image adds the marks of the latest drive, labelled with that drive's date.

**Status:** decided and drawn 2026-12-22; not built.

## D64. What stays, goes and moves on every screen: to be drawn (2026-12-22)

**The user's:** after asking whether the greyed engine is needed without an adapter, and what should stay, go or move on the other screens, the user said yes to drawing the changes both design reviews agree on ([research/screen-review-2026-12-22.md](research/screen-review-2026-12-22.md)).
- **Home without the adapter:** no greyed engine away from the car. Drawn in `docs/design/home-2026-12-22-*.png`; version 2b, with the coach's focus in the big button's place, is the one to go on with. The greyed engine stays only when the cable comes out during a drive. This changes D37's "grey and dull when nothing is connected".
- **Wording:** "No engine problems" replaces D63's "No warning lights", because only the engine has answered that question on the real car. A part that refused or was not asked is never shown as fine.
- **The agreed changes** (the review's first table and its moves) are drawn next. They would reopen parts of D37, D39, D41, D47, D53, D56 and D63; each stands until the user approves the drawing that changes it.

**The user's idea, open:** Record as an icon in the row beside Scan, History and Coach, instead of the big button. Both ways are to be drawn.

**The user's choices (2026-12-22):** Stop stays beside Mark moment, as today. The small window shows the recording state and the coach's words, no rpm.

**Not decided:** Record's place; whether warning lights and scans become one page.

**Withdrawn (2026-12-22):** the driving layout in `docs/design/live-2026-12-22-*.png`. The user found that too many things change place between situations.

**The user's direction (2026-12-22):** Record is an icon, because a big button says recording is the app's purpose; pressed, it expands into the whole row with the recording time. The coach's words sit at the top. The coach speaks more by default and has many more points. No "Engine speed" or "Effort" labels. The engine never resizes, and long text, large fonts or five-digit rpm must not break the layout. Every screen is to be rethought from what information it needs, setting past decisions aside.

**Decided from the page (2026-12-22):** Record opens with the **Pen**: the dot draws a line across the row, the line swells into the bar, and the dot becomes Stop. **Record is on the right of the row and Stop on the left**, for a right-hand-drive car. So Mark moment lands under the thumb that pressed Record, and a double tap cannot stop a recording. This replaces "Stop stays beside Mark moment, as today" above.

**Correction (2026-12-22):** the engine lists 59 standard values, but 31 of them (`0165` onwards, among them boost, exhaust temperature and the particulate filter) answered empty with the engine off. Earlier entries that count them as available are wrong until a check with the engine running says otherwise. This also cuts what D55's standard values can show on the Verna.

**Recording never starts by itself (2026-12-22):** the user presses Record, with the coach on or off. The coach still speaks on a drive that isn't recorded; only a recorded drive is kept in History.

**No numbers on the live screen (2026-12-22):** a thin moving line of engine speed sits under the engine instead, in ink, with no label; a flag lands on it at Mark moment. Turned down on the way: coolant, gear, km per litre (hard to work out, different in every car) and the revs (every dashboard shows them). If the line draws the eye on a real drive, it goes.

**The live screen, as settled so far:** words at the top (car health when parked, the coach's lines when driving), the engine at one size, the line, and one row that Record opens into the bar. Each keeps its place in every situation.

**Proposed in answer, not decided:** [research/fresh-start-2026-12-22.md](research/fresh-start-2026-12-22.md), with a page to play with, `docs/design/live-lab-2026-12-22.html` (three Record animations, one fixed layout, 24 new coaching points).

**Where the engine sits (2026-12-22):** the user saw the built screen and found the engine too low, with a hole under the words. Two designers, asked separately, agreed. The engine and its line are one group: of the space left between the words' slot and the row, 40 % goes above the group and 60 % below, never under 16 dp above. The words' slot counts at its full height even with one line, and the space is measured to the recording bar, so nothing moves. If space runs out, the line's distance gives way first, never the words or the engine. Picture: `docs/design/live-2026-12-22-engine-placement.png`.

**The other screens, drawn in the same style (2026-12-22):** [design/app-lab-2026-12-22.html](design/app-lab-2026-12-22.html), one phone to tap through. Every screen has its words at the top in the same place, one body, and one bar at the foot. **Approved by the user the same day.** New in it: one page behind Scan for "is my car fine?" instead of a list of scans and a separate warning page; Coach with two choices only, what to work on and on or off; a drive opens on how it went and plays only when asked; Share asks who it is for.

**Without the adapter, always the socket drawing (2026-12-22):** the user saw the built screen on their phone and wants no last drive on it, only where the adapter goes, as the first time. The last engine check leaves it too. Both stay a tap away, in History and Scan. This replaces "version 2b" above and the first screen of the app-lab page.

**The coaching points (2026-12-22):** the user approved the list: 15 said aloud (8 praise, 7 advice), 3 in the report only, 6 left out, and two lesson-only rules on any drive. Up to one line a minute.

**What this replaces:** D37 (the one live screen's numbers, labels and warming page, and the grey engine), D39 (a drive plays when opened), D41 (Effort beside the line), D47 (the levels and the small window's contents), D53 (the row, its order and the big Record button), D54 (Scan opens on a list; the steps on a scan's face), D56 (one shared sheet), D58 (Off, Watch only, Speak rarely or often), and D63 where it differs (the health line in the top bar, Details as its own page). Each stays true of the app until the new screen is built.

**Status:** approved: the live screen, the other screens and the coaching points. Built, step 1 of 4: the live screen, the engine check and the coaching points; on the phone since 2026-12-22, not tried on the car. Coach, History and a drive, and Scan are not built.

## D65. The new coach comments live, on the phone, without online AI (2026-12-24)

**Decided by the user,** after the coach of D47 failed its first real use and Claude's hand-made coaching of the same drive was "perfectly spot on":
- **The live comment is the product.** A beginner reading about a moment later "won't cut it"; an immediate comment "would make the world of difference". A review after the drive is the extra.
- **No online AI.** It costs too much, and the internet comes and goes in India. The coach must run on a midrange phone. This keeps "no internet permission".
- **No hand-written if-else rules for the judgement.** Limits picked by hand are what made the old coach call normal driving a fault.
- **The core first.** Safety limits, wording and other finishing touches come after the coach can tell a real moment from an ordinary one.

**Agreed as the first step:** Claude marks the recorded drives and the user corrects the marks. They are kept in [research/coach-marks.json](research/coach-marks.json) as training examples.

**Proposed by Claude, not decided:** plain arithmetic turns the signals into meaningful ones (gear, revs needed, slowing, a jolt from the road); a small trained model, looking at the last several seconds, decides between a mistake, something done well and nothing worth saying; boosted trees and a small neural network are both trained and the better one on drives neither has seen is kept. Speed on a midrange phone is not measured. *(The design settled this: see below.)*

**What it changes:** D47's fixed rules are to be replaced; until then they stay in the app, and no more are added.

**The design, approved by the user (2026-12-25):** [2026-12-25-learned-coach-design.md](superpowers/specs/2026-12-25-learned-coach-design.md). Boosted trees judge moments found by arithmetic; corrections only at first, when at least 70 % sure; a line is said only if its own words are true. It must pass an exam on two new drives, judged by the user, before any app work starts. **Changed by the user the same day:** crude first, finishing touches at the end; the coach may speak often, praise included. So no limit on how often it talks for now, and the clean rewrite and the formal exam wait ([plan](superpowers/plans/2026-12-25-teach-and-exam.md)). Two questions are still open: voice notes in shares, and rolling with the clutch down.

**Built crude into the app (2026-12-25):** the trees run in Kotlin on the phone, live and on past drives. They were taught without the drive of 23 December, so that drive stays a fair test. The fixed rules of D47, their levels, limits, summaries and reviews are gone from the app.

**Status:** Active. In the app, not yet heard in the car.

## D66. One drive, one coach, one switch (2026-12-25)

**The user's:** the coach should be heard when an old drive is played from History, with a switch to turn it on and off there; and nobody should meet two ways of doing the same thing on two screens, even if the design has to change at its root.

**Drawn, and approved by the user the same day ("Build it"):** [design/one-drive-2026-12-25.html](design/one-drive-2026-12-25.html), a page to tap through that plays the real drive of 23 December with the crude coach's 67 comments in the app's voice. It builds on D64's approved screens.

**What was double:** the speaker on the live screen (mute) and the coach's own on/off; the same picture on that speaker and on the Coach icon; a different bar for driving and for playing; three ways to reach a moment (Play in a list, "Go to a mark", the seek bar); and no coach at all in playback.

**Proposed (the designer's calls):**
- A drive is one screen, now or past: words, engine, line, bar, each in the same place. For a past one Stop becomes Pause, and the line shows the whole drive and can be dragged. Mark moment works in both.
- One Coach switch, top right, wherever the coach can speak: live, playing a drive, and Practice. One setting for all three. It replaces the mute, "Turn the coach off" and the levels. For quiet, the phone's volume. Only the switch turns the coach on or off; choosing what to practise doesn't.
- Off means no voice and no coach's words; the engine's words stand there instead. A drive made with the coach off can be coached afterwards.
- The row's Coach becomes **Practice**: what to work on.
- A drive's page gathers what the coach said by kind; a time opens that moment.

**It changes** D39 and D64 (the seek bar and "Go to a mark"), D58 and D63 (the Coach page's on/off), D64 (the row's name).

**Built (2026-12-25)** as drawn, for all but Scan, which keeps its present look. Kept though not in the drawing: a lesson's "See an example".

**Added in building:** while one thing is being worked on, a past drive tells only of that, and of the moment whose time was pressed on its page.

**Status:** Active. On the user's phone since 2026-12-25; not yet judged by the user.

## D67. No long sweep for a module that refuses everything alike (2026-12-25)

**Decision (the user's):** the app stops offering the long sweep (D54) for a module that refuses everything.

**The rule (Claude's call):** a module is left out when all of these hold:
- no Mode 22 probe was answered, and the probes were all refused with one code;
- every refusal of the other services carried that same code, from at least three services;
- at most one other service ever answered. Silence counts neither way.

An answered probe always keeps the offer. So does a probe refused in a different way from the rest, such as 0x31 (no such id) from a module that says 0x11 (not supported) elsewhere.

**Why:** in the first scan 7C6 refused with 0x22 (conditions not correct) whatever it was asked: 01, 02, 03, 06, 07, 09, 0A, 18, 19, 21 and 22. It was silent to 1A, apart from one answer (`1A 88`: `FF FF`), and to 28 of the 256 Mode 21 ids. The app took 0x22 for a sign of Mode 22 and offered an hour that would have gathered nothing.

**What it does not rule out:** 7C6 may answer with the engine running. A new scan at idle asks the probes again and brings the offer back if they are answered. Old scans are judged by this rule when opened, without asking the car.

**Not decided:** running the long sweep during drives, to save fuel and the battery. It waits until a module really answers Mode 22; none on the Verna has.

**Status:** Built 2026-12-25. Replaying the 22 December scan leaves no module to sweep. Not installed on the phone, not tried on the car.

## D68. The name is Halfclutch (2026-12-25)

**Decision (the user's):** the project is called Halfclutch, no longer Cardiag. The user asked for a cool, simple name and chose it from three: Halfclutch, Heeltoe and Featherfoot.

**Why this one:** "half clutch" is what driving schools in India teach first, so a beginner knows it. Cardiag sounded like car diagnostics; the coach is now the heart of the app.

**What changes (told to the user before the choice):** what people see: the app's name and sentences, the names of shared files, the website and the living docs.

**What stays:** the app id `dev.cardiag`. With another id the phone would take it for a different app, and the recorded drives would not carry over. Also the names in the code, the folders and the firmware files. Dated docs keep the name they were written with.

**Still says "cardiag":** the adapter's own screen, until its firmware is next changed.

**Renamed too, at the user's request (2026-12-25):** the GitHub repository, now `whyisitworking/halfclutch` (GitHub forwards the old address), and the project folder, now `~/Documents/Projects/halfclutch`. A link with the old folder's name points to it, so that sessions and tools opened before keep working; it can go once none is left.

**Checked (2026-12-25):** the Play Store in India showed no app called Halfclutch. halfclutch.com is registered to someone; halfclutch.app had no registration record. **Not checked:** trademarks.

**Status:** Built 2026-12-25, and on the user's phone since that evening.

## D69. The app learns a car it does not know, by a guided setup (2026-12-25)

**The user's:**
- A car the app does not know gets a step-by-step setup, shown and spoken: press the pedals, change gear, use the indicators, headlights, steering and so on. The app does by itself whatever it can. Progress is kept if the user quits midway.
- It supports automatics as well as manuals.
- In a manual, the user confirms the gears, in case the app infers them wrongly.
- Cars that send nothing on their own, like the Honda City, are scanned first; the app then keeps reading what answered while the user does each step.
- The online list of known cars, and sharing to it, is put off. For now the app learns only the car it is in and keeps the result on the phone.
- It is built in the next release.
- The app must not have to guess both whether a pedal was pressed and which data shows it: the user tells it the first. The clutch step is also where the user says the car is an automatic.
- While the app works by itself, it shows short changing phrases such as "Knowing your car" and "Discovering the controls", each true of what it is doing. Technicalities stay out of sight, without spoon-feeding. A richer animated setup was turned down as too much.

**Claude's calls, open to the user:**
- Only the pedals, engine speed and road speed are needed; everything else can be skipped.
- The user tells the app by holding a button on the screen while the pedal is down; for anything done by hand, by a tap afterwards.
- The app says the gear it thinks it is, and the user confirms or corrects at the next standstill, never while moving.
- The coach stays off in automatics until it has been taught on automatic drives.

**It changes** D55: the standard values become a step of this work, and per-car tables are first made by the setup, on the phone. Sharing tables between users stays "later", as D55 had it.

**The plan:** [2026-12-25-car-setup-design.md](superpowers/specs/2026-12-25-car-setup-design.md).

**Status:** Planned. Nothing drawn or built. First come the tests at the cars.

## D70. The coach's voice, first words and place on the screen (2026-12-25)

**The user's:**
- The voice is Trevor, no longer Lottie.
- "I'm listening." goes: it sends the wrong message. What to write instead was left to Claude.
- The coach's comments stand just above the engine, not at the top of the screen.

**Claude's calls, open to the user:**
- Until its first words on a drive the coach's line is "Just drive. I'll speak up when it helps." The app hears nobody there; only Mark moment uses the microphone, and that keeps "Listening…". In playback the line is "No comments here yet."
- Everything said over the engine moves down, not only the coach's words, so that the sentence has one place there. Its last line ends 16 dp above the engine. The engine stays where D64 put it, and so do the caption and the Coach switch.
- Screens without the engine (no car, a new car, the lists) keep the sentence at the top, over what it introduces.

**It changes** D47 (the voice) and D64 (the sentence's place).

**Pictures:** [design/comments-above-engine-2026-12-25.png](design/comments-above-engine-2026-12-25.png), from the app on an emulator.

**Status:** Built 2026-12-25, and on the user's phone since that evening; not yet judged by the user.

## D71. Recording by itself, action on top, one gap (2026-12-26)

**The user's,** after the first real drives with the new coach ([research/drive-feedback-2026-12-25.md](research/drive-feedback-2026-12-25.md)):
- A drive is recorded by itself, with a switch for it. Most of the first drive was lost because Record was not pressed.
- The coach's words leave the screen once they have been said, and "take 2nd" comes sooner.
- The line under the engine is something between the flat one live and the jagged one in History, the same in both.
- No divider under the top bar or between the lines of a list.
- Coach and Auto-record are buttons, both at the top. Coach is nowhere but on the main screen and where an old drive plays.
- One gap everywhere (**replaced by D72 the same day**): top bar, gap, title and subtitle, gap, engine or content, gap, graph, gap, bottom bar. It is the same at every text size, and the title stands at the same height on every screen.
- A deeper page says where it came from and carries the name of what was pressed.
- Share and Download are icons on a drive's page. Download saves the same zip as Share.
- Pages change with a smooth fade and a slight drift. The back arrow only fades.
- **Action on top:** the title says what to do and the subtitle why. The voice says the whole sentence, as before.

**Drawn, and approved by the user the same day ("Build it"):** [design/balance-and-context-2026-12-26.html](design/balance-and-context-2026-12-26.html); the words are in [design/coach-lines-2026-12-26.md](design/coach-lines-2026-12-26.md).

**Claude's calls, open to the user:**
- Recording starts when the car moves off, not when the engine starts. After Stop it stays stopped until the engine has been off. The microphone stays off unless Mark moment is held. Auto-record is on until it is turned off.
- Words leave 4 s after they were spoken.
- The main screen is called Home over the pages it leads to.
- The title grows less than other text at large text sizes, so that every comment fits on one line.

**It changes** D64 (recording never starts by itself, no subtitle, where the engine stands), D66 (the switch in Practice, how Coach looks) and D70 (the first words, the words just above the engine).

**While building (Claude's):**
- "Take 2nd" and the other comments on pressing at low revs come 1 s sooner. Tested on each of the nine drives with trees that had not learned from it: 134 comments right as before, 41 debatable instead of 39, 17 not needed as before.
- The background service keeps listening while a drive is waited for, because Android would not let it start again from a pocket. It lasts through a link that drops and an ignition that is off, for up to an hour; then the adapter is let go, so a phone left in a parked car is not kept awake all night. After that the app must be opened again. The hour is Claude's choice, open to the user.
- A drive that begins by itself is always a new one, also right after Stop. A scan is not a Stop: driving off after one records itself.
- In a car the app cannot read, nothing records itself, because it cannot tell when the car moves off. The button is not shown there and nothing is promised (left for D69).
- After Stop the app says "Ready when you are.", not that it starts by itself: it won't until the engine has been off.
- On Android 8 and 9 Download asks for permission to write to the Downloads folder. From Android 10 on it needs none.

**Status:** Built 2026-12-26 ([pictures](design/built-2026-12-26.png)). On the user's phone since 2026-12-26, 11:48. Not tried in the car yet.

## D72. The title stands close to the top bar and to its content (2026-12-26)

**The user's,** on seeing D71's one gap on the phone: equal space above and below the title looks "hideous, like a bald man", most of all away from the home screen.

**Drawn, and chosen by the user the same day ("Everything moves up", of three ways for home):** [design/tighter-top-2026-12-26.html](design/tighter-top-2026-12-26.html), [the pages](design/tighter-pages-2026-12-26.png), [the three ways](design/tighter-home-2026-12-26.png).
- 26 from the buttons of the top bar to the title, and 36 from the words to what follows: the engine or a page's content. Both were 74 (48 on a small phone).
- The same on every screen and at every text size. The title still stands at one height everywhere, and the coach's words close to the engine.
- On the screens with the engine, all the room left over stands above and below the line. Larger text takes from there first, and from the engine only on a small phone.

**It changes** D71's one gap; the rest of D71 stands.

**Status:** Built 2026-12-26 ([pictures](design/built-tighter-2026-12-26.png)). On the user's phone since 2026-12-26, 12:01.

## D73. The coach can be silent, old drives are only looked at, and what was pressed goes along (2026-12-26)

**The user's,** four points after D72: the buttons at the top look heavy; what is the point of Mark moment in History; the coach may be on without announcing anything, so its button has three states; and shared element transitions.

**Drawn, and approved by the user the same day ("Build them"):** [design/buttons-and-movement-2026-12-26.html](design/buttons-and-movement-2026-12-26.html), [the buttons](design/lighter-buttons-2026-12-26.png), [the movement](design/shared-movement-2026-12-26.png).
- **Lighter buttons:** a pale fill with dark words when on, a faint outline with grey words when off.
- **The coach is on, silent or off,** in that order, by pressing its button. Silent, its comments come on the screen, one after the other, and nothing is said. It is one setting for driving and for old drives, as before.
- **An old drive can no longer be marked.** Its bar goes to the comment before or the next one instead, with "2 of 7" between the arrows; with the coach off, or without comments, half a minute at a time. The moments marked while driving are still shown.
- **What was pressed goes along:** a drive's name and its line, and a skill's name, move to their place on the next page and back. Everything else fades as before, and between Home and the other screens there is only the fade. With animations turned off nothing moves.

**Claude's calls, open to the user:** "not announce anything" was read as no voice, with the words still shown. The arrow back first repeats the comment just played, and goes to the one before it when pressed again.

**It changes** D66 (Mark moment in both, one switch with two states) and D71 (solid buttons, a plain fade everywhere).

**While building (Claude's):** a separate review found that words from before a press of the coach's button came back after it, in an old drive and in the small window. They don't now. Silent, a screen reader reads the comments aloud, because nobody else does.

**Status:** Built 2026-12-26, with D74 ([pictures](design/built-content-and-coach-2026-12-26.png)). On the user's phone since 2026-12-26, 14:11. Not tried in the car yet.

## D74. Content begins where the engine does, and the title scrolls away (2026-12-26)

**The user's,** while D73 was being built: on the other screens the content begins exactly at the height where the engine's top is; scrolling moves the title away, so that the content goes under the top bar; and the top bar has a darker backdrop that fades out.

- Measured on two phones' sizes, the content and the engine begin within about 1 dp of each other. The engine's drawing had 7 units of empty room at its top that nobody had counted, so on Home the engine came up by as much.
- To keep every page's line under the title to one line, a drive's page no longer counts the good moments there (it lists them below), and the drive's length stands at the top right, as in History. Only very large text can still take a second line, and then the content moves down.
- **The backdrop does not stand out (the user's, on seeing it darker, then lighter than the page):** it is the page's own paper, by day and at night. All that is seen is the content fading out as it goes under the top bar.

**Claude's calls, open to the user:** on Home, where the title is what the coach says, the title stays.

**It changes** D72 (what follows the words began higher on a page without a line under its title).

**Status:** Built 2026-12-26, with D73 ([pictures](design/built-content-and-coach-2026-12-26.png)). On the user's phone since 2026-12-26, 14:11. Not tried in the car yet.

## D75. Back follows the finger (2026-12-26)

**The user's:** Android's predictive back gesture, with the app's own page change instead of a plain fade.

- While Back is swiped, the page it leads to comes as it does after a press (D71, D73): the names and a drive's line go along, the rest fades and drifts, as far as the finger has it. Let go, it goes on from there. Swiped back, all of it returns. [Pictures](design/back-swipe-2026-12-26.png).
- From Home, Android shows its own preview of what is behind the app.
- Until it is let go nothing has happened: a drive plays on, and the page behind takes no presses.
- With animations off nothing is shown beforehand, and Back counts when it is let go.

**Claude's calls, open to the user:** most of the change shows early in the swipe, as Android's guidance asks, and about a third is left for letting go. When Android takes a swipe as given up is Android's to say.

**While building (Claude's):** a separate review found that a swipe given up and the arrow pressed at the same moment could leave the app showing one page while being on another; fixed, with tests that fail without the fix. An older fault went too: Back pressed twice quickly while the car is shown could let go of the adapter for a moment, also during a recording.

**Status:** Built 2026-12-26, on the user's phone since 14:42 that day; how smooth it is there is for the user to say. Before Android 14 the pages change when the swipe is let go, as before.

## D76. The coach comes first: three modes, lessons as its focus, a dot for everything (2026-12-26)

**The user's:**

- **Three modes:** Feedback, Polish and Passive. In Passive the coach is there, comments on nothing and only notes things down. The button on Home cycles among them.
- **Lessons are the coach's focus.** Several can be on at once, and there is no "Everything". A press on a lesson's row turns it on or off; a separate icon opens its page, which stays as it is, its button turning the lesson on or off.
- **Every moment is one coloured dot** on the line: red bad, yellow fine, green good, and lilac later for the exceptional. No sound for a dot. The dots must be much denser than what the coach notices today.
- **How it sounds:** like a witty best friend, actually human. The content stays whole and the wit is subtle. The lines approved are in [coach-voice-2026-12-26.html](design/coach-voice-2026-12-26.html): each says what happened and what to do; a repeated mistake is explained another way; one put right is told what got better.
- No long press to reach the coach's page. Sounds are left to Claude. The phone is mounted, in view.

**Claude's calls, open to the user:** the coach's page takes Practice's place in the bottom row; Polish speaks only when a mistake comes back; Passive has no dots until the drive is over, and takes the place of both silent and off; good sits above the line and bad below, because red and green look alike to many colour-blind people; whole-drive lines leave out the fine ones; two sounds, both good news (a mistake put right, an exceptional moment); red only when sure; lilac measured, and taught last; the coach needs closer spotting and more marks to learn from, not more judges ([tests](research/coaching-as-a-game-2026-12-26.md)).

**It will change** D66 (Practice in the bottom row), D73 (on, silent, off), and D58's one lesson at a time.

**Status:** The voice is approved. The screens are [drawn](design/coach-first-2026-12-26.html) ([pictures](design/coach-first-2026-12-26.png)) and approved by the user the same day, with Passive in place of both silent and off, and without a running score for now. Built the same evening and put on the user's phone at 19:16, before its separate review, because the user was about to drive.

**Decided while building (Claude's, open to the user):** the coach now also speaks of high revs on a cold engine, and asks "You okay?" after a stop harder than any on the nine drives (4.5 m/s²); Passive shows its notes in writing when a past drive is played; mistakes put right are one group on a drive's page; a first start is in Feedback with all six lessons on, and what was silent or off before is Passive; one judge, not several, because asking it to be surer does the same as a second one. After an emergency stop it asks in Polish too, the first time as well; a silence of up to a minute, as from a loose cable, is the same drive for the coach as it is for the recorder.

## D77. Plain words, more of them, and sooner (2026-12-26)

**Decided by the user after the first drives with D76:** the coach stops trying to be funny and speaks simply and clearly; in Feedback it says much more ("I want to be micromanaged. Don't hesitate"); and a simple line stays at the top while nothing is being said. This replaces the light humour of D76 and, for the title, the emptying of D71.

**Also wanted:** an Android Auto app, and later a wireless adapter. How is open.

**Proposed by Claude, approved by the user the same evening ("Start with the coach"):** short lines; cues before the driver presses ("Take second."); speaking when 40 % sure instead of 50 %; and "Just drive." as the line that stays.

**Proposed by Claude, parked by the user:** a wireless adapter on Bluetooth LE before Android Auto, which would change D23's Wi-Fi. Samples: [coach-plainer](design/coach-plainer-2026-12-26.html). Numbers and sources: [drive-feedback-2026-12-26](research/drive-feedback-2026-12-26.md).

**Decided by the user the same evening:** the coach stays on boosted trees, after a [test against a neural network](research/drive-feedback-2026-12-26.md) on all judged moments. The test is run again as drives are added.

**Chosen while building:**

- A cue is arithmetic, not judgement: too few revs for third or higher, or enough for the next gear. It gives no dot, counts nowhere on a drive's page, and is not said in Polish.
- "Third now." only with a steady foot on the accelerator, and not just after a change down. A change up it asked for is never called too early.
- After "Take second." the driver has 3 seconds before a word about the gear: "Still in third. Take second.", once. Told twice for nothing, the cue waits a minute.
- No praise for driving on in a gear that is too high.
- The same mistake is not named twice within 5 seconds, and a gear is called too high only while the revs are still low.
- A lift is not green when the braking right after it is red.
- In a past drive the line that stays is "No comment here."

**Open:** should holding the clutch down while rolling above 15 km/h be corrected? Left out until the user says.

**Status:** built, with the trees taught again on eleven drives, and on 2026-12-27 on sixteen, because that did better on drives they had not learned from ([numbers](research/drive-feedback-2026-12-27.md)); on the user's phone since that day.

## D78. The see-through car, with the engine as its last view (2026-12-26)

**Decided by the user,** after seeing the car on the web demo:

- **The see-through car takes the engine drawing's place,** with views to swipe through: Low at the door, Driver's door, Driver's eyes, and **Engine**, today's engine drawing. It was to be retired; the user, who likes it, kept it as the fourth view the same day.
- **From Driver's eyes one zooms into the engine** (the user's idea). The camera ends where the car's four cylinders stand as the engine drawing has them, at the same point of their strokes, and that drawing then fades in. The engine turns at a third of its real speed in every view (D41). At first the car's turned at a seventh, and the user saw that the two did not match.
- **The car's engine has the engine drawing's parts and measures** (2026-12-27). The user found that the zoom ended in a completely different thing, and chose to add to the car over simplifying the drawing. Always there: the crankshaft with its webs and pins, pistons with rings, tapered rods, valves, heat and blur, and the two pipes, faint and without outlines. Only during the zoom: the walls' thickness and the injectors, while the round shapes go flat and the red line through the crankshaft fades. The air and exhaust dots come with the drawing.
- **Ink for what matters, panels for the rest:** pedals, lever, gears, pistons and the red power line are sharp; the body, cabin, wheels and road are translucent, without outlines.
- **A sedan, in the same close views,** so that the pedals and the engine keep their size. The roof and boot stay out of the picture.
- **The steering wheel** stands in its true place; from the driver's eyes it is only a thin, faint rim.
- **The car sits lower,** away from the coach's words. The view's name, its dots and the speed line sit lower too, by 28 (the user, later the same day; at first the line was to stay).

- **The road's dashed line runs under the middle of the car** (chosen after seeing it beside a two-way road, the same day).
- **What does not matter is faded, the steering wheel most of all.** Claude's reading of it, open to the user: the body, cabin, wheels and casings are fainter, and of the gears only the pair in use is sharp.
- **The engine stands away from the driver's controls,** for depth. The engine is drawn 24 cm further ahead than it was, and lines get thinner with distance. Bringing the pedals nearer as well was tried and undone the same day (next point).
- **The pedals stand where a real car has them, on short stems** (the user, who turned down three other drawings). Placed by Claude against the car as drawn: the pads about halfway between the front axle and the steering wheel, 70 cm ahead of the seat, just above the floor, low enough to leave the gearbox clear in Low at the door. No measured figures were found. The pads stay larger than life.

- **Six forward gears** (the user, of their own car). At first five were drawn.

**Open:** the gearbox's side, which is assumed; where reverse is on the knob; 5th and 6th gear cannot be told yet, because no recorded drive goes above 4th; reversing faster than 7 km/h may show a forward gear, because nothing the car sends is known to tell reverse; reaching 120 frames a second on the phone.

**D42 and D43** (the engine drawing) stay as they are, in the fourth view.

**Status:** drawn on the web demo ([the views](design/see-through-four-views-2026-12-26.png), [the zoom](design/see-through-engine-zoom-2026-12-26.png)). The user approved the look (2026-12-26); the plan is [superpowers/plans/2026-12-26-see-through-car.md](superpowers/plans/2026-12-26-see-through-car.md), approved the same day. Built in the app on 2026-12-27, live and in past drives ([the views](design/see-through-app-views-2026-12-27.png), [other cases](design/see-through-app-cases-2026-12-27.png)), and on the user's phone since that day.

## D79. Small corrections, and nothing said twice (2026-12-27)

**Decided by the user:** Feedback was still too quiet. Of three versions [to listen to](design/coach-how-much-2026-12-27.html) they chose the second: the coach also corrects small things in what was neither good nor bad, and does not praise what was merely fine. The same thing noticed again soon is one with the first time and is not said again, and no line begins before the last has ended.

**Wanted by the user:** a setting that also says what a mistake does to the car, so that a new driver knows why.

**How it is built:**

- Seven small corrections, worked out from the car's own numbers ("Press the accelerator more slowly.", "That was a bit hard. Brake a little softer."), only of a moment judged neither good nor bad, only once it is over, and not within 15 seconds of an emergency stop.
- They have a yellow dot, as before, and are not listed or counted on a drive's page. Polish does not say them.
- What asks for the same thing is not said again within 10 seconds, or 30 after two in vain, unless the gear has changed. Still in the gear, it is then "Still in third. Take second."
- "Steady speed" is praised at most every two minutes. A foot lifted off well is praised too, once the car has rolled three seconds without the brake.
- How long a line takes is reckoned from its letters, measured on the real voice. Before, the longer ones were reckoned up to a second and a half too short.
- The dots go by every mistake seen, told or not, so they are the same in every mode.

**Withdrawn after two rounds of a separate review the same night:** "Clutch up more slowly.", because the road speed cannot show a jerk, "Clutch later. Let the engine slow you." and "Less gas as the clutch comes up." Measured strictly, "clutch later" fitted one stop of the eleven judged drives, which had been marked good, and "less gas" none. The first version also asked for softer braking in the middle of an emergency stop, and took the place of real mistakes. Without what was false, the coach speaks 2.2 times a minute of moving on the seven latest drives, not 3.2: as often as before. More that is true would need words for what was fine, the third version. **The user, told these numbers (2026-12-27):** "No, keep it as is".

**Proposed by Claude, waiting for the user:** "Tell me why", a switch under the three modes on the Coach page, off at first; the reason is said the first time a mistake comes on each drive. [Samples and pictures](design/coach-why-2026-12-27.html).

**The user on the first twelve reasons:** "Some reasons are still vague." All were rewritten, now fourteen: each names what happens in the car, not "strain" or "wear". Two were checked on the eleven judged drives. With the pedal past 40%, the engine reaches 52% effort at 1,000 to 1,250 revs and about 77% from 1,750. Rolling in gear with the foot off, its effort is 0; with the clutch down it is 11%, to idle. The turbo is not measured, so it is not mentioned.

**Status:** small corrections and merging built; "Tell me why" is D80.

## D80. The coach can say why (2026-12-27)

**Decided by the user:** "Build it", after hearing [the fourteen reasons](design/coach-why-2026-12-27.html). A tick box, "Tell me why", stands under the three modes on the Coach page, off at first. It holds for a drive under way and for one played from History.

**How it is built:**

- Each mistake and each small correction has one fixed sentence on what it does to the car (`Reason.because`), said right after the comment. "Neutral, if you're waiting." has none: nothing has gone wrong yet.
- It comes the first time each is spoken of on a drive, and once more on the next drive. Polish speaks of a mistake only when it comes back, so that is when it gives the reason.
- The screen keeps the short words. The reason is only spoken, and the dots do not change.
- Nothing is said over it, so in the car something may go unsaid meanwhile: on ten real drives, 2 mistakes of 130 and 7 other comments.
- In History no comment gives way to a reason. The first of its kind with enough time before the next comment gets it, and so does one the user goes to.
- Two things wait for the end of a reason instead of being passed over: "You okay?" after an emergency stop, and the praise for taking neutral.

**After a separate review (2026-12-27):** four reasons got new words, because by the time they are said they were not always true. The driver may already have changed gear or let the clutch up; a sudden press makes the car jump only in a low gear; and that the diesel exceeds the air could not be shown, only that low revs bring little air and more soot. They were put to the user with sound. Left as they are: a reason cut short by a phone call counts as given, and changing the mode while a past drive plays can give one again.

**Status:** built, tested and on the user's phone (2026-12-27), who said "Install it" to the four new wordings. Not yet driven with.

## D81. The repository goes public, under GPL-3.0 (2026-12-27)

**Decided by the user:**

- The repository is made public, with a README that shows the schematic of the circuit in use.
- Everything is under GPL-3.0. can2040, which the firmware is built with, is GPLv3 (D10), so firmware that is given out has to be GPL too; one licence for the whole repository is simplest. The Barlow fonts keep their own licence (SIL OFL).
- The working notes are published as they are, with the times of the drives and the user's own words.
- The web demo goes on GitHub Pages: `website/index.html`, put there by `.github/workflows/pages.yml` on every push to main that changes it.

**Checked before (2026-12-27):** the car's VIN, whole and its last 6 and 8 characters, as text and as hex, against every version of every file in the history: not there. One sample drive has the last six digits as a time stamp, by chance. The VIN-shaped strings in the tests are made up. The sample drives and test logs hold no diagnostic replies. No keys or passwords. `captures/` and `docs/reports/` were never committed.

**Known and accepted:** every commit carries the user's email address, which is already public in another of their repositories.

**Status:** published on 2026-12-27, on the user's word ("Yes, publish it").

## D82. The car does not dim while the coach speaks (2026-12-27)

**Decided by the user:** "why does the graphic dim when the coach is saying something? Let's not do that."

It faded to 42% for about two seconds whenever new words came, live and in past drives, to draw the eye to them. The words come one by one in large letters and are spoken, so they need no help, and with a comment every half minute the car was often faint. It still fades while the cable is out, because then what it shows is not now. The demo page is the same.

**Status:** built, and on the user's phone since the same day.
