# Cardiag app: build roadmap

**Spec:** [2026-12-19-cardiag-app-design.md](../specs/2026-12-19-cardiag-app-design.md). **Approved screens:** [docs/design/approved/](../../design/approved/).

The app is built as five plans. Each ends with something that works on the phone. Only plan 1 is written in detail; each later plan is written when the one before it is done, so it can use what was learned.

| Plan | What works at the end | Waits for |
|---|---|---|
| **1. Listen and record** ([plan](2026-12-19-cardiag-1-listen-and-record.md)) | Plug in the board, watch the live engine, press Record, drive, and keep the whole recording. Also a demo drive. | Nothing to build and test. Use in the car needs a working receive path on the new board. |
| **2. Marks** (no taps, D38) | A long press on the button records your words and turns them into text. Automatic marks, setup, settings. | Choosing the voice to text needs the user's voice recorded in the moving car |
| **3. Drives and sharing** | One drive, notes, deleting, phases and statistics, the AI file | Plan 1 (which already lists past drives and shares the full recording) |
| **4. Asking the car** | Parked check, load and temperature live, trouble codes, scan, recording an area closely | Plan 1; proving it needs the new transceiver (D26) |
| **5. Firmware additions** | Board timestamps; the board goes silent if the app dies | Plan 1 |

Plans 2 and 3 can be done in either order.

## Where each part of the spec is built

| Spec | Plan |
|---|---|
| Connecting; recording a drive; raw frames; recording health; motion readings | 1 |
| Live screen while listening; demo; storage limits; drawing method and its timing test | 1 |
| Marks from the button and the notification | 1 |
| Automatic marks; spoken words by long press, and the microphone permission (D38) | 2 |
| Slope from motion, phases, drive list and detail, sharing, VIN removal | 3 |
| Guard, parked check, fault rules, sampling, focus areas, trouble codes, scan, live load and temperature | 4 |
| `Z1` timestamps and the 10-second silence rule | 5 |
