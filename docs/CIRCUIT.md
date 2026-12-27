# Circuit: RP2350 USB CAN adapter

Decided in [D10](DECISIONS.md) and [D12](DECISIONS.md). Drawn 2026-12-11. Built on the Waveshare RP2350-LCD-1.47 with the Waveshare CAN board, and it has asked the car: the first scan, 2026-12-22, with firmware `V1014`, found four modules.

The earlier car-powered ESP32-S3 design is shelved in [CIRCUIT-esp32.md](CIRCUIT-esp32.md).

## As wired today (2026-12-27)

From the user's answers on 2026-12-22 and 2026-12-27, and the TIMELINE. **The schematic and the dot-board layout (D44) are the ones to build from**; the other layouts are kept for the record.
- Board: Waveshare RP2350-LCD-1.47, GP0 = CAN RX, GP1 = CAN TX (D10).
- Transceiver: the Waveshare SN65HVD230 CAN board (D26), used as shipped apart from its headers (four straight pins pointing down; the 2-pin header and screw terminal removed). Its own Rs arrangement is unchanged. The first module, whose driver never drove, is retired (D22).
- Its 120 Ω end resistor (R2) is **removed**, so the car's own two ends terminate the bus.
- It sits on the D44 dot board below, with the OBD extender's ribbon soldered in (D50). R3 is 10 kΩ (the user, 2026-12-27).

## Schematic

![Schematic](circuit.svg)

## Perfboard layout (the first build, D20; replaced by D44)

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

## Rebuild on double-sided dot board, module underneath (D44)

Drawn 2026-12-21, chosen by the user the same day. **Built, and the adapter used in the car** (the user, 2026-12-27). This replaces the upright-module plan below (D26). The 2026-12-18 board stays as it is.

![Dot-board layout, module underneath](dotboard-waveshare.png)

**What changed since D26:** the Waveshare SN65HVD230 CAN Board arrived. The user desoldered its right-angle header, its 2-pin CAN header and its screw terminal, and fitted 4 straight pins pointing down from its underside. Seated on those pins, the module stands too tall to fit under the RP2350. The board is double-sided with plated-through holes and separate pads, so the module hangs on the underside instead.

**Board:** 9 × 14 holes of double-sided, plated-through dot board, about 23 × 36 mm. Rows count from the USB end. Columns count from the left as seen from the top (screen up). Below, "c4 r12" means column 4, row 12.

- **RP2350:** on top, in two 9-way female sockets in columns 1 and 8, rows 1–9, as before. Column 8 carries 5V, GND, 3V3, GP0, GP1 from row 1 down.
- **CAN board:** on the underside, chip facing down (away from the board), its long side along the board. Its 4 pins come up through row 5, columns 3–6, and are soldered on top. Turned over like this, they read from the left, seen from the top: **3.3V, GND, RX, TX**. The user read the order on the delivered unit on 2026-12-21: chip facing you with the pins at the top, it is TX, RX, GND, 3.3V from the left, with CAN-H on the right.
- **Two legs** (header offcuts or stiff tinned wire) go through the CAN board's CAN-H and CAN-L holes into c4 r12 (CAN-H) and c5 r12 (CAN-L), soldered at both ends. They carry the bus to the board and hold up the module's far end.
- **R3 (10 kΩ):** stands on top outside the right-hand socket, from c9 r3 (3.3 V) to c9 r5 (TX), as on the 2026-12-18 board.
- **OBD ribbon (D50):** the user cut one end off an OBD-II extender, leaving an 8-wire flat ribbon. Counting from the left, wire 2 is ground, wire 3 CAN-H and wire 6 CAN-L (the user's reading, 2026-12-21). The ribbon lies flat on top, comes in over the far end, and its 8 wires go into 8 adjacent holes of row 10, under the end of the RP2350: wire 1 in c1, wire 2 in c2 and so on to wire 8 in c8. Wire 2 lands on the ground run. Wire 3 (c3 r10) and wire 6 (c6 r10) each reach their leg in row 12 through one straight step and one diagonal. Wires 1, 4, 5, 7 and 8 sit on pads that connect to nothing; one of them may carry OBD pin 16 (12 V). Lay the ribbon with wire 1 in column 1. If wire 8 ends up there instead, turn the ribbon over, or CAN-H and CAN-L would swap sides and cross.
- **Firmware:** unchanged. GP0 receives, GP1 transmits.

### Nets

| Net | Pads and runs (all on top unless marked) |
|---|---|
| GND | c8 r2 (RP2350 GND) · row 2 from c8 to c2 · c3 r2 to c3 r3 · column 2 from r2 to r10 · CAN board GND pin c4 r5 to c4 r4 · **underneath: diagonal c4 r4 to c3 r3** · ribbon wire 2 at c2 r10 |
| 3.3 V | c8 r3 (RP2350 3V3) · row 3 from c9 to c4 · **on top: diagonal c4 r3 to c3 r4** · c3 r4 to c3 r5 (CAN board 3.3V) · R3 at c9 r3 |
| RX → GP0 | c8 r4 · row 4 from c8 to c5 · c5 r4 to c5 r5 (CAN board RX) |
| TX ← GP1 | c8 r5 · row 5 from c9 to c6 (c6 r5 is CAN board TX) · R3 at c9 r5 |
| CAN-H | leg at c4 r12 · diagonal c4 r12 to c3 r11 · c3 r11 to c3 r10 · ribbon wire 3 at c3 r10 |
| CAN-L | leg at c5 r12 · diagonal c5 r12 to c6 r11 · c6 r11 to c6 r10 · ribbon wire 6 at c6 r10 |
| 5V | c8 r1: socket only, nothing connected |
| (none) | ribbon wires 1, 4, 5, 7, 8 at c1, c4, c5, c7, c8 r10: each on its own pad |

Every other pad stays unconnected.

**The one crossing:** the module's pins, once turned over, run 3.3V, GND, RX, TX. The RP2350's run GND, 3V3, GP0, GP1, so 3.3 V and GND must swap places once. They cross as two diagonals between the same four pads: 3.3 V from c3 r4 to c4 r3 on top, GND from c4 r4 to c3 r3 underneath. The two never share a pad, and the plated holes carry each net to both sides. No link wire is needed.

**Track cuts:** none. Every pad is separate.

**Neighbouring pads that must stay apart** (bridging any of these is a fault):
- c3 r3 (GND) with c3 r4 (3.3 V) and with c4 r3 (3.3 V); c4 r4 (GND) with c4 r3 (3.3 V) and with c3 r4 (3.3 V).
- Row 2 (GND, c4 to c8) with row 3 (3.3 V), including the socket pins c8 r2 and c8 r3.
- Column 2 (GND) with c3 r4 and c3 r5 (3.3 V). c3 r5 (3.3V pin) with c4 r5 (GND pin).
- c4 r4 and c4 r5 (GND) with c5 r4 and c5 r5 (RX).
- c5 r5 (RX) with c6 r5 (TX). Rows 3, 4 and 5 against each other from c5 to c8 (3.3 V, RX, TX).
- c8 r1 (5V) with c8 r2 (GND).
- Row 10, every neighbouring pair from c1 to c8: c1 (wire 1) with c2 (GND), c2 with c3 (CAN-H), c3 with c4 (wire 4), c4 with c5 (wire 5), c5 with c6 (CAN-L), c6 with c7 (wire 7), c7 with c8 (wire 8). One of the spare wires may be 12 V.
- c3 r11 (CAN-H) with c2 r10 (GND) and c4 r10 (wire 4); c6 r11 (CAN-L) with c5 r10 (wire 5) and c7 r10 (wire 7). c4 r11 and c5 r11 stay empty.
- c4 r12 (CAN-H leg) with c5 r12 (CAN-L leg).

### Before soldering

1. **Take the 120 Ω resistor off the CAN board** (R2, across CAN-H and CAN-L, marked "121"). The car's bus is already terminated at both ends. Leave R1 alone: it ties the chip's Rs pin to ground through 10 kΩ, which slows the edges a little and is fine at 500 kbit/s (D26).
2. **Measure the CAN board on its own:** CAN-H to CAN-L should read tens of kΩ or more. About 120 Ω means R2 is still in circuit; near 0 Ω means a short.
3. **Lay the CAN board under the dot board, pins through row 5,** and check that its CAN-H and CAN-L holes land over c4 r12 and c5 r12. Their place is estimated from Waveshare's photo; Waveshare publishes no drawing. If they fall elsewhere, move the legs and their two runs to suit, keeping CAN-H on the left as seen from the top.
4. **Trim the module's pins on top** to about 2 mm above the solder, so they stay clear of the underside of the RP2350.
5. **Check the ribbon with a meter before soldering:** on the extender's plug, pin 5 (or 4) to wire 2, pin 6 to wire 3, pin 14 to wire 6. Note which wire, if any, goes to pin 16 (12 V). It sits on a pad of its own, so take extra care that its joint touches nothing.
6. **Solder the ribbon before fitting the CAN board,** all 8 wires into row 10, c1 to c8, and trim their tails flush underneath: the CAN board sits about 2.5 mm below c2 to c6. Trim the CAN legs flush on top at row 12 too, as the ribbon lies over them. Once the meter checks pass, a dab of hot glue on the ribbon at rows 13–14 holds it down.

### Meter checks before power-up

With the RP2350 out of its sockets and no USB:

1. **Shorts.** 3V3 (c8 r3) to GND (c8 r2): not near 0 Ω. With the CAN board fitted the chip loads it, so expect a reading in the kilohms or higher, not a short. 5V (c8 r1) to GND: open.
2. **R3.** 3V3 (c8 r3) to GP1 (c8 r5): about 10 kΩ.
3. **Continuity, each net end to end:**
   - GND: c8 r2 to the CAN board's GND pin, and to OBD pin 5 on the extender's plug (ribbon wire 2);
   - 3.3 V: c8 r3 to the CAN board's 3.3V pin, and to R3's top leg;
   - RX: c8 r4 to the CAN board's RX pin;
   - TX: c8 r5 to the CAN board's TX pin, and to R3's bottom leg;
   - CAN-H: the CAN board's CAN-H hole to OBD pin 6 on the plug (ribbon wire 3);
   - CAN-L: the CAN board's CAN-L hole to OBD pin 14 on the plug (ribbon wire 6).
4. **No bridges:** no continuity across any pair in "Neighbouring pads that must stay apart". RX to TX, RX to GND, TX to GND and RX to 3.3 V must not read near 0 Ω; 3.3 V to GND was covered in check 1.
5. **Bus side.** CAN-H to CAN-L: tens of kΩ or more (R2 is off). CAN-H to GND and CAN-L to GND: not near 0 Ω.
6. **12 V stays out.** OBD pin 16 on the plug to GND (c8 r2), 3.3 V (c8 r3), 5V (c8 r1), CAN-H (c3 r10) and CAN-L (c6 r10): open.

Then plug in the RP2350 and continue with "Build order and checks" below, starting at check 2 (GP1 near 3.3 V in the bootloader and after boot). Before asking the car anything, repeat the loopback transmit test on a bare bus (see TIMELINE, 2026-12-19).

## Rebuild around the Waveshare module (D26, superseded by D44)

Drawn 2026-12-19. **Not built, and replaced by the dot-board layout above (D44):** the module arrived with its headers changed, and it now sits on the underside. Kept for the record.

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
| U2 | Waveshare SN65HVD230 CAN Board | The one in use (D26). CJMCU-230 boards have the same chip, but fakes are common |
| R3 | 10 kΩ resistor (4.7 kΩ also works) | Pull-up on the transmit line. Required, see below |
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
