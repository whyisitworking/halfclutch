# Halfclutch (cardiag)

The name is Halfclutch wherever a user sees it. The code, folders, firmware and app id `dev.cardiag` keep the old name, Cardiag (D68).

Reading diagnostic and live data from a Hyundai Verna 1.6 CRDi (D4FB diesel) over OBD-II, including manufacturer Mode 21/22 data, to find places to optimise.

## Read first

- [docs/TIMELINE.md](docs/TIMELINE.md): current state ("Now"), what's next, and a dated history.
- [docs/DECISIONS.md](docs/DECISIONS.md): numbered decisions (D1, D2, …) with reasons and status.
- [docs/story/](docs/story/): the story of a stretch of work, in the order it happened: what was asked, found, drawn and chosen, and why. Add one after a day of design work.
- [docs/CIRCUIT.md](docs/CIRCUIT.md): the RP2350 USB CAN adapter circuit (D10).
- [docs/REVIEW-2026-12-22.md](docs/REVIEW-2026-12-22.md): the whole-project review and its milestones M0–M7, the plan for what comes next.
- [cardiag-app/README.md](cardiag-app/README.md) and [firmware/README.md](firmware/README.md): the app and the adapter firmware as they are.

## Standing rules

- **Read-only.** Nothing we build may open diagnostic sessions, use security access, write, run routines or clear codes. Allowed services: 01, 02, 03, 06, 07, 09, 0A, 18, 19, 1A, 21, 22 (see D2, widened by D52). Change this only on an explicit user decision, recorded in DECISIONS.md.
- **Keep the docs current.** When something is decided, add a D-entry to DECISIONS.md. When something happens (a test result, a purchase, a delivery, a build), add it to TIMELINE.md and update its "Now" and "Next" sections. Use absolute dates.

## Layout

- `cardiag-app/`: the Halfclutch Android app (package `dev.cardiag`, D27, D36). It listens, and asks read-only (D46): scans of the car's modules, and asking during drives. Also the driving coach, trained instead of ruled (D65), its one switch and Practice (D66, D48). Three modules: `:core` (plain Kotlin), `:ui` (Compose), `:app` (Android). Build with `./gradlew :app:assembleDebug`; test with `./gradlew test`. Architecture: [cardiag-app/README.md](cardiag-app/README.md).
- `firmware/`: RP2350 adapter firmware (D10). `core/` is hardware-independent C; run its host tests with `make test` in `firmware/`. The CMake build makes two images (D60): `cardiag.uf2` for the car and `cardiag-bench.uf2` for the bench only. See [firmware/README.md](firmware/README.md).
- `tools/`: Mac-side Python, standard library only. `canlog.py` is the logger and read-only asker for the RP2350 adapter (D19, D22); `pedals.py` checks the parked pedal test from a shared drive (D47); `clips.py` cuts a lesson example clip from a sample drive. Test all three with `python3 -m unittest` in `tools/`.
- `website/`: the demo page, and the reference for how the app looks. Change `page.html` (or `live.js`, the live screen, and `car.js`, the see-through car), then run `python3 website/build.py`.
- `samples/`: real recorded drives for demos, tests and decoding. Never edit them.
- `poc/`: throwaway experiments, neither in the app nor built with it. `poc/coach/` tests and trains the new coach (D65): `live.py` writes the trees the app ships; see [poc/coach/README.md](poc/coach/README.md).
- `archive/`: work no longer used, kept for reference, neither built nor tested: `elm-check/`, the earlier ELM327 checking app (D60). See [archive/README.md](archive/README.md).
- `docs/`: decisions, timeline, the review, the circuit, designs (`design/`, `superpowers/`) and stories (`story/`).
