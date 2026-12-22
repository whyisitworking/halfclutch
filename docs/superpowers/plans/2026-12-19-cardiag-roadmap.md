# Cardiag app: build roadmap

**Status (2026-12-22):** superseded as a plan of work. Plan 1 was built. Plan 2 was half built (plan 2a). Plan 3 was never written or built. Plan 4 was replaced by the scan work (D46, D52, D54). Plan 5 was never built. Much of the app was built outside these five plans: the live-screen rework (D41–D43), the coach (D47), lessons (D48), the action row (D53), the Scans redesign (D54) and the app seams (D56). The section "What actually happened" at the end reconciles the two, and what remains is now tracked as milestones M3–M7 in [REVIEW-2026-12-22.md](../../REVIEW-2026-12-22.md). The table below is the original plan, kept as written.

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

## What actually happened (2026-12-22)

Checked against the code in `cardiag-app/` and `firmware/` on 2026-12-22.

| Plan | What was done | What is left, and where it is tracked |
|---|---|---|
| **1. Listen and record** | Built (D36), then reshaped: one screen without Home (D37), no Recorder page or tabs (D41). Recording, sharing a drive as a zip and the sample drive work. | The sample drive is to be removed (D59, not built). |
| **2. Marks** | Half built as [plan 2a](2026-12-20-cardiag-2a-spoken-words.md): a long press keeps the driver's words as a WAV (D38). The only automatic mark is "Fully warm". | Voice to text (no speech-to-text code exists): M5. Automatic marks (sudden jerk, rpm dip), first-time setup and settings: no milestone yet; Q4 in the review touches marks. |
| **3. Drives and sharing** | Not written, not built. History lists drives and shares one at a time; since D56 a History row shows the coach's line. | One drive's details, notes, deleting with undo, a storage limit, phases and statistics, the AI file: M5. Sharing several drives at once, and slope from motion (air pressure is logged, slope is not worked out): no milestone. |
| **4. Asking the car** | Replaced by the scan work: D46 (scan every module, drives keep asking), D51, D52 (more read-only services), D54 (Scans as sessions of steps; the long Mode 22 sweep optional), D61 (firmware `V1015` fixes). The parked check became the scan's first check. | Scan results in plain words (codes, identities, known/likely/unknown): M5. Live load and temperature from asked values, and fast/slow asking lanes (in place of focus mode): M6 (D55). The asking code made one owner: M3. |
| **5. Firmware additions** | Not built. The firmware has no `Z1` timestamps and no 10-second host-silence rule. `V1015` (D61) made other safety fixes. | Not in any milestone of the review. |

**Built outside the five plans** (each has its own spec or plan in this folder, or only a D-entry):
- The live-screen rework, D41 to D43: [plan](2026-12-21-live-screen-rework.md).
- The driving coach, D47: [plan](2026-12-21-driving-coach.md).
- Driving lessons, D48: [plan](2026-12-22-driving-lessons.md).
- Every live-screen action in one row at the bottom, D53: no plan; see D53.
- The Scans redesign, D54: no plan; see D54.
- The app seams, D56: [plan](2026-12-22-app-seams.md).

**Decided after the review, not built:** D58 (one Coach with a lesson as its focus) and D59 (one player in History; the sample drive removed).

**What remains, by milestone** ([REVIEW-2026-12-22.md](../../REVIEW-2026-12-22.md)):
- **M3. One of each:** one asking owner, one drive lifecycle, one speech gate and the other overlaps; ELM Check archived. Behaviour unchanged.
- **M4. The product made coherent:** D58, D59 and the open questions, drawn on the website first, then built.
- **M5. What the car said:** plan 3's parts, D45's files, the scan's results in plain words, and voice to text.
- **M6. Other cars:** D55's generic Mode 01 driver, faster asking, road speed from 0D, then the Baleno and the City.
- **M7. Hardware:** the D44/D50 dot board, the board's LCD check, a release signing key.
