# Halfclutch

**See inside your car while you drive it, and get coached on how you drive.** An Android app and a small home-made USB CAN adapter that plug into the car's OBD-II port. They only ever read.

### [▶ Open the live demo](https://whyisitworking.github.io/halfclutch/)

It plays a real recorded drive in your browser. No car needed.

## What it does

<img src="docs/media/demo.gif" width="240" align="right" alt="The Halfclutch app playing a real drive: a see-through car with its pedals, gear, engine and driven wheels moving, then a close view of the pistons">

- **Shows the car working.** The pistons, pedals, gear and road move with the car's own messages, more than 1,000 of them a second.
- **Coaches you out loud.** It notices a labouring engine, a clutch held down or a late gear change, and says so in a few plain words. It runs on the phone, with no internet.
- **Records every drive.** Play one back later with the coach's comments at the moments they belong to.
- **Checks for engine problems,** and scans the car's modules for what each one can tell. The engine check still has to be confirmed on the car.

It is built for one car, a Hyundai Verna 1.6 CRDi (the D4FB diesel; the Verna is called Accent in many countries). [Other cars](#will-it-work-with-my-car) can be recorded and scanned.

<br clear="right">

## The adapter

Two ready-made boards, one resistor and a cut OBD-II extension cable, soldered on a small dot board. The phone powers it over USB.

![Schematic: OBD-II pins 6 and 14 go to CAN-H and CAN-L of a Waveshare SN65HVD230 CAN board. Its CTX and CRX go to GP1 and GP0 of a Waveshare RP2350-LCD-1.47. A 10 kΩ resistor pulls CTX up to 3.3 V. OBD-II pin 5 is the shared ground.](docs/circuit.svg)

| Part | What it is |
|---|---|
| U1 | Waveshare RP2350-LCD-1.47 |
| U2 | Waveshare SN65HVD230 CAN Board, with its 120 Ω resistor (marked 121) removed |
| R3 | 10 kΩ resistor |
| J1 | OBD-II extension cable with one end cut off |
| Board | Double-sided dot board with plated holes, 9 × 14 holes; two 9-way female sockets for U1; 4 header pins for U2 |

> [!WARNING]
> - **Fit R3.** Without it, the board can block all traffic on the car's CAN bus while it restarts or is being flashed.
> - **Keep OBD-II pin 16 away from everything.** It is live 12 V.
> - **Check your cable with a meter.** The wire numbers in the schematic are those of one extender.

[docs/CIRCUIT.md](docs/CIRCUIT.md) has the full build: the board layout, every connection, and the meter checks to make before it goes near a car.

<details>
<summary>The dot-board layout</summary>

![Dot-board layout from the top, the bottom and the side](docs/dotboard-waveshare.png)

</details>

## It only reads

A mistake on a car's network can matter, so reading is enforced in the adapter itself, whatever the phone asks for:

- It starts silent, and may ask only after hearing the car steadily for 3 seconds.
- It passes on [12 diagnostic services](firmware/tests/shared/read-only-services.txt), all of which only read. Clearing codes, writing, running routines, opening diagnostic sessions and security access are refused.
- It sends only to the standard OBD request id, 7DF, and to diagnostic ids (700 to 7F7) it has not heard the car use since it was powered up.

The rule is in [`guard.c`](firmware/core/guard.c). The firmware, the app and the Mac tools are tested against the same list.

The app has no internet and no location permission. Nothing leaves the phone unless you share it, and the VIN is removed from what you share.

## Try it without a car

Read one of the [recorded drives](samples/) with nothing but Python 3 on a Mac or Linux:

```bash
git clone https://github.com/whyisitworking/halfclutch.git
cd halfclutch
gunzip -c samples/drives/1797708944534/raw-0.log.gz > /tmp/drive.log
python3 tools/canlog.py replay /tmp/drive.log
```

It counts the messages by id.

The adapter itself speaks SLCAN, so tools such as python-can, SavvyCAN and `slcand` can read a car live through it. Open it listen-only (`L`): the usual open command, `O`, also lets it send the read-only requests above.

## Build it

**1. Firmware.** The easy way: [download it ready-made](https://github.com/whyisitworking/halfclutch/releases/tag/firmware-v1015), hold BOOT while plugging in the board, and copy the `.uf2` file onto the drive that appears.

To build it yourself, you need the [Pico SDK](https://github.com/raspberrypi/pico-sdk), the Arm compiler, CMake and Ninja.

```bash
cd firmware
make test                                  # tests on your computer, no board needed
export PICO_SDK_PATH=/path/to/pico-sdk
cmake -S . -B build-rp2350 -G Ninja
cmake --build build-rp2350
```

Hold BOOT while plugging in the board, then copy `build-rp2350/cardiag.uf2` onto the drive that appears. Never put `cardiag-bench.uf2` in a car: it is for testing on a desk. More in [firmware/README.md](firmware/README.md).

**2. App.** You need a 64-bit Arm phone with Android 8 or newer, the Android SDK, the NDK, Rust with the `aarch64-linux-android` target, and Hugging Face's `hf` command. The first script downloads and builds the coach's voice; it is written for a Mac.

```bash
cd cardiag-app
tools/phonon.sh
./gradlew :app:assembleDebug
```

There is no ready-made APK yet. More in [cardiag-app/README.md](cardiag-app/README.md), including how to run the app on a pretend adapter.

## Will it work with my car?

| | Verna 1.6 CRDi | Another car with 11-bit, 500 kbit/s CAN on OBD-II pins 6 and 14 |
|---|---|---|
| Record the raw messages | Yes | Yes, if the car sends any to the port |
| Scan the modules | Yes | Should work, not tried |
| Moving engine, coach, engine check | Yes (engine check not yet confirmed) | Not yet: the app must first be taught that car's messages |

What the Verna's messages mean is in [`verna.json`](cardiag-app/core/src/main/resources/verna.json), with how sure each one is.

## How the coach learned

The app finds each gear change, press, lift and braking by arithmetic. Boosted decision trees then judge it from 364 numbers. They learned from 2,736 judged moments on 16 real drives; another 417 were too unclear to use.

On drives they had not seen, they caught 204 of 275 mistakes, and called 54 fine moments mistakes. **Those marks were made by Claude, not by a driving instructor, for one driver in one car.** The experiments, including the ones that failed, are in [poc/coach/](poc/coach/).

## Find your way around

| Folder | What is in it |
|---|---|
| [`cardiag-app/`](cardiag-app/) | The Android app: Kotlin and Jetpack Compose |
| [`firmware/`](firmware/) | The adapter's firmware: C, [can2040](https://github.com/KevinOConnor/can2040) and LVGL |
| [`tools/`](tools/) | Command-line logger and reader, Python standard library only |
| [`samples/`](samples/) | Three real drives, 27 minutes |
| [`website/`](website/) | The live demo |
| [`docs/`](docs/) | The circuit, [every decision and its reason](docs/DECISIONS.md), the [timeline](docs/TIMELINE.md) and the [story](docs/story/) |

The project was called Cardiag until December 2026, and the code still uses that name. It is built with [Claude Code](https://claude.com/claude-code), and the docs are the working notes of that.

## Contributing

Questions, and recordings from other cars, are welcome in the [issues](https://github.com/whyisitworking/halfclutch/issues). Take the VIN out of anything you post. Changes that let the adapter write to a car will not be accepted.

## Licence

[GPL-3.0](LICENSE). The Barlow fonts are under the [SIL Open Font License](cardiag-app/FONT-LICENCE-OFL.txt).

This is a hobby project, not affiliated with Hyundai or Waveshare. You connect it to your car at your own risk. Keep your eyes on the road, not on the phone.
