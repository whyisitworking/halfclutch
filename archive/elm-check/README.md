# ELM Check

Small Android app that tests whether an ELM327 OBD-II adapter can actually do the manufacturer-specific
(Mode 21/22) reads needed for extended engine data, rather than trusting what the listing claims.

Read-only: every request goes through `ReadOnlyGuard` (services 01, 02, 03, 07, 09, 1A, 21, 22 only).
It never clears codes, opens diagnostic sessions, unlocks security or writes.

## Checks

| # | Check | What it proves |
|---|-------|----------------|
| 1 | Adapter reset | ELM327 banner; accepts ATE0/ATL0/ATS1/ATH1 |
| 2 | Adapter identity | ATI, AT@1, battery voltage |
| 3 | Rejects made-up commands | `ATXJ` must return `?`; clones that answer OK to anything are flagged |
| 4 | Car protocol | Auto-detect, which ECUs answer |
| 5 | Multi-frame reply (VIN) | Mode 09 VIN reassembles from several CAN frames with no gaps |
| 6 | ECU addressing | `AT SH` really changes the target (sends to a nonexistent 7E5; the engine must stay silent), `AT CRA` really filters |
| 7 | Flow control | `AT FCSH/FCSD/FCSM` supported |
| 8 | Extended data | Tries 21 01–05, 1A 90, 22 F190/F187/F189/F18C on the engine ECU (7E0); reports which service family the car answers |
| 9 | Speed and stability | 20 s of RPM requests (rate, % lost) and 15 repeats of the longest extended reply |

Frame loss is detected by checking ISO-TP sequence numbers and declared lengths (`ResponseParser`).

## Use

1. Pair the adapter in Android Bluetooth settings (PIN usually 1234 or 0000). Wi-Fi adapters: join the adapter's network.
2. Plug into the car, ignition ON (engine running is best).
3. Pick the adapter, tap **Run checks**, then **Share report** to send the result and raw transcript.
   Every run is also saved on the phone under `Android/data/dev.elmcheck/files/reports/`
   (a dated file plus `latest.txt`); fetch it with
   `adb pull /sdcard/Android/data/dev.elmcheck/files/reports/latest.txt`.

The four **Simulator** options run the same checks against a built-in fake ELM327 + car
(a genuine adapter, a bad clone, a clone that only works when the ECU spaces its frames,
and a clone that holds only five frames per request),
so you can see what pass and fail look like without hardware.

If extended replies come back cut short, the app retries them with its own flow-control frame,
first with no gap and then asking the ECU for 10, 25 and 50 ms between frames. If one setting
reads everything cleanly, the verdict says the adapter works only with a workaround.
If none does, it switches the adapter to raw frames and sends the flow control itself,
four frames at a time.

**Scan Mode 21 / 1A ids** asks the engine ECU for every Mode 21 id (00–FF) and every service 1A
option (80–9F), and lists which answer, how long each reply is and the bytes read. It takes a
minute or two, can be stopped and resumed, and saves `latest-scan.txt` and `latest-scan.csv` in the
same reports folder. With an adapter that cuts long replies short, it still reports each reply's
full length and the bytes that did arrive.

**Watch and log to CSV** reads the standard Mode 01 values the ECU supports and the Mode 21 ids
listed in the box, over and over until you tap **Stop**, writing one row per reading to
`watch-<time>.csv` (also copied to `latest-watch.csv`). **Mark this moment** adds a numbered marker
row, to note when something changed.

Bluetooth LE-only adapters (e.g. Vgate iCar Pro 2S) are not supported yet; this targets the classic-Bluetooth clones.

## Build

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`
