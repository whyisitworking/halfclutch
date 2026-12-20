# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack
Native Kotlin and Jetpack Compose, sharing ELM Check's toolchain. It lives in `cardiag-app/`.

## Users
Ordinary drivers, not mechanics. The first is the user, driving their own Hyundai Verna 1.6 CRDi, often one-handed. The technician is a second reader: they see the finished report, never the app.

## Product Purpose
Record how a car behaves in real driving, so an LLM can turn it into a simple report that a technician can act on. Success is a driver asking for one specific thing, such as cleaning the EGR, instead of a general service. It also showcases optimising a car with AI.

## Positioning
Service centres have the tools but test a parked car in a garage. Cardiag records the car on the road, in the owner's own hands.

## Operating Context
- The phone connects by USB cable to an RP2350 board on the car's OBD port. The phone runs on battery meanwhile.
- The app is dormant until the board is plugged in. Connected with the app open shows full live telemetry; recording starts only with Record.
- The "Something felt off" button marks a moment; a long press also records the driver's words, which become text on the phone (D38).
- Finished drives are shared as a package with any LLM, which writes the report.

## Capabilities and Constraints
- Read-only towards the car, always (D2).
- No internet permission, no location, no diagnosis inside the app.
- The VIN is removed from everything shared.
- Asking the car for values needs the new transceiver and a parked check. Until then the app can only listen.
- The meaning of most Mode 21 codes is unknown. They are called unknown, never guessed.
- English only. Verna only at first; car knowledge sits in a separate profile.

## Brand Commitments
- Working name: Cardiag.
- The look is defined by `website/page.html` (D37). The earlier frozen design is in `docs/design/approved/`.
- Live presence is quiet, with rare surprises.

## Evidence on Hand
- Real scan of the Verna: `docs/reports/2026-12-12-scan1.csv`.
- Real bus captures: `captures/`.
- Three real recorded drives: `samples/drives/`.
- No spoken notes or reports exist yet. Mock-ups label theirs as invented.

## Product Principles
1. The driver should never need to look at or reach for the phone.
2. Make people feel something first, then inform them; never overwhelm.
3. Say what is known, what is likely and what is unknown.
4. Nothing leaves the phone unless the user sends it, and they can read it first.
