# cardiag

Reading diagnostic and live data from a Hyundai Verna 1.6 CRDi (D4FB diesel) over OBD-II, including manufacturer Mode 21/22 data, to find places to optimise.

## Read first

- [docs/TIMELINE.md](docs/TIMELINE.md): current state ("Now"), what's next, and a dated history.
- [docs/DECISIONS.md](docs/DECISIONS.md): numbered decisions (D1, D2, …) with reasons and status.
- [docs/story/](docs/story/): the story of a stretch of work, in the order it happened: what was asked, found, drawn and chosen, and why. Add one after a day of design work.
- [docs/CIRCUIT.md](docs/CIRCUIT.md): the RP2350 USB CAN adapter circuit (D10).
- [elm-check/README.md](elm-check/README.md): the Android adapter-checking app.

## Standing rules

- **Read-only.** Nothing we build may open diagnostic sessions, use security access, write, run routines or clear codes. Allowed services: 01, 02, 03, 06, 07, 09, 0A, 18, 19, 1A, 21, 22 (see D2, widened by D52). Change this only on an explicit user decision, recorded in DECISIONS.md.
- **Keep the docs current.** When something is decided, add a D-entry to DECISIONS.md. When something happens (a test result, a purchase, a delivery, a build), add it to TIMELINE.md and update its "Now" and "Next" sections. Use absolute dates.

## Layout

- `elm-check/`: Kotlin/Compose Android app (package `dev.elmcheck`). Build with `./gradlew assembleDebug`; test with `./gradlew testDebugUnitTest`.
- `cardiag-app/`: the Cardiag Android app (package `dev.cardiag`, D27, D36). Listen-only so far. Three modules: `:core` (plain Kotlin), `:ui` (Compose), `:app` (Android). Build with `./gradlew :app:assembleDebug`; test with `./gradlew test`. Architecture: [cardiag-app/README.md](cardiag-app/README.md).
- `website/`: the demo page, and the reference for how the app looks. Change `page.html`, then run `python3 website/build.py`.
- `samples/`: real recorded drives for demos, tests and decoding. Never edit them.
- `firmware/`: RP2350 adapter firmware (D10). `core/` is hardware-independent C; run its host tests with `make test` in `firmware/`.
- `tools/`: `canlog.py`, the Mac-side logger and read-only asker for the RP2350 adapter (D19, D22). Standard library only; test with `python3 -m unittest test_canlog` in `tools/`.
- `docs/`: decisions, timeline and circuit.
