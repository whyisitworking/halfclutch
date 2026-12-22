# The first scan, the redesign it caused, and a strict review, 22 December 2026

The day the adapter first asked the car, what that scan taught, and how a day of building ended in a review of the whole project. It became decisions D52 to D61. The decisions are in [DECISIONS.md](../DECISIONS.md) and the full review is in [REVIEW-2026-12-22.md](../REVIEW-2026-12-22.md); this is the story around them, in the order it happened.

## Where it started

The night before, the app had learnt to ask the car (D46): a scan of every module, then drives that keep asking for what the scan found. It had only ever asked pretend cars. Two small rounds came first:

- **D51 and `V1013`:** after a code review, each reply id got its own deadline in the firmware.
- **D52 and `V1014`:** the user widened the allowed services with 06, 0A, 18 and 19, so the manufacturer's trouble codes could be read too. On many cars Mode 03 returns only emissions codes. 14 (clear codes) stayed refused. The address sweep gained a third question, `22 F190`, for modules that speak only UDS.

Both were flashed, the loopback test passed (100 of 100 pulses), and the app went onto the phone.

## The first scan on the car

At 01:36 the user plugged in with the engine off and pressed Scan. In 11 minutes the board asked 3,109 questions and found four modules:

- **The engine (7E0)** answered everything the ₹200 clone never could. All 37 Mode 21 blocks came back whole, up to 114 bytes; the clone had stopped at 34. Mode 01 listed 60 standard values, including engine speed, air flow, rail pressure and load, the four the 12 December work had failed to find in Mode 21. It answered a question about 6 ms after it was asked, so the app's own 50 ms spacing set the pace.
- **The ABS module (7D1)** gave its identity.
- **7C6** refused every one of 1,433 questions with "conditions not correct". Because that reply is not "service not supported", the app took it for a Mode 22 module and planned the full 0000–FFFF sweep: "about an hour" that would have gathered nothing.
- **7D2** refused what it was asked.

The scan paused for the engine start as designed, resumed into the same record, and 11 s later the link dropped. The car's messages were still arriving at full rate and the board still showed it was on the bus. The phone's log had rolled over, so which failure it was is not known.

## What the scan taught: Scans as steps (D54)

The user could not tell where the scan stood or how much was left, and a pause in place mixed two visits into one record. Their answer:

- Scan opens a **Scans page**, a history of sessions like History, with **New scan session**.
- A scan is **three visible steps**: Check the car, Find modules, Read each module. The recorder paper went ("Steps only").
- The long Mode 22 sweep became **its own optional step**, started on purpose, with the engine running.
- A stopped scan **continues only on the same car**, checked by asking its VIN once and comparing it privately.
- A **link drop is named**, one of four failures the code can tell apart, and Continue waits for the user.

It was drawn on the website, approved, built on its own branch and checked on an emulator with the real scan copied in.

## The same day, alongside

- **Every action at the bottom (D53).** The top bar kept only the status. A row of four, in the user's order, Scan, History, Lessons and Coach, sits above the big button, which keeps the bottom edge for a blind reach. "Drives" became "History".
- **Other cars (D55).** A Baleno and a Honda City were coming, and the app knew only the Verna. Agreed: the standard Mode 01 values first, as a generic driver for any car; friends borrow the user's adapter, with no ELM327 support. Per-car tables and a matcher stayed "discussed".
- **Driving lessons (D48)** were reviewed and merged: six lessons, each learn, practise, review.
- **Four seams closed (D56).** A map of the whole app, shown to the user, found five weak spots. Four were fixed: History shows how a drive went, one review sheet after a lesson, an example returns to its lesson, and Stop sits on the lesson's page. The fifth was D54's.

By evening everything was merged into `cardiag-app` and on the phone. 713 tests passed.

## The strict review

The user then asked for a strict review of everything: what is unfinished, and the code and the design, "a model codebase". Six reviewers each read one part in full, and the serious claims were checked against the code by hand. The verdict:

- **The read-only rule held in the app, but not everywhere in the firmware.** Two places could hand a frame to the CAN driver at once and garble it, and the bench commands `H` and `D` drove the transmit pin outside the guard.
- **The parts were well made, but the whole had grown sideways:** two systems asking the car, three kinds of playback, five kinds of mark, two schedulers inside one speaker. Most medium bugs sat on those seams.
- **The goal in PRODUCT.md, a report for a technician, was the least built part,** while the coach and lessons, not in the goal, were the most polished.
- **About a hundred statements in the docs were no longer true.**

Four confirmed bugs mattered before the next car visit: the transmit race, the bench commands, a scan that could start with no tap after picture-in-picture, and lessons that faded on the very drive the mistake was made.

## Five questions, four answered

| Question | The user's answer |
|---|---|
| What is Cardiag first? | Both, with equal weight (D57) |
| Coach and lessons | One Coach, with a lesson as its focus (D58) |
| Playback | One player in History, and the sample drive removed (D59) |
| Marks and words | Still open |
| The bench commands and ELM Check | A separate bench image, and ELM Check archived (D60) |

D58 and D59 are to be drawn on the website and approved before they are built.

## M0, then the board and the phone

The unfinished work was set out as milestones M0 to M7. The user said "Start M0", and it was built in three parallel parts (firmware, app core, screens), each reviewed independently, fixed, and reviewed again (D61):

- firmware `V1015` hands frames to the driver from one place, gives each request its own wait, holds the engine's reply ids after a broadcast, and stays silent until it has heard the car steadily for 3 s;
- the app holds a scan press outside the screen, counts a lesson's chance when it closes, restarts the wait on each "please wait", and stores a refused request as "not sent".

780 tests passed. On the user's go-ahead, each in turn: `V1015` was flashed and checked on the bench, the app was installed with the drives kept, and the work was committed and pushed.

## What is still open

- Nothing from M0 has been tried on the car. That is M2, the next visit.
- The six Learn texts wait for the user's read; the board screen's two new lines and the app's new words wait for the user's look.
- Q4, marks and words.
- Why the link dropped; what 7C6 and 7D2 are; the 17 Mode 21 ids refused with 0x79.
