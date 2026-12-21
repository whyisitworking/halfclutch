# cardiag firmware

Firmware for the Waveshare RP2350-LCD-1.47 USB CAN adapter. The decision and its reasons are in [D10](../docs/DECISIONS.md); the wiring is in [CIRCUIT.md](../docs/CIRCUIT.md).

**Status (2026-12-22):** `V1014` (D52) compiles for the RP2350 and its core passes the host tests (`make test`). It is not flashed yet: the board still runs `V1013`, which was flashed on 2026-12-22 and passes the bench loopback (20 of 20 runs, 5 of 5 echoed). Nothing has been sent to a car yet.

## What it does today

It receives every frame on the car's 500 kbit/s CAN bus and writes it to the USB serial port, with a status screen. Since D22 it can also send read-only requests.

It starts silent (D12): GP1 is driven high as the first act of `main` and can2040 is started without a transmit pin. The host command `O` enables transmit; `L`, `C`, a lost USB host or a transmit fault make it silent again. While enabled, it sends only guarded single-frame read requests (`t7E08…`) and the flow control for their replies, and gives up on a frame that has not gone out in 100 ms (status `F80`). See D22.

Two diagnostic commands: `E` prints the CAN driver's counters and a read-back of GP1 from the last transmit fault; `D` is a bench loopback test of the transmit path, refused unless the bus has been silent for 2 s.

The LCD shows whether the bus is alive, frames per second, total frames, distinct IDs, dropped frames and whether a USB host is connected. It is drawn with LVGL on the second core, so it cannot delay CAN or USB (D11).

## Layout

| Path | Contents |
|---|---|
| `core/` | Hardware-independent C, tested on the host: read-only guard, ISO-TP, frame queue, SLCAN protocol, bus statistics |
| `tests/` | Host tests for `core/` |
| `src/main.c` | Board code on core 0: can2040, the interrupt handler and USB |
| `src/display.c` | Board code on core 1: ST7789 driver glue and the refresh timer |
| `src/ui.c` | The status screen itself; shared by the board and the desktop preview |
| `sim/` | Desktop preview of the screen |
| `src/lv_conf.h` | LVGL settings, trimmed to fit in RAM |
| `Makefile` | Runs the host tests |
| `CMakeLists.txt` | Builds the board firmware; downloads can2040 and LVGL at pinned commits |

The board answers `V1014`. Requests (D46): after `O`, the guard accepts a single-frame read request for one of the read-only services 01, 02, 03, 07, 09, 1A, 21, 22 (D2) or 06, 0A, 18, 19 (D52; 14, clearing codes, stays refused) to 7DF, or to any physical id 0x700–0x7F7 that the board has not heard a frame from since power-up. The board keeps that "heard" set itself: every received frame marks its id, for good. A request it queues to X also makes X+8 (the reply id) "pending": a request to X+8 is refused from that moment until the reply has started, the reply window is over, or 5.5 s have passed (longer while the module says "please wait"). Every reply id has its own pending entry, so a later request to another id never releases an earlier one, and asking the same module again is allowed. So the board never transmits on an id a module of the car uses or is about to answer on, and the sweep still reaches every unheard id 0x700–0x7F7 except 0x7DF. Flow control is sent only for a first frame from the request id + 8. With no heard set the guard refuses every physical id.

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

Keys: `B` bus on/off, `U` USB host on/off, `D` drop frames, `O` driver overrun, `R` reset counters.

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

The result is `build-rp2350/cardiag.uf2`.

## Flash

1. Hold the board's BOOT button while plugging in USB. It appears as a USB drive.
2. Copy `cardiag.uf2` onto that drive. The board restarts into the firmware.

## Read frames

The board appears as a USB serial port and speaks SLCAN (Lawicel), so python-can, SavvyCAN and Linux `slcand` can read it. Frames look like this, one per line:

```
t3168051AF80C1A00007F
```

That is `t`, a 3-digit hex ID, the data length, then the data bytes.

| Command | Reply | Meaning |
|---|---|---|
| `O`, `L` | CR | Start sending frames (on by default) |
| `C` | CR | Stop sending frames |
| `S6` | CR | 500 kbit/s; any other rate is refused |
| `F` | `F00` or `F01` | `F01` means frames were dropped since the last `F` |
| `V`, `N` | version, serial | Identity |
| `t…`, `T…`, `r…`, `R…` | BEL | Transmit is refused |

## Not done yet

- Running on the car, and sending a read request there.
- Timestamps on frames.
- Checking the screen on the real board: colours, the 34-pixel column offset and orientation are unverified.
- Decoded values (RPM, speed) on the screen.
