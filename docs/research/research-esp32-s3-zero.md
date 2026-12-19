# Waveshare ESP32-S3-Zero as the controller for the OBD-II CAN carrier: research notes

Read on 2026-12-19. Everything below was opened and read today unless marked **memory**, **inference** or **NOT VERIFIED**.

Downloads are in `/private/tmp/claude-501/s/768166804681/scratchpad/s3zero-dl/` (scratch; a reboot may clear it).

## Sources

| Tag | Document | URL |
|---|---|---|
| WIKI | Waveshare wiki, ESP32-S3-Zero | https://www.waveshare.com/wiki/ESP32-S3-Zero |
| DOCS | Waveshare docs, ESP32-S3-Zero | https://docs.waveshare.com/ESP32-S3-Zero |
| SCH | Waveshare schematic PDF (1 page, viewed as rendered image and text layer) | https://files.waveshare.com/wiki/ESP32-S3-Zero/ESP32-S3-Zero-Sch.pdf |
| DIM-B | Waveshare 2D size drawing, bottom view | https://files.waveshare.com/wiki/ESP32-S3-Zero/ESP32-S3-Zero-2D-size.jpg |
| DIM-T | Waveshare product-page dimension image, top and bottom views | https://www.waveshare.com/img/devkit/ESP32-S3-Zero/ESP32-S3-Zero-details-size.jpg |
| PIN | Waveshare pinout image | https://www.waveshare.com/w/upload/8/87/ESP32-S3-Zero-details-inter.jpg |
| PHOTO-M | Waveshare photo of headered board | https://www.waveshare.com/img/devkit/ESP32-S3-Zero/ESP32-S3-Zero-M-details-pack.jpg |
| DS | Espressif ESP32-S3 Series Datasheet v2.2 | https://documentation.espressif.com/esp32-s3_datasheet_en.pdf |
| TRM | Espressif ESP32-S3 Technical Reference Manual v1.8 | https://documentation.espressif.com/esp32-s3_technical_reference_manual_en.pdf |
| ERR | Espressif ESP32-S3 Series SoC Errata v1.4 (2026-12-11) | https://docs.espressif.com/projects/esp-chip-errata/en/latest/esp32s3/esp-chip-errata-en-master-esp32s3.pdf |
| IDF-TWAI | ESP-IDF v6.1.1 (stable) TWAI docs | https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-reference/peripherals/twai.html |
| IDF-USJ | ESP-IDF v6.1.1 USB Serial/JTAG console guide | https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-guides/usb-serial-jtag-console.html |
| IDF-MIG | ESP-IDF migration guide 5.4 to 5.5, peripherals | https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/migration-guides/release-5.x/5.5/peripherals.html |
| TJA | NXP TJA1051 data sheet Rev. 9, 28 November 2017 | https://www.nxp.com/docs/en/data-sheet/TJA1051.pdf |
| ME | Microne ME6217 Series datasheet V02 (LCSC mirror, filed under the SOT-89 part C81592; it is the series datasheet and covers SOT23-5) | https://atta.szlcsc.com/upload/public/pdf/source/20170919/C81592_1505787400735977273.pdf |

IDF-TWAI, IDF-USJ and IDF-MIG were read through a page-summarising fetch tool, so their "quotes" are that tool's extraction, not my own reading of the raw page. Re-read the exact wording before relying on a word-for-word quote.

---

## Part 1: the board, mechanically

### Variants

- DOCS SKU table: 25081 ESP32-S3-Zero (without header), 25517 ESP32-S3-Zero-M (pre-soldered header), 33879 ESP32-S3-Zero-N8R8 (without header), 33549 ESP32-S3-Zero-N8R8-M (with header), 33356 Basic Kit.
- The N8R8 boards are a different chip/memory arrangement. The schematic I read (SCH) is for the ESP32-S3FH4R2 board only. **The N8R8 schematic was NOT VERIFIED**; do not assume its pins match.

### Dimensions (DIM-T top view and bottom view; DIM-B bottom view)

| Item | Value | Source |
|---|---|---|
| Outline | 18.00 x 23.50 mm, corner radius R1.00 | DIM-T top view, DIM-B |
| Pad pitch along the long edges | 2.54 mm | DIM-T, DIM-B |
| Pads per long edge | 9 | DIM-T, PIN, SCH (18-pin P15) |
| End row | None. No pads on either short edge | DIM-T, DIM-B, photos |
| First pad centre from the USB-end board edge | 1.59 mm | DIM-T top view |
| Last pad centre from the antenna-end edge | 1.59 mm (computed: 23.50 − 1.59 − 8 x 2.54 = 1.59) | inference from DIM-T |
| Through-hole centre from the long edge | 1.38 mm | DIM-T top view |
| Row-to-row spacing of the two through-hole rows | 15.24 mm (0.6 in); matches 18.00 − 2 x 1.38 | DIM-B |
| Castellations | Yes. Each long-edge position has a plated through-hole at 15.24 mm row spacing plus a half-hole on the board edge (edges 18.00 mm apart) | DIM-B, WIKI ("castellated holes"), photos |
| USB-C body, edge to connector side | 4.67 mm from the board's long edge (so the shell is about 18.00 − 2 x 4.67 = 8.66 mm wide, centred) | DIM-T; width is inference |
| Underside round pads | 8 pads, Ø1.43 mm, pitch 1.59 mm, in one column 3.63 mm from a long edge | DIM-B |
| Underside pad column, first pad (GP45) | 8.79 mm from the USB-end edge; last pad (GP17) 3.56 mm from the antenna-end edge (DIM-B); DIM-T gives the 45-to-17 span as 11.16 mm | DIM-B, DIM-T |
| Top-side round pads GP16, GP15, GP14 | Three SMD pads with no hole, top side, inboard of right-side pads 8/7, near the antenna end | PIN, DIM-T photo |

- Which long edge the underside column is nearest: in the bottom view it is 3.63 mm from the left edge. Seen from the top, that is the **right-hand side (the TX/RX/13…7 side)**. This is my reading of the mirrored view (inference); check against a real board.
- **NOT VERIFIED: through-hole drill diameter.** Waveshare gives no hole size. Photos show standard 2.54 mm header pins fitted.
- **NOT VERIFIED: PCB thickness.** Not on WIKI, DOCS or either drawing.
- **NOT VERIFIED: positions of the GP14/15/16 top pads.** No dimension given.
- **NOT VERIFIED: component heights and USB-C overhang.** No side view or height is published on the pages read. From DIM-T pixels the USB-C shell sticks out roughly 1.5 mm past the board's short edge (rough estimate). A STEP model exists (see Part 4) and would answer both; it was not opened.

### Header variant (PHOTO-M, viewed)

- Pins are fitted only in the 2 x 9 long-edge holes, pointing down from the underside, yellow plastic spacers.
- GP14/15/16 (top pads) and the 8 underside pads get **no pins**.
- With the header fitted the underside pads face the carrier and can only be reached by a wire.

### What is on each face

- Top (PIN, DIM-T, viewed): USB-C, BOOT ("B") and RESET ("R") buttons, WS2812 LED between them, ESP32-S3FH4R2, regulator (SOT23-5), crystal, passives, ceramic chip antenna.
- Underside (DIM-T bottom photo, viewed): no components. Only the 8 round pads, silkscreen and the USB-C shell tab slots.

### Antenna

- Type: "2.4G ceramic antenna" (WIKI, DOCS). Red chip part marked "C3" at the short edge opposite the USB-C, left of centre in the top view.
- Waveshare guidance, WIKI: "When using ESP32-S3-Zero with daughterboards, please avoid covering the ceramic antenna with PCB boards, metal, or plastic components."
- No keep-out dimensions are given. **NOT VERIFIED: any numeric keep-out.** Practical reading: let the antenna end overhang the carrier edge, or cut out / remove all copper under the last few mm.

### Pinout (PIN top view, cross-checked against SCH connector P15)

Top view, USB-C at the top.

| Position from USB end | Left edge | Right edge |
|---|---|---|
| 1 | 5V (SCH net VBUS, P15-18) | TX = GPIO43 through R6 499 Ω (P15-1) |
| 2 | GND (P15-17) | RX = GPIO44 (P15-2) |
| 3 | 3V3 "3V3(OUT)" (P15-16) | GPIO13 (P15-3) |
| 4 | GPIO1 | GPIO12 |
| 5 | GPIO2 | GPIO11 |
| 6 | GPIO3 | GPIO10 |
| 7 | GPIO4 | GPIO9 |
| 8 | GPIO5 | GPIO8 |
| 9 | GPIO6 | GPIO7 |

- Top-side SMD pads: GPIO16, GPIO15, GPIO14 (SCH single pads P16, P14, P12).
- Underside pads from the USB end: GPIO45, 42, 41, 40, 39, 38, 18, 17 (SCH P2, P3, P4, P5, P6, P7, P18, P17).
- Conflicts between PIN and SCH: **none found**. Two things the pinout image does not show:
  - the TX pad is not GPIO43 directly; SCH puts R6 = 499 Ω in series;
  - the "5V" pad is the USB VBUS net itself.

---

## Part 2: the board, electrically (SCH)

### 5V pad and USB VBUS

- SCH: USB-C VBUS pins (A4/B9, A9/B4), C1 2.2 µF, P15 pin 18 ("5V" pad), regulator U3 VIN and EN, C8 0.1 µF and C9 10 µF are all one net, "VBUS". **There is no diode, fuse or switch.**
- So 5 V fed into the 5V pad appears directly on the USB-C VBUS pins. With a laptop plugged in, the two 5 V sources are shorted together: current flows into or out of the laptop port depending on which is higher.
- The carrier must add the isolation. Options:
  - A series Schottky from the carrier's 5 V rail to the 5V pad. This stops the laptop back-powering the carrier's buck output and the transceiver. It does **not** stop the carrier pushing current into the laptop if the carrier's rail is the higher one; the laptop port is still directly on that node.
  - To block both directions, the carrier needs an ideal-diode / power-mux IC, or the simpler rule "the carrier 5 V is set below USB 5 V after the diode drop, and a diode blocks reverse flow". A single diode cannot do both, because the board has no diode on its USB side.
- Waveshare, WIKI: "Input 3.7V~6V for the castellated hole with 5V silkscreen when connecting the external power."
- CC1 and CC2 each have 5.1 kΩ to GND (R4, R5), so the board is a USB-C sink.

### 3.3 V regulator

- Part: ME6217C33M5G (SCH U3; WIKI: "Low dropout linear regulator with a maximum output current of 800mA").
- From ME (series datasheet V02):
  - Absolute maximum input voltage 7.0 V; operating input 2.0 to 6.5 V.
  - Maximum output current 800 mA typ, condition "VIN≥ VOUT (T) +1.0V", with note 4: "Due to restrictions on the package power dissipation, this value may not be satisfied."
  - Dropout at IOUT = 300 mA, for 3.0 V ≤ VOUT ≤ 5.5 V: typ 100 mV, max 180 mV.
  - **NOT VERIFIED: dropout at 500 mA** (table only gives 300 mA).
  - Short-circuit current 350 mA typ. Thermal shutdown 160 °C. Quiescent 100 µA typ.
  - **NOT VERIFIED: SOT23-5 power dissipation rating** (the extracted table shows 1000 mW against SOT-89-5 only).
- Adequacy: DS Table 5-7 gives Wi-Fi TX peaks of 340 mA (802.11b, 21 dBm), 291 mA (11g), 283 to 286 mA (11n); RX 88 to 91 mA. DS Table 5-2 note 4: "If you use a single power supply, the recommended output current is 500 mA or more." An 800 mA part meets that.
- With a 4.6 to 4.7 V input the regulator has about 1.3 V of headroom, above the 1.0 V the 800 mA figure assumes. Heat at a 340 mA peak is about 1.35 V x 0.34 A ≈ 0.46 W, and much less on average (inference).
- Carrier draw from the 3V3 pad: Waveshare states no limit (**NOT VERIFIED**). TJA1051 VIO takes 80 µA typ / 250 µA max recessive and 350 µA typ / 500 µA max dominant (TJA Table 7), plus a few pull-ups. Under 2 mA total is negligible.

### LED, buttons, internal pins

- RGB LED: WS2812B-0807 (U1), DIN from GPIO21 through R1 1 kΩ (SCH; WIKI: "uses GPIO21 to connect with WS2812 RGB LED"). GPIO21 is not brought out.
- BOOT button K2: GPIO0 to GND, with R3 10 kΩ pull-up to 3V3. GPIO0 is not brought out.
- RESET button K1: CHIP_PU ("RESET" net) to GND, R2 10 kΩ pull-up. SCH shows **no capacitor on CHIP_PU**. RESET is not brought out to a pad.
- USB: GPIO19 = D−, GPIO20 = D+, each through 22 Ω (R7, R8) to the USB-C.
- Flash and PSRAM are inside the ESP32-S3FH4R2 package on the SPI pins (SPICS0, SPICS1, SPICLK, SPID, SPIQ, SPIWP, SPIHD; DS Table 2-14, Quad SPI columns, chip pins 28 to 35). None of these reach a pad. DS: "Do not use the pins connected to in-package flash/PSRAM for any other purposes."
- GPIO33 to 37, GPIO46: no-connect on SCH. WIKI: "Pins GPIO33 ~ GPIO37 are not led out and reserved for Octal PSRAM." GPIO47, GPIO48 carry net labels but go nowhere.
- Brought out: GPIO1 to 13, 43 (via 499 Ω), 44 on the edges; GPIO14, 15, 16 on top pads; GPIO17, 18, 38, 39, 40, 41, 42, 45 on underside pads. That is 24 GPIOs, matching WIKI's "24 × GPIO".

### Board current with Wi-Fi

- Waveshare states no board-level figure (**NOT VERIFIED**). Chip figures are in DS Table 5-7 (above) and Table 5-9 (modem-sleep, 13 to 36 mA typical ranges depending on clock and load).

---

## Part 3: ESP32-S3 chip facts for choosing CAN pins

### Strapping pins (DS section 3, Table 3-1, 3-3, 3-4)

| Pin | Default | Meaning | On this board |
|---|---|---|---|
| GPIO0 | Weak pull-up, 1 | Boot mode: 1 = SPI boot; 0 with GPIO46 = 0 = joint download boot | BOOT button, 10 kΩ pull-up, not brought out |
| GPIO46 | Weak pull-down, 0 | Boot mode and ROM message printing | Not connected |
| GPIO45 | Weak pull-down, 0 | VDD_SPI voltage: 0 = 3.3 V, 1 = 1.8 V (when EFUSE_VDD_SPI_FORCE = 0) | Underside pad |
| GPIO3 | Floating | JTAG signal source. DS 3.4: "does not have any internal pull resistors and the strapping value must be controlled by the external circuit that cannot be in a high impedance state." | Left edge pad "3" |

- Strap hold time after CHIP_PU goes high: 3 ms min (DS Table 3-2).
- A pull-up on GPIO45 would select 1.8 V for a 3.3 V flash chip. Never put a pull-up on GPIO45.

### Reset state of every brought-out GPIO (DS Table 2-1, page image viewed) and power-up glitch (DS Table 2-2)

Abbreviations as in DS: IE = input enabled, WPU / WPD = weak pull-up / pull-down (45 kΩ typ, DS Table 5-4). Blank = input disabled, high impedance.

| GPIO | Pad | At reset | After reset | Power-up glitch (Table 2-2) | Other |
|---|---|---|---|---|---|
| 1, 2 | left | IE | IE | Low-level, 60 µs | |
| 3 | left | IE | IE | Low-level, 60 µs | Strapping, floating |
| 4, 5, 6 | left | blank | blank | Low-level, 60 µs | |
| 7, 8 | right | blank | blank | Low-level, 60 µs | |
| 9, 10, 11, 12, 13 | right | blank | IE | Low-level, 60 µs | |
| 14 | top pad | blank | IE | Low-level, 60 µs | |
| 15, 16 (XTAL_32K_P/N) | top pads | blank | blank | Low-level, 60 µs | |
| 17 | underside | blank | IE | Low-level, 60 µs | |
| 18 | underside | blank | IE | Low-level and high-level, 60 µs each | |
| 38 | underside | blank | IE | none listed | |
| 39 (MTCK) | underside | blank | IE, plus WPU when EFUSE_DIS_PAD_JTAG = 0 (note 7) | none listed | JTAG |
| 40 (MTDO), 41 (MTDI), 42 (MTMS) | underside | blank | IE | none listed | JTAG |
| 43 (U0TXD) | right "TX", via 499 Ω | WPU, IE | WPU, IE | none listed | ROM boot messages come out here |
| 44 (U0RXD) | right "RX" | WPU, IE | WPU, IE | none listed | |
| 45 | underside | WPD, IE | WPD, IE | none listed | Strapping |

- DS definition: "Low-level glitch: the pin is at a low level output status during the time period."
- **Every GPIO on the two header rows except TX (43) and RX (44) drives low for about 60 µs at chip power-up.** 60 µs is 30 bit times at 500 kbit/s. On a CAN TX line with the transceiver in Normal mode this is a dominant burst that other nodes will flag as an error. A 10 kΩ pull-up cannot stop it because the pin is actively driving.
- The glitch table is for "chip power-up". Whether it repeats on a CHIP_PU reset or a USB-initiated reset is **NOT VERIFIED**.
- ROM messages: DS 3.3, default print target is "UART0 and USB Serial/JTAG controller". So GPIO43 toggles at every boot unless eFuses are burned.
- Deep sleep: DS Table 5-10 says of light sleep "all GPIOs are high-impedance"; DS 2.3.2 says the IO MUX does not work in deep sleep and RTC IO takes over (GPIO0 to 21 are RTC-capable). The exact pad state of each pin in deep sleep without a hold was **NOT VERIFIED**; an external pull-up is what defines the level.
- Behaviour of user pins during ROM download mode (flashing over USB): no table for USB-Serial-JTAG download was found. TRM has "Table 33.4-2 IO Pad Status After Chip Initialization in the USB-OTG Download Mode", which I did not read. **NOT VERIFIED.**

### Recommendation

The header rows offer no pin that is both glitch-free and silent at boot for CAN TX. The fix that does not depend on the TX pin is to hold the transceiver in Silent mode by hardware until firmware is ready.

- **TJA1051 S pin: external pull-up (10 kΩ) to 3V3, driven by GPIO44 (pad "RX").** S HIGH = Silent, transmitter disabled (TJA 7.1.2). GPIO44 has no power-up glitch listed and sits at WPU/IE through reset, so S stays high through power-up, reset, boot and flashing. Firmware pulls it low only once TWAI is running. Note TJA 7.2.2: S has an internal pull-**down**, so a floating S means Normal mode; the external pull-up is required.
- **CAN TX: GPIO5 (left pad 8), with 10 kΩ pull-up to 3V3.** Blank at and after reset (high-Z), not a strap, no boot function. Its 60 µs power-up low is harmless while S is high.
- **CAN RX: GPIO6 (left pad 9).** Adjacent, same properties. RX is an input so the glitch only matters as brief contention with the transceiver's RXD output (60 µs, both 3.3 V logic).
- GPIO4, 7 and 8 are equivalent alternatives (blank/blank).
- If no S control is wanted, the only glitch-free, non-strap, non-UART pin is GPIO38, and it is an underside pad that needs a wire on the headered board.

Pins to avoid for CAN TX:

| Pin | Reason |
|---|---|
| GPIO43 (TX pad) | ROM prints boot messages on UART0; 499 Ω in series |
| GPIO3 | Strapping pin with no internal pull; a pull-up changes the JTAG-source strap value |
| GPIO45 | Strapping pin; pulled high selects 1.8 V VDD_SPI |
| GPIO0, 46 | Boot straps; not available anyway |
| GPIO19, 20 | USB D−/D+ |
| GPIO21 | WS2812 LED |
| GPIO39 to 42 | JTAG pins; underside pads only |
| GPIO18 | Has a high-level and a low-level glitch; underside pad |
| GPIO15, 16 | 32 kHz crystal pins, glitch, top pads without pins |
| GPIO1, 2, 9 to 14, 17 | Usable, but no better than 4 to 8 and input-enabled after reset |

### TWAI

- DS 4.2.1.6: "Compatible with ISO 11898-1 protocol (CAN Specification 2.0)"; "Standard frame format (11-bit ID) and extended frame format (29-bit ID)"; "Bit rates from 1 Kbit/s to 1 Mbit/s"; modes "Normal", "Listen Only", "Self-Test (no acknowledgment required)"; "64-byte receive FIFO". Classic CAN only; no CAN FD.
- Listen-only, TRM 31.5.1.2: "The TWAI controller will be able to receive messages, but will remain completely passive on the TWAI bus. Thus, the TWAI controller will not be able to transmit any messages, acknowledgments, or error signals. The error counters will remain frozen. This mode is useful for TWAI bus monitoring."
- Listen-only, TRM register TWAI_LISTEN_ONLY_MODE: "In this mode the nodes will only receive messages from the bus, without generating the acknowledge signal nor updating the RX error counter."
- Self-test, TRM 31.5.1.2: "the TWAI controller will consider the transmission of a data or RTR frame successful and do not generate ACK error even if it was not acknowledged." This is the mode for a single-node bench test, usually with the self-reception request.
- Bus-off, TRM 31.5.7.3: enters Bus-Off "when the TEC value exceeds 255"; it then sets REC to 0, TEC to 127, sets TWAI_BUS_OFF_ST and enters Reset Mode. Recovery "requires the TWAI controller to observe 128 occurrences of 11 consecutive recessive bits on the bus", started by clearing TWAI_RESET_MODE. It is not automatic; firmware must start it.
- After leaving Reset Mode the controller waits for 11 consecutive recessive bits before joining the bus (TRM 31.5.1.2).
- Pin routing: TWAI has no fixed IO MUX pins; DS 2.3.5 says such peripherals "can be assigned to any GPIO pins" via the GPIO matrix. IDF-TWAI sets pins with `io_cfg.tx` / `io_cfg.rx`.
- Errata: ERR v1.4 lists CACHE-126, RTC-126, ANALOG-160, LCD-239, USBOTG-4289, RMT-176, RMT-897, TOUCH-100, ADC-183. **No TWAI erratum.** (The listen-only erratum I remember is for the original ESP32, not the S3: memory.)
- ESP-IDF API (IDF-TWAI, v6.1.1): current driver is component `esp_driver_twai`, headers `esp_twai.h` and `esp_twai_onchip.h`, created with `twai_new_node_onchip()`. Flags `enable_listen_only` ("the node only receives and does not transmit any dominant bits, including ACK and error frames"), `enable_self_test` (no ACK check), `enable_loopback`. RX is by `on_rx_done` callback calling `twai_node_receive_from_isr()`; the new driver has no built-in RX queue, so the application supplies its own. `tx_queue_depth` sets the TX queue. Bus-off recovery is `twai_node_recover()`. 500 kbit/s example timing for an 80 MHz source: brp 8, prop_seg 10, tseg_1 4, tseg_2 5, sjw 3 (75 % sample point).
- Legacy driver `driver/twai.h` (IDF-MIG): "Although we recommend using the new TWAI driver APIs, the legacy driver is still available"; it gets no new features; "The new and legacy drivers are not compatible and must not be used together." The new driver first appears in the 5.4-to-5.5 migration guide, so it arrived in **ESP-IDF v5.5** (inference from which guide it is in; the page does not state a version outright).

### Native USB

- TRM chapter 33: the USB Serial/JTAG controller is a "Fixed function device, hardwired for CDC-ACM"; "only supports Full-speed (12 Mbps)"; bulk endpoints "can handle 64-byte packets at a time, allowing for high throughput". 30 kB/s is far inside full-speed bulk capacity (inference; no throughput figure is quoted by Espressif).
- Reset and flashing, TRM 33.3.2 Table 33.3-2: RTS=1/DTR=0 resets the chip; DTR sets or clears the download-mode flag. So the laptop can reset and flash through the same port with no button, as long as firmware has not broken the USB pins.
- IDF-USJ limitations: if the application reconfigures the USB pins or the controller is disabled, "the device disappears from the system" and recovery needs GPIO0 low plus reset; in deep sleep the device disappears; in light sleep it stops answering the host. When the host is not reading and the buffer fills, the chip "does a one-time wait of 50 ms".
- Whether the serial port drops and re-enumerates during a chip reset: **NOT VERIFIED** (IDF-USJ does not say).
- USB serial and Wi-Fi at the same time: nothing in the pages read forbids it and they are separate peripherals (inference). **NOT VERIFIED** from a primary statement.
- USB-Serial-JTAG vs TinyUSB CDC: the chip has one internal PHY shared by the USB Serial/JTAG controller and USB-OTG (TRM 33.4.1). USB Serial/JTAG needs no USB stack and keeps reset/flash-over-USB working; TinyUSB CDC runs on USB-OTG and takes the PHY away from USB Serial/JTAG (the second half is memory). ERR USBOTG-4289: USB-OTG download is unavailable on chips before date code 2219; USB-Serial-JTAG download is the stated workaround.

### GPIO voltage limits

- DS Table 5-1: "Input power pins — Allowed input voltage –0.3 [to] 3.6 V". DS Table 5-4: VIH max = "VDD + 0.3 V". The datasheet has no 5 V-tolerant statement, so the pins are **not 5 V tolerant**: the limit is VDD + 0.3 V, about 3.6 V.
- DS gives no separate absolute-maximum row for IO pin voltage (only power pins and cumulative IO current 1500 mA).

### TJA1051T/3 (TJA Rev. 9)

- RXD referenced to VIO: 7.3: "Pin VIO on the TJA1051T/3 and TJA1051TK/3 should be connected to the microcontroller supply voltage... This will adjust the signal levels of pins TXD, RXD and S to the I/O levels of the microcontroller." RXD IOH is specified at "VRXD = VIO − 0.4 V". So RXD swings to 3.3 V and is safe for the ESP32-S3.
- TXD pull-up: 7.2.2: "Pin TXD has an internal pull-up to VIO and pins S and EN (TJA1051T/E) have internal pull-downs to GND."
- TXD dominant time-out tto(dom)TXD: min 0.3 ms, typ 1 ms, max 5 ms (Table 8). A 60 µs glitch is well under the minimum, so the time-out does **not** suppress it.
- S and TXD thresholds (Table 7): VIH min 0.7 x VIO, VIL max 0.3 x VIO. At VIO = 3.3 V: 2.31 V and 0.99 V. S pull-down current 1 to 10 µA at VS = VIO.
- VCC: 4.5 to 5.5 V. VIO: 2.8 to 5.5 V. Limiting value on any non-bus pin: −0.3 to +7 V.
- Undervoltage, 7.2.3: "Should VCC or VIO drop below their respective undervoltage detection levels... the transceiver will switch off and disengage from the bus (zero load) until VCC and VIO have recovered." Vuvd(VCC) 3.5 to 4.5 V; Vuvd(VIO) 1.3 / 2.0 / 2.7 V. This covers VCC absent with VIO present and the reverse: both give a disengaged, zero-load transceiver.
- **A 5 V rail at 4.6 to 4.7 V is only 0.1 to 0.2 V above the 4.5 V minimum, and the undervoltage threshold can be as high as 4.5 V.** Any further sag (buck tolerance, diode drop rising with current at 50 to 70 mA dominant, cold) can put the part out of spec or into undervoltage shut-off. Feed the transceiver VCC from the buck output **before** the series Schottky, and put the Schottky only in the branch to the ESP32 board's 5V pad.

---

## Part 4: India availability and CAD libraries

Gathered by a delegated search agent on 2026-12-19; I did not re-open these pages myself.

### Price and stock

| Seller | Variant | Price (INR) | Stock |
|---|---|---|---|
| Hubtronics, https://hubtronics.in/electronics/development-boards/microcontroller-development-boards/esp32-s3-zero | No header, SKU 25081 | 575.00 incl. GST | 31 in stock |
| Hubtronics, https://hubtronics.in/esp32-s3-zero-m | Header (-M), SKU 25517 | 620.00 incl. GST | 0, notify |
| Hubtronics, https://hubtronics.in/esp32-s3-zero-n8r8 | N8R8, no header | 749.00 incl. GST | 33 in stock |
| Hubtronics, https://hubtronics.in/development-boards/microcontroller-development-boards/esp32-s3-zero-n8r8-m | N8R8 with header | 769.00 incl. GST | 0 |
| Robocraze, https://robocraze.com/products/waveshare-esp32-s3-zero-development-board-240mhz | Header status not shown | 558 incl. GST | Sold out |

- **NOT VERIFIED** (pages refused; search snippets only): Robu.in about ₹649 to ₹651 incl. GST, header status unknown; Zbotic ₹499 + GST to ₹881 (conflicting); Amazon.in ₹2,127 to ₹4,148 (import sellers).
- Not stocked as far as could be seen: Thingbits, Evelta, Silverline. Fabtolab, ElectronicsComp, Sharvi: no search hits, sites not opened.
- Waveshare list price: $5.49 without header, $6.49 with header.

### CAD

- Waveshare publishes a STEP model: https://files.waveshare.com/wiki/ESP32-S3-Zero/ESP32-S3-Zero_v2-138eb3753cf14afa3252058c380ca416.stp (not opened). No Waveshare KiCad or DXF files.
- No footprint in the official KiCad libraries (MCU_Module.pretty listing could not be checked).
- SnapMagic part page exists per search snippet; page refused. **NOT VERIFIED.**
- GitHub KiCad footprints (raw `.kicad_mod` parsed by the agent; all 9 pads per side at 2.54 mm):
  - https://github.com/jtomka/kicad-esp32-s3-zero : through-hole, rows 15.24 mm, first pad 1.59 mm from the end, drill 0.762 mm (too small for a header pin; open to about 1.0 mm). No licence.
  - https://github.com/trailcurrentoss/TrailCurrentKiCADLibraries : `ESP32-S3-Zero_TH` (rows 15.24 mm, drill 1.0 mm) and `ESP32-S3-Zero_SMD` (castellated, pads at ±9.0 mm); MIT. The only one that models the 8 underside pads (at 1.59 mm pitch); their position was not checked against DIM-B.
  - https://github.com/caccia78/PlancH , https://github.com/formix/formix-kicad-libraries : castellated only.
  - https://github.com/KaiPereira/Hackclub-KiCad-Libraries , https://github.com/greghulette/KiCad-Files-Public : through-hole, rows 15.24 mm, drill 1.0 mm.
- No footprint includes the GP14/15/16 top pads.
- Treat any of these as a starting point and re-check every pad against DIM-T / DIM-B before ordering.

---

## Things that make this board an awkward fit

1. No diode between USB VBUS and the 5V pad; the carrier has to handle the two-source case.
2. Every header GPIO except TX/RX drives low for 60 µs at power-up; needs the S-pin hold described above.
3. Glitch-free spare pins (GPIO38 to 42) are underside pads with no header pins.
4. RESET is not on a pad, and CHIP_PU has no capacitor on the schematic.
5. Antenna is on the board end opposite USB with no numeric keep-out; the carrier layout must leave that end clear, inside an OBD housing near car metalwork.
6. Hole size, PCB thickness and component heights are unpublished; measure a real board (or open the STEP) before fixing the footprint.
7. The headered variant is out of stock at the one verified Indian seller; the bare board is in stock and the user can solder headers.

## All NOT VERIFIED items in one list

- Through-hole drill diameter; PCB thickness; component heights; USB-C overhang (rough pixel estimate about 1.5 mm); positions of GP14/15/16 pads; numeric antenna keep-out.
- Which long edge the underside pad column is nearest (my reading: the TX/RX side).
- N8R8 variant schematic and pinout.
- ME6217 dropout at 500 mA; SOT23-5 dissipation rating; Waveshare's limit on 3V3-pad current; board-level current.
- Whether the 60 µs glitch also occurs on resets other than power-up.
- Pin states during USB download mode and in deep sleep.
- Whether the USB serial port re-enumerates on reset; a primary statement that USB serial and Wi-Fi coexist.
- ESP-IDF version that introduced `esp_driver_twai` (v5.5 is inferred); exact wording of ESP-IDF quotes (read via a summarising tool).
- India prices at Robu, Zbotic, Amazon; SnapMagic part; all GitHub footprint geometry (agent-parsed, not checked by me); STEP file contents.
