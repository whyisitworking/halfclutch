# Circuit: ESP32-S3 CAN logger for the OBD port (shelved)

**Shelved on 2026-12-11 by [D10](DECISIONS.md).** The current design is [CIRCUIT.md](CIRCUIT.md). Kept because the power and protection wiring applies if a board is ever powered from the car.

Decided in [D9](DECISIONS.md). Designed 2026-12-11. Not yet built or tested.

## Parts

| Ref | Part | Notes |
|---|---|---|
| U1 | ESP32-S3 dev board, WROOM-1-N16R8 (AYWHP, DevKitC-1 layout) | Third-party board; see "Check on arrival" |
| U2 | SN65HVD230 module (CJMCU-230 or Waveshare) | 3.3 V transceiver. Buy 2–3: fake chips are common on CJMCU boards |
| U3 | 12 V→5 V buck module, LM2596 (40 V input) | Its input rating must be above the TVS clamp voltage. Avoid the MP1584EN (28 V) and "Mini-360" (23 V) with this TVS |
| U4 | microSD SPI breakout (optional) | 3.3 V logic |
| F1 | 1 A inline blade or glass fuse | As close to OBD pin 16 as possible |
| D1 | 1N5819 Schottky | Reverse-polarity protection on the 12 V input |
| D2 | P6KE24A or SMBJ24A TVS (unidirectional) | Clamps spikes to about 33 V. A P6KE39A clamps at about 54 V, too high for an LM2596 |
| D3 | 1N5819 Schottky | Stops the buck and USB back-feeding each other |
| C1 | 100 µF 35 V electrolytic | Across the buck input |
| R1, R2 | 100 kΩ, 22 kΩ | Battery-voltage divider |
| C2 | 100 nF | Across R2, filters the ADC reading |
| R3 | 10 kΩ | Pull-up on the transceiver's CTX input |
| JP1 | 2-pin header + jumper cap | Transmit enable. **Left open** |
| SW1 | Push-button | Event marker |
| J1 | OBD-II male-to-female extension cable | Cut the tap from this, never the car's loom |

## Schematic

![Schematic](circuit-esp32.svg)

The drawing is [circuit-esp32.svg](circuit-esp32.svg). The text diagram below shows the same connections.

## Wiring

```
OBD-II (J1)                                                    U1 ESP32-S3 (J1 header side)
                                                               ┌───────────────┐
pin 16 +12V ──F1 1A──D1 ▶|──┬──────┬──── IN+ ┌────────┐        │               │
                            │      │         │ U3     │ OUT+ ──D3 ▶|── 5V      │
                        D2 TVS   C1 100µF    │ buck   │        │               │
                            │      │         │ 5.3 V  │        │               │
pin 4 chassis GND ──┬───────┴──────┴──── IN− └────────┘ OUT− ───── GND         │
pin 5 signal GND ───┘                                          │               │
                                                               │               │
                 after D1 ── R1 100k ──┬─────────────────────── GPIO7 (ADC1)   │
                                       ├── R2 22k ── GND       │               │
                                       └── C2 100n ── GND      │               │
                                                               │               │
                     ┌──────────────┐                          │               │
pin 6  CAN-H ─────── │ CANH     3V3 │ ───────────────────────── 3V3            │
pin 14 CAN-L ─────── │ CANL     GND │ ───────────────────────── GND            │
   (twisted, <30 cm) │ U2       CRX │ ───────────────────────── GPIO4 (TWAI RX)│
                     │ SN65HVD  CTX │ ──┬── JP1 (open) ──────── GPIO5 (TWAI TX)│
                     └──────────────┘   └── R3 10k ── 3V3      │               │
                                                               │               │
                     SW1 ── between GPIO6 and GND ───────────── GPIO6          │
                                                               │               │
                     U4 microSD:  CS ────────────────────────── GPIO10         │
                                  MOSI ──────────────────────── GPIO11         │
                                  SCK ───────────────────────── GPIO12         │
                                  MISO ──────────────────────── GPIO13         │
                                  VCC ── 3V3,  GND ── GND      └───────────────┘
```

### Pin table

| ESP32-S3 pin | Goes to | Purpose |
|---|---|---|
| 5V | D3 cathode (buck OUT+ via D3) | Power in |
| GND | Buck OUT−, U2 GND, U4 GND, OBD 4 + 5 | Common ground |
| 3V3 | U2 3V3, U4 VCC, R3 | 3.3 V supply for the modules |
| GPIO4 | U2 CRX | CAN receive |
| GPIO5 | JP1 → U2 CTX | CAN transmit (disconnected while JP1 is open) |
| GPIO6 | SW1 → GND | Event button, internal pull-up |
| GPIO7 | R1/R2 junction | Battery voltage (14.4 V reads as 2.60 V) |
| GPIO10–13 | U4 CS, MOSI, SCK, MISO | microSD over SPI |

All of these sit on one header row of the DevKitC-1 layout.

**Pins to leave alone on this board:** 0, 3, 45, 46 (strapping); 19, 20 (native USB); 35, 36, 37 (octal PSRAM); 43, 44 (UART0 console); 38 or 48 (RGB LED, depends on the board revision).

## Why it is wired this way

- **JP1 open = hardware listen-only.** With CTX pulled to 3.3 V by R3 and not connected to the ESP32, the transceiver cannot drive the bus whatever the firmware does. This enforces D2 in hardware. Closing JP1 would let the board send requests (Mode 01/21/22); that needs a new decision first.
- **No termination on U2.** The car's bus already has its two 120 Ω resistors. Remove the 120 Ω resistor on the module (marked "121", usually R2).
- **No level shifting.** The SN65HVD230 runs on 3.3 V, the same as the ESP32-S3's GPIO.
- **D3 and the buck set to 5.3 V.** D3 drops about 0.3 V, so the board sees about 5.0 V. D3 stops USB power flowing back into the buck when both are connected.
- **Pin 16 is always live.** The board draws roughly 40–60 mA from the battery while awake. Unplug it when parked, or have the firmware deep-sleep when GPIO7 shows the engine is off (below about 13.0 V).

## Build order and checks

1. **Buck alone.** Feed it 12 V from a bench supply or the car, set the output to 5.3 V, and only then connect it to the board.
2. **Transceiver.** Remove the 120 Ω resistor. Check CANH to CANL now reads open circuit (tens of kΩ), not 120 Ω.
3. **Bench check without the car.** Power from USB only. Close JP1, run a TWAI self-test (`TWAI_MODE_NO_ACK` with self-reception). It passes only if U2 is real and wired correctly. Open JP1 again afterwards.
4. **Car, ignition off.** Measure across OBD pins 6 and 14: about 60 Ω means a terminated CAN bus is there. Measure pin 16 to pin 4: about 12.5 V.
5. **Car, ignition on.** JP1 open, firmware in `TWAI_MODE_LISTEN_ONLY` at 500 kbit/s. Frames should arrive immediately (0x316, 0x329 and others, see D7).

## Check on arrival (AYWHP board)

- The module's metal can should read `ESP32-S3-WROOM-1` and `N16R8`.
- Look for solder-jumper pads labelled `IN-OUT` and `RGB` on the back. Leave `IN-OUT` unbridged.
- With only USB connected, measure the 5V pin. Some copies show well under 5 V there; that is fine for this circuit because we feed 5 V in, not out.
- The board may be one breadboard row wider than Espressif's original.

## Firmware starting point

```c
#include "driver/twai.h"

twai_general_config_t g = TWAI_GENERAL_CONFIG_DEFAULT(GPIO_NUM_5, GPIO_NUM_4, TWAI_MODE_LISTEN_ONLY);
twai_timing_config_t  t = TWAI_TIMING_CONFIG_500KBITS();
twai_filter_config_t  f = TWAI_FILTER_CONFIG_ACCEPT_ALL();
g.rx_queue_len = 256;

twai_driver_install(&g, &t, &f);
twai_start();
```

This is the long-standing `driver/twai.h` API, also bundled with the Arduino-ESP32 core. ESP-IDF 5.5 and later add a newer handle-based API (`twai_new_node_onchip`); either works.
