# Research: CAN transceiver, CAN-line protection, OBD-II male connector

All pages read 2026-12-19. "NOT VERIFIED" marks anything not opened or confirmed. "Memory" marks recall, not a source.

How the JLCPCB/LCSC numbers were read: the public JSON the two sites' own part pages use
(`jlcpcb.com/api/overseas-pcb-order/v1/shoppingCart/smtGood/selectSmtComponentList`, and
`wmsc.lcsc.com/ftps/wm/product/detail?productCode=Cxxxx`). No login. JLCPCB class is the API's
`componentLibraryType` ("expand" = Extended) plus `preferredComponentFlag`. Prices are qty-1 USD.
Part page pattern: `https://jlcpcb.com/partdetail/<C-number>` and `https://www.lcsc.com/product-detail/<C-number>.html`.

---

## Part 1 — Transceiver availability

### In stock at JLCPCB (genuine-brand rows only)

| Part | C-number | Package | JLCPCB class | JLCPCB stock | JLCPCB $ @1 | LCSC stock / $ @1 |
|---|---|---|---|---|---|---|
| TI SN65HVD230DR | **C12084** (confirmed) | SOIC-8 | **Preferred Extended** | 51,162 | 0.568 | 6,880 / 0.5739 |
| TI SN65HVD230QDR | C16468 | SOIC-8 | Extended | 985 | 3.63 | — |
| TI SN65HVD231DR | C129257 | SOIC-8 | Extended | 7,403 | 1.24 | — |
| TI SN65HVD232DR | C30530 | SOIC-8 | Extended | 28,903 | 0.97 | — |
| TI TCAN330GDR | C191009 | SOIC-8 | Extended | 96 | 3.56 | — |
| TI TCAN330GDCNR | C191006 | SOT-23-8 | Extended | 1,839 | 2.12 | — |
| TI TCAN332DR | C73651 | SOIC-8 | Extended | 5,606 | 1.81 | — |
| TI TCAN334DR | C2871143 | SOIC-8 | Extended | 573 | 3.38 | — |
| TI TCAN334GDR | C189939 | SOIC-8 | Extended | 2,921 | 2.36 | 2,698 / 2.379 |
| TI TCAN334GDCNR | C191005 | SOT-23-8 | Extended | 1,054 | 2.86 | — |
| TI TCAN337DR | C2860648 | SOIC-8 | Extended | 2,710 | 1.68 | 2,710 / 1.707 |
| TI TCAN337GDR | C191004 | SOIC-8 | Extended | 2,088 | 1.94 | — |
| TI TCAN337GDCNR | C130128 | SOT-23-8 | Extended | 456 | 1.93 | — |
| TI TCAN3413DR | C22433320 | SOIC-8 | Extended | 2,697 | 1.16 | 2,234 / 1.170 |
| TI TCAN3413DRBR | C22445415 | SON-8 3x3 | Extended | 10,589 | 1.67 | — |
| **TI TCAN3414DR** | **C22396693** | SOIC-8 | Extended | 6,538 | 1.87 | 6,281 / 1.884 |
| TI TCAN3414DDFR | C24836183 | TSOT-23-8 | Extended | 201 | 9.29 | — |
| **NXP TJA1051T/3/1J** | **C38695** | SOIC-8 | Extended | 135,846 | 0.539 | 135,238 / 0.548 |
| NXP TJA1051T/3,118 | C58988 | SOIC-8 | Extended | 2,091 | 1.10 | — |
| NXP TJA1042T/3/1J | C132227 | SOIC-8 | Extended | 207,503 | 0.464 | 205,364 / 0.468 |
| NXP TJA1042T/3,118 | C2874888 | SO-8 | Extended | 4,361 | 1.13 | — |
| Microchip MCP2562FDT-E/SN | C511335 | SOIC-8 | Extended | 3,395 | 2.96 | — |
| Microchip MCP2562FD-E/SN | C124016 | SOIC-8 | Extended | 549 | 2.25 | — |
| Microchip MCP2542FDT-E/SN | C191251 | SOIC-8 | Extended | 148 | 2.10 | — |
| Microchip MCP2542FDT-E/MNY | C114028 | TDFN-8 2x3 | Extended | 1,344 | 1.81 | — |

Notes
- None of these is a "Basic" part. Only C12084 carries the preferred flag.
- Other small-stock variants (TCAN330DCNT 7 pcs, TCAN332GDCNT 780 pcs, TCAN334GDCNT 208 pcs, etc.) exist; full list is reproducible with the search above.
- JLCPCB stock and LCSC stock differ for C12084 (51,162 vs 6,880) — they are separate warehouses.
- **Watch the look-alikes.** The same searches return clone brands using the TI/NXP part name with a suffix:
  JSMSEMI `SN65HVD230DR-JSM` C46596299, ZHHXDZ `SN65HVD230QDR-HX` C52034464, Tudi `SN65HVD230DR-TUDI` C55214303,
  HGSEMI `SN65HVD230M/TR-HG` C55259679, Tokmas `TJA1051T/3` C5342108, JSMSEMI `TJA1051T/3-JSM` C49450397, etc.
  These are different chips from different makers. Pick by C-number and check the manufacturer column says Texas Instruments / NXP.

### What LCSC / JLCPCB / TI say about sourcing

- LCSC, https://www.lcsc.com/faqs/warranty-policy/lcsc-quality-assurance :
  "LCSC guarantees that all components sold on the platform are 100% original and authentic"; 30-day return warranty against manufacturing defects.
  The page names no brands and does not say it is an authorised distributor of TI or NXP.
- JLCPCB, https://jlcpcb.com/blog/tips-for-choosing-a-pcb-assembly-manufacturer :
  parts library is "ordered exclusively through authorized distributors" (a blog/marketing statement; no distributor named).
- TI, https://www.ti.com/distributors : authorised distributors listed are Arrow, Digi-Key, Mouser, Macnica, Tokyo Electron Device
  (plus Spirit, Rochester, Micross for special cases). **LCSC and JLCPCB are not listed.**
  "TI does not provide warranty coverage or customer support for semiconductor products purchased outside" that network.
- So: LCSC/JLCPCB give their own authenticity guarantee, but are not TI-authorised. Whether LCSC is an NXP-authorised distributor: NOT VERIFIED (NXP's distributor list not opened).
- Memory (not a source): LCSC/JLCPCB have a far better reputation for genuine TI/NXP parts than marketplace modules; the fake-chip problem is mostly Aliexpress/Amazon breakout boards.

---

## Part 2 — SN65HVD230 datasheet

Source: TI SLOS346O, "March 2001 – revised April 2018", https://www.ti.com/lit/ds/symlink/sn65hvd230.pdf (43 pages, read in full as extracted text).

| Item | Value | Where |
|---|---|---|
| Supply | VCC 3 V to 3.6 V | §8.3 |
| Supply current | 10 mA typ / 17 mA max, dominant and recessive, no load; standby (Rs = VCC) 370 µA typ / 600 µA max | §8.5 |
| Abs max VCC | –0.3 to 6 V | §8.1 |
| **Abs max CANH/CANL** | **–4 V to +16 V**; transient pulse through 100 Ω –25 to +25 V | §8.1 |
| Abs max D, R | –0.5 V to VCC + 0.5 V (not 5 V tolerant) | §8.1 |
| Recommended bus voltage | –2.5 to 7.5 V separately; common mode –2 to 7 V | §8.3 |
| ESD | HBM ±16 kV on CANH, CANL, GND; ±4 kV all pins; CDM ±1 kV. No IEC 61000-4-2 rating given | §8.2 |
| D / R logic thresholds | VIH 2 V min, VIL 0.8 V max | §8.3 |
| D input current | –30 µA max at 2 V and at 0.8 V; Fig. 27 shows a 100 kΩ pull-up to VCC on D; driver table: D open = recessive | §8.5, Fig. 27, Table 3 |
| Driver short-circuit current | –250 to +250 mA (VCANH = –2 V, VCANL = 7 V) | §8.5 |
| Receiver thresholds | VIT+ 750 typ / 900 mV max; VIT– 500 min / 650 mV typ; hysteresis 100 mV | §8.6 |
| Receiver common mode | –2 V to 7 V | §8.3, §11.3.1.2 |
| Bus input | RI 20–50 kΩ (35 typ), RDiff 40–100 kΩ, CI 32 pF, CDiff 16 pF | §8.6 |
| Driver prop delay, Rs = 0 V | tPLH 35 typ / 85 max ns; tPHL 70 / 120 ns | §8.7 |
| Receiver prop delay | 35 typ / 50 max ns | §8.8 |
| Loop delay, Rs = 0 V | t(LOOP1) rec→dom 70 typ / 115 max ns; t(LOOP2) dom→rec 100 / 135 ns | §8.9 |
| Loop delay, Rs = 10 kΩ | 105 / 175 ns and 155 / 185 ns | §8.9 |
| Loop delay, Rs = 100 kΩ | 535 / 920 ns and 830 / 990 ns | §8.9 |
| Wake from standby | 0.55 typ / 1.5 µs max | §8.10 |
| Thermal shutdown | 165 °C, 10 °C hysteresis | §8.3 |
| Temperature | –40 to 85 °C | §8.3 |

**SOIC-8 pinout (§7):** 1 D (TXD), 2 GND, 3 VCC, 4 R (RXD), 5 Vref, 6 CANL, 7 CANH, 8 RS.

**RS pin (pin 8) modes (§7, §8.3, §10.4, Table 2):**
- High speed: V(Rs) < 1.2 V, "strong pull down to GND". Driver on, no slope limit. RS sources up to 450 µA when below 1 V (§8.10).
- Slope control: 10 kΩ to 100 kΩ from RS to ground. 10 kΩ gives about 15 V/µs, 100 kΩ about 2 V/µs.
- Standby ("listen only"): V(Rs) > 0.75 × VCC. §10.4.3: "the driver is switched off and the receiver remains active"; "the transceiver is completely passive to the bus". RXD still mirrors the bus (Table 2).
- Between 1.2 V and 0.75 VCC: not defined for the HVD230.
- **RS floating: the datasheet does not say.** §13.1 only warns that internal biasing "is weak for floating pins" and recommends an external 1 k to 10 kΩ pull-up or pull-down. Do not leave RS open.

**TXD-dominant time-out: none.** The words "time-out"/"timeout" do not appear anywhere in SLOS346O. §10.4.4 ("babbling idiot protection") is only the MCU driving RS high by a GPIO.

**Unpowered behaviour (§10.3):** bus pins "maintained in a high-impedance state during low VCC conditions"; "an unpowered node does not disturb the bus". Bus input current with VCC = 0 V: 100 typ / 350 µA max at +7 V; –100 µA min at –2 V (§8.6).

**Vref (pin 5):** VCC/2 output (0.45–0.55 VCC at ±5 µA). §10.3.1: "If the Vref pin is not used it may be left floating."

**Decoupling (§12):** "a 100-nF ceramic capacitor located as close to the VCC and GND pins as possible".

**Fault protection:** only the –4/+16 V absolute maximum and the ±25 V-through-100 Ω transient. Front page mentions cross-wire, loss-of-ground and overvoltage protection without numbers beyond these.

### Alternatives with a TXD-dominant time-out, all in JLCPCB stock

**A. TI TCAN3414DR (C22396693)** — source: SLLSFS8A, Mar 2023 rev Nov 2023, https://www.ti.com/lit/ds/symlink/tcan3414.pdf
- Single 3.0–3.6 V supply (§5.4). ICC 42 typ / 55 mA max dominant into 60 Ω, 7 / 8.2 mA recessive, standby 10 / 15 µA, shutdown 2 µA max (§5.5).
- **Bus pins –58 V to +58 V absolute max** (§5.1). Receiver common mode ±30 V (features). ESD HBM ±10 kV bus, IEC 61000-4-2 ±10 kV (§5.2, §5.3).
- TXD-dominant time-out 1.2 ms min / 4.0 ms max (§5.x switching; minimum bit rate 9.2 kbit/s).
- Loop delay 95 typ / 180 ns max rec→dom, 120 / 180 ns dom→rec.
- Pin 5 = SHDN (high = shutdown, internal pull-down). Pin 8 = STB (high = standby, **internal pull-up**, so floating = standby). §7.3.1.7: "the STB pin can be tied directly to GND" for normal-only.
- **No listen-only mode.** In standby the main receiver is off and RXD stays high until a wake-up pattern (Table 7-4). Read-only has to be enforced in the ESP32 (TWAI listen-only mode) or by gating TXD.
- Unpowered (§7.3.7): "designed to be a passive or no load to the CAN bus". Leakage 5 µA max at 5 V.
- Logic pins abs max 6 V. Pinout 1 TXD, 2 GND, 3 VCC, 4 RXD, 5 SHDN, 6 CANL, 7 CANH, 8 STB.
- TCAN3413DR (C22433320) is the same chip with pin 5 = VIO (1.7–3.6 V) instead of SHDN; tie VIO to 3.3 V.

**B. NXP TJA1051T/3/1J (C38695)** — source: TJA1051 Product data sheet Rev. 9, 28 Nov 2017, https://www.nxp.com/docs/en/data-sheet/TJA1051.pdf
- **Needs 5 V**: VCC 4.5–5.5 V, plus VIO 2.8–5.5 V on pin 5 for 3.3 V logic (Table 1). ICC 50 typ / 70 mA max dominant, 5 / 10 mA recessive, 1 / 2.5 mA silent. Undervoltage cut-off on VCC 3.5–4.5 V.
- **CANH/CANL –58 V to +58 V** (Table 5). ESD IEC 61000-4-2 ±8 kV, HBM ±8 kV on bus pins.
- TXD-dominant time-out 0.3 min / 1 typ / 5 ms max (Table 8); minimum bit rate 20 kbit/s (§7.2.1).
- **Pin 8 = S, a true silent mode**: high = "the transmitter is disabled", receiver keeps working (§7.1.2). S has an internal pull-down (floating = normal); TXD has a pull-up to VIO (§7.2.2).
- Loop delay TXD→RXD 40–250 ns for VIO versions (Table 8).
- Unpowered: "Transceiver disengages from the bus when not powered up (zero load)". Leakage ±5 µA at 5 V.
- Pinout 1 TXD, 2 GND, 3 VCC (5 V), 4 RXD, 5 VIO, 6 CANL, 7 CANH, 8 S.
- TJA1042T/3 (C132227): same pinout family with STB on pin 8 instead of S. Its datasheet was NOT read (nxp.com blocked the direct download); details NOT VERIFIED.

**C. TI TCAN330 / TCAN334 / TCAN337** — source: SLLSEQ7F, Dec 2015 rev May 2025, https://www.ti.com/lit/ds/symlink/tcan334.pdf
- 3.3 V single supply; TXD DTO 1.2 / 2.6 / 3.8 ms and RXD DTO 1.6 / 3 / 5 ms (§5.x); loop delay < 135 ns.
- **Bus pins only –14 V to +14 V absolute max** (§5.1). ESD HBM ±25 kV, IEC ±12 kV. Common mode ±12 V.
- TCAN330: pin 5 SHDN, pin 8 S (silent, receiver on — Table 6-3). TCAN337: pin 5 FAULT (open drain), pin 8 S. TCAN334: pin 5 SHDN, pin 8 STB (standby, RXD not live). All mode pins have pull-downs (floating = normal).
- Unpowered (§6.3.4): "ideal passive" / "no load" to the bus.
- More expensive and lower stock than A or B.

### Drop-in on an SN65HVD230 SOIC-8 footprint?

Pins 1–4, 6, 7 are identical on all of them (TXD, GND, VCC, RXD, CANL, CANH). Only pins 5 and 8 differ:

| | Pin 5 | Pin 8 | Pin 3 |
|---|---|---|---|
| SN65HVD230 | Vref output (leave open) | RS: GND = fast, 10–100 kΩ = slope, high = listen-only | 3.3 V |
| TCAN3414 | SHDN: tie to GND | STB: tie to GND (floating = standby, no traffic) | 3.3 V |
| TCAN3413 | VIO: tie to 3.3 V | STB: tie to GND | 3.3 V |
| TCAN330 | SHDN: GND | S: GND = normal, high = silent | 3.3 V |
| TJA1051T/3 | VIO: tie to 3.3 V | S: GND = normal, high = silent | **5 V** |

A footprint with a 0 Ω/DNP option on pin 5 (to GND or to 3.3 V, or open) and pin 8 routed to a GPIO with a pull resistor fits all of the 3.3 V parts. A slope resistor on pin 8 must not be fitted for the TCAN/TJA parts if the pin is driven from a GPIO through it — a 10 kΩ series resistor is fine for a logic input, but for TCAN3414 the internal pull-up means pin 8 needs a real low.

### Recommendation for a car OBD port

- The SN65HVD230 is the weak choice on a 12 V car: +16 V absolute max on the bus pins is barely above a 14.4 V charging system, and a 24 V CAN TVS (clamps at 33–44 V, see Part 3) does not protect it. It also has no TXD time-out. It works on the bench and in many dongles, but a short of CAN-H/L to battery in the connector could kill it.
- **Single 3.3 V rail: TCAN3414DR (C22396693).** ±58 V bus pins, time-out, genuine TI in stock at about $1.87. Cost: no hardware listen-only mode.
- **If a 5 V rail exists: TJA1051T/3/1J (C38695).** ±58 V, time-out, a hardware silent pin that suits the read-only rule, $0.54, 135k in stock. Cost: needs 5 V ±10 % and stops below about 4.5 V.
- A hardware "cannot transmit" guarantee with TCAN3414 can be had by leaving the ESP32 TX pin unconnected to TXD (TXD's pull-up holds it recessive) — but then the node cannot ACK or send requests, so it only suits pure sniffing, not Mode 01/21/22 polling.

---

## Part 3 — CAN-line protection

### JLCPCB parts (all Extended, none Basic or Preferred)

| Part | C-number | Package | JLCPCB stock | $ @1 | LCSC stock |
|---|---|---|---|---|---|
| Nexperia PESD2CAN,215 | C75176 | SOT-23 | 67,213 | 0.0767 | 66,200 |
| Nexperia PESD2CANFD24V-TR | C552486 | SOT-23 | 23,982 | 0.1283 | 23,980 |
| Nexperia PESD1CAN,215 | C15771 | SOT-23 | 8,222 | 0.0554 | 8,220 |
| Nexperia PESD1CAN-UX | C152727 | SOT-23 | 11,955 | 0.2198 | — |
| onsemi NUP2105LT1G | C14486 | SOT-23 | 207,433 | 0.0699 | 205,330 |
| onsemi SZNUP2105LT1G (automotive grade) | C233494 | SOT-23 | 166,894 | 0.0559 | — |

Same-name clones also appear (DOWO, TECH PUBLIC, UMW, Leiditech "PESD2CAN"); choose by C-number.

### Datasheet values

| | VRWM | Breakdown | Clamp | Capacitance (line to GND) | ESD |
|---|---|---|---|---|---|
| PESD2CAN (Rev. 2, 27 Sep 2012) | 24 V | 26.2 / 28 / 30.3 V @1 mA | 34 V max @1 A, 41 V max @5 A (8/20 µs) | 25 typ / 30 pF max @0 V | IEC 61000-4-2 level 4; AEC-Q101; 230 W |
| PESD2CANFD24V-T (11 Aug 2020) | 24 V | 25.5 / 30 / 35.5 V @10 mA | 33 typ / 42 V max @1 A | 5.2 typ / 6 pF max @±2.5 V | 23 kV contact; AEC-Q101; IPPM 2.6 A |
| PESD1CAN (Rev. 04, 15 Feb 2008) | 24 V | 25.4 / 27.8 / 30.3 V @5 mA | 40 V max @1 A, 70 V max @3 A | 11 typ / 17 pF max | level 4; 200 W |
| NUP2105L (onsemi, Rev. 13) | 24 V | 26.2 min / 32 V max @1 mA | 33 typ / 40 max @5 A; 37 / 44 @8 A | 26 typ / 30 pF max | 30 kV; ISO 7637-2/-3 pulses listed; AEC-Q101; 350 W |

Datasheets read: LCSC-hosted copies linked from the C75176, C552486 and C15771 product pages (nexperia.com blocked the direct download); onsemi https://www.onsemi.com/pdf/datasheet/nup2105l-d.pdf.

**SOT-23 pinout, same for all four:** pin 1 = cathode 1 → CAN-H (or CAN-L), pin 2 = cathode 2 → the other CAN line, pin 3 = common → GND. Place at the OBD connector, before the series/AC-termination parts.

**Design consequence:** these clamp at 33–44 V. That is inside the ±58 V rating of TCAN3414/TJA1051 but far above the SN65HVD230 (+16 V) and TCAN33x (±14 V) ratings.

### ISO 15765-4 requirements for external test equipment

Read: ISO 15765-4:2005(E), public copy at https://law.resource.org/pub/us/cfr/ibr/inc/iso/iso.15765-4.2005.pdf (28 pages), clause 8.4.
Later editions (2011, 2016, 2021) were NOT read; the 2011 edition moves this to clause 12.4 (search snippet only).

- §8.4.2.3.2: "There shall be no termination resistor between the CAN conductors CAN_H and CAN_L"; the tester "shall be an unterminated node". So no 120 Ω.
- §8.4.2.3.3, Table 14 — a.c. termination, each line to ground: R1 = R2 = 100 Ω (90–110 Ω); C1 = C2 = 560 pF (470–640 pF).
- §8.4.2.1, Table 12 — tester capacitive load excluding the a.c. termination and cable: ≤ 50 pF CAN_H to CAN_L, ≤ 100 pF each line to ground. (Transceiver 32 pF + a 30 pF TVS fits.)
- §8.4.2.2, Table 13 — tester loop delay ≤ 390 ns (transceiver + controller).
- §8.4.3.1, Table 15 — cable length ≤ 5 m. Table 16 — cable one-way delay ≤ 27.5 ns.
- §8.4.3.3 — CAN_H and CAN_L same length and path; may be twisted with signal ground only.

ELM327 datasheet (ELM327DSJ, Elm Electronics, https://www.elmelectronics.com/wp-content/uploads/2016/07/ELM327DS.pdf, Figure 9 and parts list Figure 10) matches: "R22, R23 = 100 Ω", "C7, C8 = 560pF 50V", transceiver MCP2551 or MCP2561. It also advises: "Be sure to pay attention to the voltage limits".

---

## Part 4 — OBD-II (J1962) male connector

### JLCPCB / LCSC

Searches run on JLCPCB: OBD, OBD2, OBDII, J1962, OBD male, OBD-16, OBD connector, OBD plug, OBD-A-16, OBD-FMB, 16P OBD. LCSC's keyword search endpoint returned "Access Denied"; only its autocomplete worked (it offered the same part numbers as below). A full LCSC keyword search is therefore NOT VERIFIED.

| C-number | Maker / part | What it is | Stock | Price | Assembly |
|---|---|---|---|---|---|
| **C46459580** | Antenk OBD-FMB-16-SN-B-E-R-V2 | "OBD Male 16P Framed Connector": 16 tin pins in a frame, **SMD, vertical, pins only, no D-shaped shell** | **3** at both JLCPCB and LCSC | $0.80 | Extended; in principle SMT-placeable, but 3 pcs is effectively out of stock |
| C56699287 | Antenk OBD-A-16-G0-A-L-X-PG003-E | listed "SMD" | 0 | placeholder | no LCSC page; NOT VERIFIED |
| C56757165 | Antenk OBD-A-16-G0-A-F-X-PG002-C | listed "Plugin, P=4mm" (through-hole) | 0 | placeholder | no LCSC page; NOT VERIFIED |
| C20298228 | Olimex CONNECTOR-OBD2 | cable plug with clamshell housing (77.65 mm long), not a PCB part | 0 | $5.61 | not assemblable |
| C17550610, C172xxxxx… | TE HDC16-9-OBD-P080, Amphenol AHDC-16-9-OBD… | Deutsch-style 9-pin truck diagnostic parts, **not J1962** | 0 | — | — |
| C99000xxxxx (about 30 entries) | "JLCPCB Assembly" OBD, OBD-II-16M, OBD2-male-16pin, C-OBD-II-16M, OBD2-J1962M-90DEG-24V … | other customers' consigned-part placeholders, stock 0, no datasheet | 0 | — | not orderable |

**Conclusion: JLCPCB cannot supply or assemble a J1962 male today. It must be bought separately and hand-soldered** (or consigned).

Antenk OBD-FMB-16 drawing (opened: https://datasheet.lcsc.com/datasheet/pdf/2bd3356b0c6b0b930383793eedfe265b.pdf?productCode=C46459580, drawing OBD-FMB-16G0XXXV2, dated 10/05/2023):
- Pitch 4.00 mm, 8 per row, 28.00 mm first-to-last; row spacing 8.60 mm.
- Pins 1.50 mm wide × 0.80 mm thick; 9.50 mm and 11.00 mm tall above a 2.00 mm frame (some pins longer — first-mate grounds, as drawn).
- Frame 12.10 mm wide; 14.40 mm over the gull-wing tails.
- Land pattern: 16 pads 1.20 × 2.40 mm, 4.00 mm pitch, 10.00 mm between inner pad edges, 14.80 mm over outer edges (12.40 mm centre to centre).
- Numbering on the drawing: 1–8 along one row, 9–16 along the other, both left to right in the same view.
- No J1962 shroud: the enclosure has to provide the D-shaped shell and the retention.

### KiCad / EDA footprints (from a sub-search; pad data read from raw .kicad_mod files)

- KiCad official library: no OBD/J1962 footprint folder found. File-level search inside Connector.pretty NOT VERIFIED (GitLab search returned 401).
- WiCAN (meatpiHQ): hardware not published — only a schematic PDF in wican-fw. Connector part NOT VERIFIED.
- Macchina M2: BOM calls it "OBD2 RT-ANGLE MALE PIN", Macchina part CCBDM205 (github.com/macchina/m2-hardware; PDFs/gerbers only).
  Third-party footprints: `Macchina_CCBDM205` (Sovichea/kicad-scene): right-angle THT, pitch 4.00, rows 3.00, drill 1.4. `CCBDM205` (FFY00/openobd2): same pitch/rows, drill 1.0 — the two disagree.
- `OBD2_Male_Antenk_OBD-FMB-16_SMD` (ssjrocks/cyd-obd-adapter): for LCSC C46459580; pads 1.2 × 2.4, rows 12.4 c-c. README: the enclosure "must provide the D-shaped shell".
- `OBD2_J1962_Plug_PCB` (peterbaumert/obd-v2x-dongle): Jiatel CR-PG001, right-angle THT, pitch 4.00, rows 3.00, drill 1.45. Its BOM notes: "Not stocked by LCSC/Digi-Key", Aliexpress/eBay, hand-soldered.
- `J1962_Plug_Adapter` / `J1962_Edge_Joint` (RobDeGeorge/OCTAVE): Jiatel CR-PG001 on a small adapter board edge-soldered to the main PCB.
- `COMTECH_C-OBD-II-16M` (emdzej/bimmerz-box and copies): Comtech C-OBD-II-16M, THT, pitch 4.00, rows 3.00, drill 1.5.
- `OBDII` (SparkFun-Connectors): SparkFun DEV-09911 (Comtech straight), THT, about 3.95 pitch, rows 8.40, drill 2.2. Carloop uses this part (github.com/carloop/hardware BOM).
- SnapEDA / Ultra Librarian / SamacSys: NOT VERIFIED (403). comma panda, Freematics hardware files: none found, NOT VERIFIED. CANable / OSHWLab dongles: not checked.
- Row spacing depends on style: 8.6 mm at the mating face; right-angle THT plugs have PCB legs only 3.0 mm apart.

### Buying in India (sub-search; pages opened 2026-12-19)

| Kind | Seller / item | Price | Stock shown | Pins |
|---|---|---|---|---|
| Bare male | DNA Tech India, "OBD2 16 Pin Male Connector", SKU 7436 — https://www.dnatechindia.com/obd2-16-pin-male-female-connector-socket-buy-in-india.html | Rs 160 + GST = Rs 188.80 | "In stock (10)" | "16 pins"; photo shows two rows of 8 straight solder tails; tail geometry not documented |
| Male + shell | DNA Tech India, "OBD2 Connector with board and cover", SKU 7420 — https://www.dnatechindia.com/obd2-connector-with-board-and-cover-buy-in-india.html | Rs 133 + GST = Rs 156.94 | "Only 5 left" | populated pins not stated; cable-plug shell with strain relief, not a dongle case; "integrated PCB" claim unconfirmed |
| Bare male | Tanotis, SparkFun DEV-09911 — https://www.tanotis.com/products/genuine-sparkfun-obd-ii-connector | Rs 310 incl. duties | imported, about 1–2 weeks | "bare connector"; pin count not stated (memory: full 16) |
| M–F extension | Flipkart, PITZO 16-pin 1 m | Rs 352 | not stated | all-16 pass-through not stated |
| Male pigtail | Cart2India, CERRXIAN 1.5 m | Rs 3,500 | imported | colour listed for all 16 pins |

- No connector, shell or cable at: robu.in, electronicscomp.com, evelta.com, probots.co.in, hubtronics.in, flyrobo.in, quartzcomponents.com, thinkrobotics.com (only ELM327 dongles, Rs 182–616). sharvielectronics.com: nothing found, page tail not read.
- **amazon.in: NOT VERIFIED** (site refused automated reads). Search snippets only: M–F extensions about Rs 373–799.
- No OBD2-to-DB9 cable found at any Indian seller opened.

### How ELM327 clones attach the connector, and reuse

- Mini dongles are commonly two stacked boards; the J1962 pins tie the boards together. fadvisor.net teardown: "it has two stacked circuit boards", and "most of the OBD-II pins are not even connected". https://www.fadvisor.net/blog/inside-a-fake-elm-327/
- Typically wired: 16, 4, 5, 6, 14, often 7 and 15. J1850 pins 2/10 usually absent.
- Older screw-case clones: connector joined by ribbon cable or loose wires. https://mikesmodz.wordpress.com/2014/07/16/obd2-adaptor-teardown/
- Newest fakes: one tiny board in a mostly empty shell. https://www.cnx-software.com/2022/08/27/beware-of-fake-elm327-obd-ii-bluetooth-adapters/
- Reuse: feasible for the shell and pin set, and the 7 populated pins are enough for CAN. But desoldering a stacked pair is tedious, pin geometry differs between clones, and a new PCB would have to be drawn from measurements of the donor in hand. No teardown opened states the exact solder style of the pins — that detail is inference.
- A Rs 157–189 new connector (DNA Tech) is lower risk; a Rs 182–256 dongle is mainly useful as a donor enclosure.

### J1962 pin assignment

Source: https://en.wikipedia.org/wiki/On-board_diagnostics (agrees with https://pinoutguide.com/CarElectronics/car_obd2_pinout.shtml). The SAE J1962 text is paywalled and was NOT read.

- 4 "Chassis ground"; 5 "Signal ground"; 6 "CAN high" (ISO 15765-4); 14 "CAN low"; 16 "Battery voltage" (+12 V, type A).
- 2 / 10 J1850 bus +/–; 7 K-line; 15 L-line.
- 1, 3, 8, 9, 11, 12, 13: "Manufacturer discretion". Do not connect these on the adapter.
- Pin 16 is usually live with ignition off (CSS Electronics: "often while the ignition is off").

Numbering layout
- Vehicle female socket, looking in: pins 1–8 on the wider row, 1 at top-left to 8 at top-right; 9–16 on the narrower row, 9 at bottom-left to 16 at bottom-right. (Wikimedia "OBD-II type A female connector pinout" SVG.)
- Male plug mating face: the mirror — 1 at top-right, 8 at top-left, 9 at bottom-right, 16 at bottom-left. MeatPi docs: "pin 1 is at the top right."
- So 6 sits next to 5 on the wide row, 14 is directly opposite 6, and 16 is opposite 8.
- Type A (12 V) vs type B (24 V): type B's centre groove is "interrupted in the middle"; a type A plug does not fit a type B socket.
- From the PCB side of a straight plug the view is mirrored again, i.e. it matches the vehicle-socket view. Confirm on the physical part with a continuity check before layout.

---

## NOT VERIFIED list

1. LCSC full keyword search for OBD connectors (search endpoint denied; autocomplete and JLCPCB search used instead).
2. Antenk C56699287 and C56757165: no LCSC page, no drawing, zero stock.
3. TJA1042T/3 and MCP2562FD/MCP2542FD datasheets: not read (availability only).
4. NXP-authorised status of LCSC; any named distributor behind JLCPCB's "authorized distributors" claim.
5. JLCPCB fee difference between Preferred Extended and Extended: not read (memory: Preferred Extended avoids the per-part extended fee on economic assembly).
6. ISO 15765-4 editions after 2005.
7. SAE J1962 text itself; pin layout taken from Wikipedia/Wikimedia/MeatPi.
8. KiCad official library file-level search; SnapEDA/Ultra Librarian/SamacSys; WiCAN connector part; comma panda and Freematics hardware; CANable/OSHWLab.
9. amazon.in listings and prices; sharvielectronics.com (partial).
10. DNA Tech connectors' pin-tail geometry and populated pins; exact solder style of pins in ELM327 clones.
11. SN65HVD230 behaviour with RS floating: the datasheet is silent.
