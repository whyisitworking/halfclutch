# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack
Native Kotlin and Jetpack Compose in `cardiag-app/`: a plain-Kotlin core, a Compose UI module and the Android app. A Waveshare RP2350 board with its own firmware (`firmware/`) is the adapter.

## Users
Ordinary drivers, not mechanics. The first is the user, driving their own Hyundai Verna 1.6 CRDi, often one-handed. Friends with other cars borrow the adapter next (D55). The technician is a second reader: they see the finished report, never the app.

## Product Purpose
Halfclutch has two purposes with equal weight (D57):

1. **What the car said.** Record how the car behaves in real driving, and scan what its modules report, so an LLM can turn it into a simple report a technician can act on. Success is a driver asking for one specific thing, such as cleaning the EGR, instead of a general service.
2. **How the car is driven.** A driving coach that speaks rarely while you drive, and short lessons (learn, practise, review) on throttle, brakes, fuel, clutch, gears and warm-up.

Both come from the same recording. It also showcases optimising a car with AI.

## Positioning
Service centres have the tools but test a parked car in a garage. Halfclutch records the car on the road, in the owner's own hands, and tells the owner how they drive it.

## Operating Context
- The phone connects by USB cable to the RP2350 board on the car's OBD port. The phone runs on battery meanwhile.
- One live screen. With the board plugged in it shows live values; recording starts only with Record.
- A row above the big button holds Scan, History, Lessons and Coach (D53).
- Scan works parked: a scan session in steps, which can pause and continue on the same car (D54).
- While recording, the app keeps asking read-only questions the scan found answers to (D46). The coach watches and, at its chosen level, speaks.
- "Mark moment" marks a moment; holding it also records the driver's words (D38). Turning words into text is not built yet.
- Drives and scans are shared as files the user sends on. The file meant for an LLM is not built yet.

## Capabilities and Constraints
- Read-only towards the car, always: no sessions, no security access, no writing, no routines, no clearing codes. The allowed services are listed in CLAUDE.md (D2, widened by D52).
- The board stays silent until it has heard the car steadily, and asks only of ids it has not heard (D46, D61).
- No internet permission, no location, no diagnosis inside the app.
- Every VIN is removed from everything shared.
- The meaning of most Mode 21 bytes is unknown. They are called unknown, never guessed. Standard Mode 01 values are known.
- English only. Built for the Verna first; it listens to any car and will read standard values from any car (D40, D55). Car knowledge sits in a separate profile.
- Only the RP2350 adapter is supported. ELM327 adapters are not (D55).

## Brand Commitments
- Name: Halfclutch (D68). It was Cardiag until 2026-12-25; the code, the folders and the app id `dev.cardiag` keep the old name.
- The look is defined by `website/page.html` (D37). The earlier frozen design is in `docs/design/approved/`.
- Show, then ask: every new look is drawn on the website and approved before it is built.
- Live presence is quiet, with rare surprises. The coach speaks rarely, and by design not at a busy moment (D47).

## Evidence on Hand
- A full scan of the Verna through the RP2350, 2026-12-22 (four modules, 3,109 questions; kept by the user, not in the repo).
- An earlier scan through the ELM327 clone: `docs/reports/2026-12-12-scan1.csv`.
- Real bus captures: `captures/`.
- Three real recorded drives: `samples/drives/`.
- No coached drive, lesson drive, spoken note or LLM report exists yet. Mock-ups label theirs as invented.

## Product Principles
1. The driver should never need to look at or reach for the phone.
2. Make people feel something first, then inform them; never overwhelm.
3. Say what is known, what is likely and what is unknown.
4. Nothing leaves the phone unless the user sends it, and they can read it first.
