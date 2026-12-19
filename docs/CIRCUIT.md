# Circuit: RP2350 USB CAN adapter

Decided in [D10](DECISIONS.md) and [D12](DECISIONS.md). Drawn 2026-12-11. Not yet built or tested.

The earlier car-powered ESP32-S3 design is shelved in [CIRCUIT-esp32.md](CIRCUIT-esp32.md).

## Schematic

![Schematic](circuit.svg)

## Perfboard layout (the build, D20)

Drawn 2026-12-18. 8 × 14 holes of separate-pad perfboard, about 20 × 36 mm. Rows count from the USB end, columns from the left with the screen facing up.

![Perfboard layout](perfboard.png)

- **RP2350 board:** two 9-way female sockets in columns 1 and 8, rows 1–9, so it stays removable. Column 8 carries 5V, GND, 3V3, GP0, GP1 from row 1 down.
- **Transceiver:** its 4-pin header, 2-pin header and screw terminal are removed. It lies flat, chip up, between the sockets and under the RP2350 board. Its four pads sit in row 3, columns 3–6, in the order TX, RX, GND, 3.3V.
- **R3 (10 kΩ):** lies across the module's pin row. Its two legs pass through the module's TX and 3.3V holes into the perfboard, so they are the pins for those two pads. GND and RX use offcut legs.
- **Solder side:** four runs, none crossing. 3.3V along row 3 (columns 6–8); GND from row 3 column 5 up to row 2, then along row 2 (columns 4–8); RX from row 3 column 4 down to row 4, then along row 4 to column 8; TX down column 3 to row 5, then along row 5 to column 8.
- **Wires from the clone:** CAN-H and CAN-L solder straight into the module's CANH and CANL holes. Ground goes into row 2, column 4.

Not yet checked on the real parts: that the sockets are 8 holes apart (7 pitches, inferred from the 20.32 mm board width), that the module is narrower than the 15 mm gap between the sockets, and which side CANH is on (go by the printing on the module). The module in the listing photos also has a jumper on its 2-pin header whose purpose is unknown; it comes off with the header, and build check 1 below covers the termination either way.

### As built (photos, 2026-12-18)

The user soldered the board. From two photos, it follows the layout with these differences:

- **R3** stands outside the right-hand socket in column 9, between row 3 (3.3V) and row 5 (TX); the 3.3V and TX runs are extended one pad to reach it. It does not sit across the module's pins.
- **The perfboard is larger** than 8 × 14; the spare area is unused.
- **CANH is on the left and CANL on the right** on this module (seen from the parts side, USB end up), the opposite of the drawing.
- **The module** is the variant printed "CAN TX, CAN RX, GND, 3.3V". It has one resistor fitted and two empty resistor footprints.
- **The GND run** stops at column 5; the ground-wire hole at row 2, column 4 is not made yet.

The user then checked it with a meter and reported no shorts, including 5V to GND, which had looked doubtful in the photo. The board has been powered and flashed. Build check 2 (GP1 near 3.3 V in the bootloader) has not been done yet.

- **2026-12-19:** the module's 10 kΩ Rs resistor is bridged with solder, so Rs is tied straight to ground (full-speed mode). Chip orientation on this module, pads at the top: pin 1 (D) is the bottom-right leg; Rs (pin 8) is the bottom-left leg.

## Rebuild around the Waveshare module (D26)

Drawn 2026-12-19. Not built; the module is ordered, not delivered. This is a new board; the 2026-12-18 board above stays as it is.

![Waveshare module layout](perfboard-waveshare.png)

![3D view](perfboard-waveshare-3d.png)

8 × 14 holes of perfboard, about 20 × 36 mm, no wider than the RP2350 board. Rows count from the USB end and columns from the left with the screen up, as above. The Waveshare SN65HVD230 CAN Board keeps its right-angle 4-pin header and stands upright in a 4-way female socket, J2, past the end of the RP2350.

- **RP2350 sockets:** columns 1 and 8, rows 1–9, as before. The RP2350 board overhangs the perfboard by about 11 mm at the USB end and reaches to between rows 10 and 11 at the other end (from its KiCad footprint: outline 36.37 mm, first pin 11.31 mm from the USB edge).
- **J2:** row 13, columns 3–6. From column 3: 3.3V, GND, CAN RX, CAN TX. The chip side and screw terminal then face the row-14 edge, away from the RP2350.
- **Solder runs, none crossing, no wire links:**
  - GND: row 2 from column 8 to column 2, down column 2 to row 14, along row 14 to column 4, up to J2.
  - 3.3V: row 3 from column 8 to column 3, down column 3 to J2.
  - RX: row 4 from column 8 to column 5, down column 5 to J2.
  - TX: row 5 from column 8 to column 6, down column 6 to J2.
- **R3 (10 kΩ):** lies flat in row 10, from column 3 (3.3V) to column 6 (TX).
- **OBD wires, all three in row 14:** ground at column 5 (bridged to the ground run at column 4), CAN-H at column 7, CAN-L at column 8. The cable leaves from this one edge; tie it through the spare holes in column 1.
- **Links to the module:** row 13, columns 7 and 8, each bridged to the pad below it in row 14. Two short insulated wires, twisted together, rise from these to the module's screw terminal, which takes wires from above. Follow the terminal's printing for CAN-H and CAN-L. The module still unplugs: loosen the two screws.
- **120 Ω resistor:** Waveshare's schematic shows one soldered across CAN-H and CAN-L. Remove it, then repeat build check 1.
- **Firmware:** unchanged. GP0 receives, GP1 transmits.

Why this shape: the module's pins run 3.3V, GND, RX, TX, while the RP2350's run GND, 3V3, GP0, GP1. The ground run going round the outside is what avoids a crossing. A flat-lying module was considered and dropped: its right-angle pins sit level with the top of its own board, so it cannot lie on the perfboard and plug into a socket without bending the pins.

Not verified: the module's size (about 27 × 11 mm plus pins, estimated from Waveshare's photo, so about 38 mm tall when upright, a little more with the links looped over the top) and its pin order on the delivered unit.

## Breadboard layout (superseded by the perfboard build)

Drawn 2026-12-18 for the clone-tap build: the clone stays plugged into the car and asks, and three wires from its OBD pins feed the breadboard. Pin positions on the two boards are illustrative; match each wire by the label printed on the board.

![Breadboard wiring](breadboard.png)

## Parts

| Ref | Part | Notes |
|---|---|---|
| U1 | Waveshare RP2350-LCD-1.47 | Already owned. Powered and connected through its USB port |
| U2 | SN65HVD230 module (CJMCU-230 or Waveshare) | Buy a spare: fake chips are common on CJMCU boards |
| R3 | 4.7 kΩ resistor (10 kΩ also works) | Pull-up on the transmit line. Required, see below |
| J1 | OBD-II male plug with wires, or an extension cable to cut | Never cut the car's loom |

## Connections

Seven wires and one resistor.

| From | To | Purpose |
|---|---|---|
| OBD pin 6 | U2 CANH | CAN high |
| OBD pin 14 | U2 CANL | CAN low |
| OBD pin 5 | U1 GND | Shared ground with the car |
| U1 GND | U2 GND | Ground for the transceiver |
| U1 3V3 | U2 3V3 | 3.3 V supply for the transceiver |
| U2 CRX | U1 GP0 | Receive |
| U2 CTX | U1 GP1 | Transmit |
| R3 | Between U2 CTX and 3V3 | Holds the transmit line idle |

OBD pin 16 (+12 V) is not connected to anything.

## Do not skip

- **R3, the pull-up on the transmit line.** After reset and in the bootloader (BOOT button held, or while flashing), the RP2350 puts a weak pull-down on GP1. Without R3 that can pull CTX low, and a low CTX makes the transceiver hold the car's bus dominant, which blocks all traffic. R3 overrides the pull-down. The SN65HVD230 has no time-out that would release the bus by itself.
- **Remove the 120 Ω resistor on U2** (marked "121"). The car's bus already has its two termination resistors; a third loads the bus.
- **The ground wire to OBD pin 5.** A phone or laptop on battery shares no reference with the car without it.
- **Use a proper OBD plug.** Loose wires in the car's socket can touch pin 16, which is live 12 V.

## How listen-only is enforced

The transmit line is wired, so staying silent is the firmware's job (D12):

1. GP1 is driven high as the first thing the firmware does, and stays a plain output.
2. The CAN driver is started with no transmit pin, so it neither transmits nor acknowledges.
3. Transmit commands from the host are refused until the host opens the adapter with `O` (D22). From then until `L`, `C`, USB loss or a fault, the driver has the pin and sends only guarded read requests and their flow control.

Before the firmware runs, R3 keeps the line idle.

An optional extra: a jumper in the CTX–GP1 wire gives a physical off switch for transmit. It is not in the design; add it if you want one.

## Pin choice

- **GP0 is CAN RX and GP1 is CAN TX.** They sit next to each other on the header and are clear of the LCD, which uses GP16–GP21.
- **How sure this is:** confirmed on 2026-12-18 against Waveshare's own pin diagram for the RP2350-LCD-1.47-A (the USB-C version). Seen from the component side with USB at the top, the left row is 5V, GND, 3V3, GP0, GP1, GP2, GP3, GP4, GP5 and the right row is GP28, GP29, GP27, GP26, GP25, GP9, GP8, GP7, GP6. The LCD pins still come from two community projects.
- **Check before soldering:** confirm the header pins are labelled GP0 and GP1 on your board. If they are taken, any two free pins in GP0–GP31 work; set them with `-DCAN_RX_GPIO=<n>` and `-DCAN_TX_GPIO=<n>`.

## Build order and checks

1. **Transceiver.** With the headers off and nothing connected, measure CANH to CANL. Tens of kΩ or more is right. About 120 Ω means the termination resistor (marked "121") is in circuit and must be removed. Near 0 Ω means a short.
2. **Pull-up, before connecting to the car.** Power the board from USB while holding BOOT, so it sits in the bootloader. Measure U2 CTX to ground: it must read close to 3.3 V. Then let the firmware boot and check it is still close to 3.3 V.
3. **Car, ignition off.** Measure across OBD pins 6 and 14: about 60 Ω means a terminated CAN bus is there.
4. **Car, ignition on.** The screen should show LISTENING, and frames should arrive over USB (0x316, 0x329 and others, see D7).
5. **Before any firmware that transmits goes on the car:** bench-test it against a second CAN node.
