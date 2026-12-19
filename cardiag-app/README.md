# Cardiag

An Android app that records how a car behaves in real driving. It connects by USB to the RP2350 board in `firmware/`, shows a live drawing of the engine, and keeps every message the car sends. Part 1 of five ([roadmap](../docs/superpowers/plans/2026-12-19-cardiag-roadmap.md)).

**It only listens.** The app can send the board five commands (`C N V L F`), none of which puts anything on the car's bus. It has no internet and no location permission.

## Build and test

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
```

Debug and benchmark builds also contain a stage for screenshots and timing:

- `--ef t 40` shows the demo at second 40, `--ez recorder true` the recorder page.
- `--ez listen true` runs a pretend board that only listens, as a real one does today.
- `--ez bench true` runs the whole live screen at twice the car's message rate.

```bash
adb shell am start -n dev.cardiag/dev.cardiag.stage.StageActivity --ez listen true
```

## Drives on storage

One folder per drive in the app's private storage: `drive.json`, `raw-0.log.gz` (more after a pause), `marks.jsonl` and `motion.csv`. The raw log is in `tools/canlog.py`'s format, so `canlog.py replay` reads it once unzipped. Everything is flushed every five seconds. After a crash the gzip file has no ending; the app reads it to the last flush, while `gunzip` may stop a little earlier.

## Known limits

- It has been timed on one fast phone only; a cheaper one may struggle.
- It has recognised the real board (2026-12-19) but has never been used in a car.
- Engine speed comes from message 316 and is only likely. It moves the drawing but is never shown as a number.
- Load, rail pressure and temperature appear only in the demo until the app may ask the car (plan 4).
