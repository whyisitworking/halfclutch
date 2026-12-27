# cardiag firmware

Firmware for the Waveshare RP2350-LCD-1.47 USB CAN adapter. The decision and its reasons are in [D10](../docs/DECISIONS.md); the wiring is in [CIRCUIT.md](../docs/CIRCUIT.md).

**Status (2026-12-27):** the board runs `V1015` (review M0, D60, D61), flashed 2026-12-22. It builds as two images, and its core passes the host tests (`make test`). `V1014` asked the car for the first time on 2026-12-22: a scan that found four modules. `V1015` has been on the road since 23 December and has recorded many drives; a scan with it is not recorded yet.

## What it does today

It receives every frame on the car's 500 kbit/s CAN bus and writes it to the USB serial port, with a status screen. Since D22 it can also send read-only requests.

It starts silent (D12): GP1 is driven high as the first act of `main` and can2040 is started without a transmit pin. The host command `O` enables transmit, but only once the board has heard the car's frames for at least 3 s with no gap over 1 s (so it knows which ids the car uses); before that `O` gets BEL, makes the board silent if it was asking (as `L`), and the host should try again. `L`, `C`, a lost USB host or a transmit fault make it silent again; except after a fault, a frame already queued first gets up to 5 ms to finish, so it is not cut short on the wire. While enabled, it sends only guarded single-frame read requests (`t7E08…`) and the flow control for their replies, and gives up on a frame that has not gone out in 100 ms (status `F80`). See D22.

Every frame goes to can2040 through one function, `send_guarded` in `src/main.c`, which runs the guard, marks the reply ids pending and queues the frame with interrupts off, so the flow control sent from the CAN interrupt can never interrupt a queue push from the main loop. The comment there gives the cost and the reasons.

The LCD shows whether the board may transmit (`LISTEN ONLY`, `ASKING` in blue, or `SILENT: TX FAULT` in red after a fault, until the next accepted `O`), whether the bus is alive, frames per second, total frames, distinct IDs, dropped frames and whether a USB host is connected. It is drawn with LVGL on the second core, so it cannot delay CAN or USB (D11).

## Two images (D60)

| Image | What it is |
|---|---|
| `cardiag.uf2` | The car's image. No code drives the CAN transmit pin except can2040 behind the guard. Answers `NCDG1` to `N`; `D`, `H` and `E` get BEL. |
| `cardiag-bench.uf2` | The bench image: the car's image plus `src/bench.c`, built with `CARDIAG_BENCH`. Answers `NCDB1` to `N`, so the app does not take it for a car adapter. **Never plug it into a car.** |

Both answer `V1015` to `V`. The bench image's extra commands:

| Command | Reply | Meaning |
|---|---|---|
| `D` | `Didle=… echoed=…/5 fall_us=… rise_us=…` | Loopback test of the transmit path: pulls the bus dominant for 20 µs, five times, and watches the receive pin follow |
| `H` | `Hheld_ms=2005 tx_pin=… rx_pin=…` | Holds the bus dominant for 2 s, for measuring CAN-H and CAN-L with a multimeter |
| `E` | `Epin=… rx=… tx=… try=… err=… \| fault …` | The CAN driver's counters now and at the last transmit fault, and a read-back of GP1 while that frame was pending |

The build checks this: after linking, `check_image.cmake` fails the build (and deletes `cardiag.elf`) if the bench marker string or bench functions are in the car's image, and fails it if they are missing from the bench image.

`D` and `H` are refused (BEL) while transmit is enabled, in the first 2 s after power-up, and within 2 s of the last frame on the bus. A sleeping car's bus passes that test, which is why they are not in the car's image.

## Layout

| Path | Contents |
|---|---|
| `core/` | Hardware-independent C, tested on the host: read-only guard, heard and pending ids (`heard.c`), reply tracking and flow control (`tester.c`), the one ISO-TP frame the board builds itself, its flow control (`isotp.c`), frame queue, SLCAN protocol, bus statistics |
| `tests/` | Host tests for `core/` |
| `tests/shared/` | Shared with the app and `tools/`: `read-only-services.txt`, the services `guard.c` allows, checked by `test_guard.c`, the app's `RequestTest` and `tools/test_canlog.py`; `guard-cases.txt`, frames and the guard's verdict, run by `test_guard.c` and (the `both` cases) by the app's `GuardCasesTest` through `SimBoard` |
| `src/main.c` | Board code on core 0: can2040, the interrupt handler and USB |
| `src/bench.c` | Bench commands `D`, `H`, `E`; only in the bench image |
| `src/display.c` | Board code on core 1: ST7789 driver glue and the refresh timer |
| `src/ui.c` | The status screen itself; shared by the board and the desktop preview |
| `sim/` | Desktop preview of the screen |
| `src/lv_conf.h` | LVGL settings, trimmed to fit in RAM |
| `Makefile` | Runs the host tests |
| `CMakeLists.txt` | Builds the two board images; downloads can2040 and LVGL at pinned commits |
| `check_image.cmake` | Run after each link: no bench code in the car's image (D60) |

The board answers `V1015`. Requests (D46): after `O`, the guard accepts a standard (11-bit) data frame holding a single-frame read request for one of the read-only services 01, 02, 03, 07, 09, 1A, 21, 22 (D2) or 06, 0A, 18, 19 (D52; 14, clearing codes, stays refused), with every byte after the request 0x00, to 7DF, or to any physical id 0x700–0x7F7 that the board has not heard a frame from since power-up. The board keeps that "heard" set itself: every received frame marks its id, for good. A request it queues to X also makes X+8 (the reply id) "pending": a request to X+8 is refused from that moment until the reply has started, the reply window is over, or 5.5 s have passed (longer while the module says "please wait"). A request to 7DF makes each of 7E8–7EF pending the same way, each released when its own reply is over or its own window ends. Every reply id has its own pending entry, so a later request to another id never releases an earlier one, and asking the same module again is allowed. So the board never transmits on an id a module of the car uses or is about to answer on, and the sweep still reaches every unheard id 0x700–0x7F7 except 0x7DF. The board arms its reply tracking (`tester.c`) and marks the reply ids pending in one step when it queues a request, and every request waiting on a reply id is counted, so the id stays pending until the last of them is over. Flow control is sent only for a first frame from X + 8 while a request to X is still waiting, once per such request, to X; replies may come in any order. Replies to 7DF alone get none. With no heard set the guard refuses every physical id.

## Host tests

```bash
make test
```

## Preview the screen on the desktop

This renders the real screen code (`src/ui.c` with the same LVGL version and settings as the board) into images, one per scenario, at three times LCD size. It needs CMake and Ninja; the PNG conversion uses macOS's `sips`.

```bash
sim/preview.sh
```

The images land in [docs/ui-preview/](../docs/ui-preview/). To try other values, edit the `scenarios` table in `sim/preview.c`.

For a live window, fed by a pretend bus at about 1,500 frames a second (needs SDL2):

```bash
sim/live.sh
```

Keys: `B` bus on/off, `U` USB host on/off, `A` asking on/off, `F` transmit fault on/off, `D` drop frames, `O` driver overrun, `R` reset counters.

The preview shows layout, fonts and colours. It does not exercise the LCD driver, so the panel's offset, colour inversion and orientation still need checking on the board.

## Build for the board

You need the Pico SDK and the ARM compiler. On this machine both are in `~/.pico-sdk` (installed by the Raspberry Pi Pico VS Code extension).

The pins default to GP0 (receive) and GP1 (transmit), as drawn in the circuit. Add `-DCAN_RX_GPIO=<n>` or `-DCAN_TX_GPIO=<n>` to the first `cmake` line if you wire them elsewhere.

```bash
export PICO_SDK_PATH=$HOME/.pico-sdk/sdk/2.3.1
export PICO_TOOLCHAIN_PATH=$HOME/.pico-sdk/toolchain/15_2_Rel1
cmake -S . -B build-rp2350 -G Ninja -Dpicotool_DIR=$HOME/.pico-sdk/picotool/2.3.1/picotool
cmake --build build-rp2350
```

The results are `build-rp2350/cardiag.uf2` (the car's image) and `build-rp2350/cardiag-bench.uf2` (the bench image, D60).

## Flash

A ready-made `cardiag.uf2` is on the [releases page](https://github.com/whyisitworking/halfclutch/releases/tag/firmware-v1015), named `halfclutch-adapter-V1015.uf2`.

1. Hold the board's BOOT button while plugging in USB. It appears as a USB drive.
2. Copy `cardiag.uf2` onto that drive. The board restarts into the firmware. Use `cardiag-bench.uf2` only on the bench, and flash `cardiag.uf2` back before the board goes near the car.

## Read frames

The board appears as a USB serial port and speaks SLCAN (Lawicel), so python-can, SavvyCAN and Linux `slcand` can read it. Frames look like this, one per line:

```
t3168051AF80C1A00007F
```

That is `t`, a 3-digit hex ID, the data length, then the data bytes.

Commands end in CR (or LF). From `src/main.c` and `core/slcan.c`:

| Command | Reply | Meaning |
|---|---|---|
| `O` | CR, or BEL | Start sending frames and allow guarded requests. BEL until the bus has been heard for 3 s with no gap over 1 s; a refused `O` also makes the board silent, as `L` |
| `L` | CR | Start sending frames, listen-only (the state at power-up) |
| `C` | CR | Stop sending frames, and listen-only |
| `S6` | CR | 500 kbit/s; any other `S` gets BEL |
| `F` | `F` and two hex digits, e.g. `F00`, `F01`, `F80`, `F81` | Status since the last `F`, then cleared: bit 0x01, frames were dropped; bit 0x80, a transmit was abandoned and the board went silent |
| `V` | `V1015` | Firmware version |
| `N` | `NCDG1` | Board name; `NCDB1` on the bench image |
| `t…` | `z` CR, or BEL | After `O`: one guarded single-frame read request, `tIII8` and 8 data bytes. BEL before `O`, for any other length, and for anything the guard refuses |
| `T…`, `r…`, `R…` | BEL | Extended and remote frames are never sent |
| `D`, `H`, `E` | BEL | Bench commands; only the bench image answers them |
| empty line | CR | |
| any other, or a line over 32 characters | BEL | |

## Not done yet

- A scan of the car with `V1015`. `V1014` has done one; `V1015` changes how frames are queued, which only the car can test. Drives recorded with it are fine.
- Timestamps on frames.
- Checking the screen on the real board: colours, the 34-pixel column offset and orientation are unverified.
- Decoded values (RPM, speed) on the screen.
