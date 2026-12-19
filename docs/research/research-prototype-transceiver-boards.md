# Prototype on perfboard: ready-made CAN transceiver boards, India availability, tests, wiring

Read on **2026-12-19**. Prices and stock are as shown on the pages that day. Anything not opened and read today is marked **memory**, **inference** or **NOT VERIFIED**.

How pages were read: maker pages and most seller pages through a page-summarising fetch tool or by downloading the HTML and extracting text; Robu.in (which refuses plain fetches with HTTP 403) through the in-app browser pane; schematics, datasheets and product photos were downloaded and looked at directly.

Downloads (scratch; a reboot may clear it): `/private/tmp/claude-501/s/768166804681/scratchpad/xcvr-dl/`
- `ws-sn65hvd230-sch.pdf` — Waveshare SN65HVD230 CAN Board schematic
- `adafruit-canpal-schem.png`, `adafruit-canpal-fab.png` — Adafruit CAN Pal schematic and fab print
- `sn65hvd230.pdf` (TI SLOS346O), `TJA1051-adafruit.pdf` (NXP TJA1051 Rev. 9, the copy Adafruit hosts)
- `dna-obd-male.png`, `dna-obd-shell.png`, `dna-cjmcu1051.png`, `dna-hvd230.png` — DNA Tech product photos

---

## Summary

- **Recommended board: Adafruit CAN Pal (product 5708).** It carries the same chip as the planned PCB (NXP TJA1051T/3), runs entirely from the ESP32-S3-Zero's 3V3 pad (an on-board charge pump makes the 5 V), has a slide switch for the 120 ohm termination, and brings the silent pin out to a pad. Evelta lists it at Rs 560.50 incl. GST with 34 in stock, shipped within 24 hours from Mumbai.
- **Runner-up: genuine Waveshare SN65HVD230 CAN Board (SKU 3945).** It is 3.3 V only, so there is no 5 V hazard, but its 120 ohm resistor is soldered in and must be removed, and the mode pin is not brought out. The only in-stock Indian listing found is Amazon.in at Rs 999; Hubtronics (Rs 410) and Robu (Rs 569) are out of stock.
- **Avoid the unbranded modules.** No maker schematic exists for any of them, the two 5 V types (TJA1050, MCP2551, and the CJMCU-1051 as photographed) put 5 V on RXD, and the unbranded SN65HVD230 boards are the same kind as the one that already failed.
- **A through-hole alternative exists:** Microchip MCP2562-E/P in DIP-8 is in stock at Robu (Rs 307). It needs no breakout board at all, but it has no listen-only mode.
- **A ready-made board that replaces the whole prototype is in stock:** WeAct Studio CANFD DevBoard V1 (ESP32-C5, with OBD-II plug) at Robu, Rs 2,019. Its transceiver part and input-voltage range are not documented on the pages read.

---

## Part 1 — The boards

### 1.1 Adafruit CAN Pal (product 5708) — verified from Adafruit's schematic

Sources: https://www.adafruit.com/product/5708 · https://learn.adafruit.com/adafruit-can-pal/pinouts · https://learn.adafruit.com/adafruit-can-pal/downloads · schematic https://cdn-learn.adafruit.com/assets/assets/000/119/568/original/arduino_compatibles_schem.png · fab print https://cdn-learn.adafruit.com/assets/assets/000/119/569/original/arduino_compatibles_fab.png · PCB files https://github.com/adafruit/Adafruit-CAN-Pal-PCB

What the schematic shows (title block "CAN Pal rev A", drawing rev B, dated 2/20/2023):

| Item | Finding |
|---|---|
| Transceiver | IC1 **TJA1051T/3** (pin 3 = +5V, pin 5 = VIO) |
| 5 V source | IC3 **AP3602** regulated charge pump, input = the board's VCC pin, 1 µF flying capacitor, 10 µF in and out. So it is a charge pump, not an inductor boost. |
| Supply pin | One pin, "Vcc". It feeds the charge pump input **and** the transceiver's VIO. |
| Logic level on RX/TX/SLNT | Equal to whatever is put on Vcc. **Vcc = 3.3 V gives 3.3 V on RXD: safe for the ESP32-S3. Vcc = 5 V would give 5 V on RXD: not safe.** So this board must be fed from the 3V3 pad, never from the 5V/VBUS pad. |
| Termination | Two 60 ohm resistors (R10, R11) in series across CANH/CANL, centre tap to ground through 4.7 nF (C1). Both ends go through a two-pole slide switch SW2 (EG1390), silk "Termination ON / OFF". **Set to OFF for the car.** No soldering needed. |
| Mode pin | TJA1051 pin 8 (S) goes straight to header pad "SLNT". No resistor on the board. Adafruit: pulling it high "puts the TJA1051/3 transceiver into silent mode". The NXP datasheet says pin S has an internal pull-down, so an unconnected pad means normal mode. |
| ESD/TVS | None on the schematic. Protection is the chip's own: NXP datasheet gives ±8 kV (IEC 61000-4-2) on CANH/CANL and −58 V to +58 V absolute maximum on those pins. |
| Pads | 7-pin 2.54 mm header row: Vcc, GND, RX, TX, SLNT, CANH, CANL. Plus a 3.5 mm 3-way terminal block: CANL, GND, CANH. Adafruit says the terminal block comes pre-soldered and the header must be soldered by the buyer. |
| Size | Fab print dimensions: 0.80 in × 0.70 in (about 20.3 × 17.8 mm), two mounting holes 0.60 in apart. |
| Maker | Adafruit: publishes schematic and PCB files, open-hardware certified (OSHWA listing seen in search results). A brand with a reputation to protect. |

Charge-pump capacity: Diodes Inc. describes the AP3602A as a 100 mA regulated 5 V charge pump (250 mA peak) — taken from a search summary of the Diodes product page; the datasheet PDF itself was **NOT VERIFIED** (download returned 404). The TJA1051 draws typ 50 mA, max 70 mA from 5 V while dominant, and typ 5 mA, max 10 mA while recessive (datasheet Table 7), so the pump has margin. **Inference:** a doubling charge pump draws about twice its output current, so expect roughly 10–20 mA from 3V3 at idle and bursts of about 100–140 mA while this node is transmitting dominant bits.

Adafruit's own store showed "Out of stock" today, price $3.95.

### 1.2 Waveshare SN65HVD230 CAN Board (SKU 3945) — verified from Waveshare's schematic

Sources: https://www.waveshare.com/sn65hvd230-can-board.htm · https://www.waveshare.com/wiki/SN65HVD230_CAN_Board · schematic https://files.waveshare.com/upload/c/c5/SN65HVD230-CAN-Board-Schematic.pdf

What the schematic shows (one sheet, dated 2011/9/5, file CAN_board.SchDoc):

| Item | Finding |
|---|---|
| Transceiver | U1 **SN65HVD230** |
| Supply | 3.3 V only (chip's recommended range is 3.0–3.6 V) |
| Logic level on RXD | 3.3 V. **Safe for the ESP32-S3 with no level shifting.** |
| Termination | **R2 120 ohm is wired permanently across CANH and CANL. No jumper, no solder bridge.** It must be desoldered (or cut off) for use on the car. |
| Mode pin | Rs (pin 8) goes to ground through **R1 10 k**. That is slope-control mode, not high-speed mode. TI's datasheet: 10 k gives a slew rate of about 15 V/µs and differential rise/fall times of 80–160 ns, which is fine at 500 kbit/s (2,000 ns per bit). Rs is **not** brought out to a pad. |
| Vref (pin 5) | Not connected. |
| ESD/TVS | No discrete protection part on the schematic. The "ESD protection" on the product page is the chip's own (TI: bus pins exceed ±16 kV HBM). Absolute maximum on CANH/CANL is only −4 V to +16 V. |
| Pads | P1 4-pin header: pin 1 CAN_TX (chip D), pin 2 CAN_RX (chip R), pin 3 GND, pin 4 3.3V. "can1" 2-pin: pin 1 CANL, pin 2 CANH. Pitch 2.54 mm is **inference** from the header symbols; trust the silkscreen on the actual board. |
| Size | **NOT VERIFIED** — not given on the product page or wiki. |
| Maker | Waveshare: publishes the schematic; price $4.99 on its own store. Its wiki warns that poor-quality knock-off copies of this board exist. |

### 1.3 SparkFun

Source: https://www.sparkfun.com/catalogsearch/result/?q=CAN+transceiver (page 1 of 2 read in full; page 2 skimmed).

- No transceiver-only CAN breakout was listed. CAN items found: CAN-BUS Shield ($35.95, MCP2515 + MCP2551, Arduino shield), AST-CAN485 Dev Board ($55.95, AT90CAN128), and on page 2 a "MicroMod CAN Bus Function Board" (its product page returned 404, so chips are **NOT VERIFIED**).
- Nothing from SparkFun is useful here.

### 1.4 Seeed Studio

Seeed's own catalogue search returned an empty page to the fetch tool, so this is from a web search and is **NOT VERIFIED** against Seeed's pages.

- Seeed's CAN products pair a controller with a transceiver: CAN-BUS Shield V2 (MCP2515 + MCP2551), Serial/I2C CAN-BUS modules (MCP2515 + MCP2551), Grove CAN BUS Module (GD32E103), "CAN Bus Breakout Board for XIAO and QT Py" (MCP2515 + SN65HVD230; listed by Fab.to.Lab at Rs 1,047.99).
- No Seeed transceiver-only board was found.

### 1.5 Generic modules sold in India

No maker, and therefore no maker schematic, exists for any of these. Facts below come from seller pages and seller photos, which carry the note that images are illustrative.

| Module | Chip and supply | RXD level | Termination | Mode pin | Verdict |
|---|---|---|---|---|---|
| Unbranded "SN65HVD230 CAN Board" (blue, 4-pin header, screw terminal). DNA Tech photo shows 3.3V/GND/RX/TX header, a yellow jumper between CANH and CANL, screw terminal. | Claimed SN65HVD230, 3.3 V | 3.3 V, safe | Jumper in the DNA photo (probably the 120 ohm link — **inference**) | Not brought out | **This is the type that already failed.** Robu's Rs 294 listing reuses Waveshare's description but shows no brand. |
| CJMCU-230 / WCMCU-230 | Claimed SN65HVD230, 3.3 V | 3.3 V, safe | 120 ohm soldered in (a GitHub user measured 120 ohm across CANH/CANL and 10 k elsewhere on a WCMCU-230) | 10 k to ground, not brought out (**inference** from that measurement) | Counterfeit reports exist for exactly this kind of board (Part 3). |
| CJMCU-1051 | DNA Tech's photo shows the chip marked **"TJA1051T"**, not "/3", and the board's eighth pad is labelled **NC**. Pads: VCC, GND, CTX, CRX, CANH, CANL, S, NC. | **On a plain TJA1051T, pin 5 is not connected and the I/O level equals VCC = 5 V. RXD would be 5 V: not safe for the ESP32-S3 without a divider or buffer.** | No 120 ohm part visible in the photo (two 10 k resistors and a diode are visible) — **NOT VERIFIED** | S brought out to a pad | Usable with a divider on RXD, but chip origin unknown. DNA's text also claims "operating voltage 12 V to 24 V", which is wrong for this chip (4.5–5.5 V). |
| "TJA1050 CAN module" (4-pin, screw terminal; also SmartElex-branded) | TJA1050, 5 V only | **5 V on RXD: not safe without a divider/level shifter** | Typically 120 ohm fitted — **memory**, NOT VERIFIED | S not brought out (**memory**) | Not suitable. TJA1050 has no VIO pin. |
| CJMCU-2551 | MCP2551, 5 V only | **5 V on RXD: not safe without a divider/level shifter** | **NOT VERIFIED** | Rs via resistor (**memory**) | Not suitable. |
| "VP230 module" | Same thing as the SN65HVD230 boards: TI's datasheet says the SN65HVD230 is "Marked as VP230". | 3.3 V | as above | as above | as above |
| MCP2562 breakout | None found at any Indian seller. | — | — | — | See 1.7 for the bare DIP chip. |

### 1.6 MCP2515 + TJA1050 SPI modules

- The MCP2515 is a CAN *controller* with an SPI interface. The ESP32-S3 already contains a CAN controller (Espressif calls it TWAI); Espressif's documentation says the ESP32-S3 "does not integrate an internal TWAI transceiver" and that an external one "is required". So only the transceiver is missing, and the MCP2515 would be a second, slower controller doing a job the chip already does.
- Using only the transceiver half of such a module is possible in principle but a poor idea: the TJA1050 is 5 V only (5 V on RXD), its TXD pin is driven by the MCP2515 on the same board (the two outputs would fight unless a track is cut or the MCP2515 is removed), and the connection points are SMD pins, not pads. This is from **memory** of the common module layout; no schematic was read today.
- Typical price: Rs 100 (Robu, in stock), Rs 109 (Hubtronics).

### 1.7 Bare through-hole chip instead of a board

- **Microchip MCP2562-E/P (DIP-8)**: Robu, SKU R193546, **Rs 307 incl. GST, "In Stock"**, brand shown as Microchip Technology. https://robu.in/product/mcp2562-e-p-microchip-can-interface-transceiver-can-transceiver-1-mbps-4-5-v-5-5-v-pdip-8-pins/ — DNA Tech lists the same part at Rs 231.01 but "Out of stock".
- A DIP-8 solders straight onto perfboard with a large iron, so no breakout is needed.
- From **memory** of the Microchip datasheet (not re-read today): VDD 4.5–5.5 V on pin 3, VIO 1.8–5.5 V on pin 5 (so RXD can be 3.3 V), STBY on pin 8, CANH pin 7, CANL pin 6, TXD pin 1, RXD pin 4, VSS pin 2. It has standby but **no silent/listen-only mode**. It would take 5 V from the VBUS pad and 3.3 V on VIO.
- Robu also lists MCP2551-I/P style parts elsewhere (ElectronicsComp Rs 158, DIP-8) but the MCP2551 is 5 V-only on RXD.

### 1.8 Indian makers

- Searched: Sunrom (site search returned only unrelated items), DNA Tech (resells generic modules, brand "Generic"), Robu's house brand SmartElex (TJA1050 module, 5 V), Evelta (no house-brand transceiver board; stocks Adafruit), Hubtronics (stocks Waveshare/LilyGO).
- Silicon TechnoLabs, Rhydolabz, NSK Electronics, Vega Robokits: **NOT VERIFIED** — not checked.
- No Indian-designed transceiver-only board with a published schematic was found.

### 1.9 Complete alternatives

| Product | What it is | India price / stock | Replaces the prototype? |
|---|---|---|---|
| **WeAct Studio CANFD DevBoard V1** | ESP32-C5-WROOM-1 board with an OBD-II plug (CANH pin 6, CANL pin 14, VIN pin 16, GND 4/5), CAN on GPIO23/24, VIN divider on GPIO1 | Robu SKU R272770, **Rs 2,019 incl. GST, In Stock**. https://robu.in/product/weact-studio-canfd-devboard-v1-esp32-c5-wroom-1/ | Yes, as hardware. But Robu's page itself says the maker's README gives only the pinout and does not state the input voltage range, the transceiver part or isolation. Maker schematic **NOT VERIFIED** (repository not found). Different chip (ESP32-C5, RISC-V) from the planned ESP32-S3. No hardware listen-only switch known. |
| Waveshare ESP32-S3-RS485-CAN (SKU 32154) | DIN-rail industrial ESP32-S3R8 board, isolated CAN and RS485, 7–36 V screw-terminal input, 120 ohm "NC by default" enabled by jumper, CAN TX GPIO15 / RX GPIO16 | Waveshare $18.99. Hubtronics Rs 1,925 incl. GST, **0 in stock**. Transceiver part number **NOT VERIFIED** (not named on the pages). https://docs.waveshare.com/ESP32-S3-RS485-CAN | Electrically yes (and it is isolated and takes 12 V directly), but it is a rail-mount box, far from the final dongle shape, and out of stock. |
| LilyGO T-CAN485 | Classic ESP32 (not S3) with SN65HVD231 CAN transceiver and RS485; "5V-12V" input per LilyGO's GitHub; a 5 V booster enabled from IO16 | Hubtronics Rs 1,849 incl. GST, **0 in stock**. LilyGO store $11.86. | Partly. Input range tops out at 12 V per the maker, which is below a running car's 13.5–14.5 V, so it should be USB-powered. Different chip from the plan. |
| meatpi WiCAN (OBD) | Open-source ESP32-C3 OBD-II adapter, Wi-Fi/BLE, ELM327 emulation, SLCAN | $42 before shipping at Mouser / Crowd Supply. No Indian seller found. https://www.meatpi.com/products/wican | Yes, completely, but it means importing (the wait the user wants to avoid) and running someone else's firmware, which can transmit anything; the project's read-only rule would rest on software only. |
| CANable / clones | USB-to-CAN adapter (STM32), no wireless | Amazon.in: DSD TECH SH-C31A "based on Canable 2.0" Rs 3,549; unbranded Canable 2.0 type Rs 3,610. Robu: WeAct USB-to-CAN module V2 Rs 1,389, out of stock; Waveshare USB to CAN Adapter Model A Rs 2,029, backorder. | Replaces the adapter for laptop-tethered logging only. Not wireless, no OBD plug. |

---

## Part 2 — Availability and price in India (read 2026-12-19)

### The two viable boards

| Board | Seller | Price | Stock | Notes |
|---|---|---|---|---|
| Adafruit CAN Pal 5708 | **Evelta** https://evelta.com/adafruit-can-pal-can-bus-transceiver-tja1051t-3 | **Rs 560.50 incl. GST** (Rs 475.00 ex.) | **"34 in stock"**; "Shipped in 24 Hours from Mumbai Warehouse" | SKU 076-5708, brand "Adafruit Industries", page carries "100% Original Products". Evelta is a listed Adafruit reseller by reputation (**memory**). The product photo was not viewed. A search-engine snippet showed Rs 507.40; the live page showed Rs 560.50. |
| Adafruit CAN Pal 5708 | DigiKey India https://www.digikey.in/en/products/detail/adafruit-industries-llc/5708/18716420 | Rs 369.56 each | 0 in stock; 1 expected 24-Dec-2026; 18-week standard lead time | Import; shipping not shown. |
| Adafruit CAN Pal 5708 | Thingbits | **NOT VERIFIED** | — | Site search returned 404 to the fetch tool; no listing appeared in a web search. |
| Waveshare SN65HVD230 CAN Board | Amazon.in https://www.amazon.in/dp/B00KM6XMXO | **Rs 999**, free delivery | "In stock"; delivery quoted as 24 December, fastest 20 December | Brand field "Waveshare", manufacturer part "SN65HVD230 CAN Board", sold by "Cherry India" and "Clicktech Retail Private Ltd", fulfilled by Amazon, 4.8 stars. Whether the unit shipped is the genuine Waveshare board is **NOT VERIFIED**. |
| Waveshare SN65HVD230 CAN Board | Hubtronics https://hubtronics.in/sn65hvd230-can-board | Rs 410.00 incl. GST (Rs 347.46 ex.) | **"0 in Stock"** | Listed under brand WaveShare Electronics, SKU 3945. Hubtronics is a Waveshare stockist by reputation (**memory**). |
| Waveshare SN65HVD230 CAN Board | Robu https://robu.in/product/waveshare-sn65hvd230-can-board/ | Rs 569.00 incl. GST | **Out of Stock** | SKU R268672, brand WAVESHARE, 1-year warranty. |

### Unbranded lookalikes that use Waveshare's wording

| Listing | Price | Stock |
|---|---|---|
| Robu "SN65HVD230 CAN Board Network Transceiver Evaluation Development Module", SKU 766376, brand "-" https://robu.in/product/sn65hvd230-can-board-network-transceiver-evaluation-development-module/ | Rs 294 | In Stock, 15-day warranty |
| DNA Tech, same title, SKU 2796, brand "Generic" https://www.dnatechindia.com/sn-65-hvd230-can-board-network-transceiver-module-india.html | Rs 270.22 incl. GST | In stock (87) |
| Robu "SN65HVD230 CAN Bus Transceiver Communication Module" (CJMCU-230 type), SKU R267749 | Rs 89 | Out of Stock |
| Amazon.in WCMCU-230 | Rs 199 + Rs 80 delivery | listed |
| Amazon.in "Pro3D CAN Bus transceiver … SN65HVD230" | Rs 304 | 1.0 star rating |

### Other transceiver items

| Item | Seller | Price | Stock |
|---|---|---|---|
| CJMCU-1051 TJA1051 module | DNA Tech https://www.dnatechindia.com/cjmcu-1051-tja1051-can-bus-transceiver-module-buy-in-india.html | Rs 168.74 incl. GST | In stock (8) |
| "TJA1051T High-Speed CAN Transceiver" (category Breakout Board, brand Generic) | Robu SKU R257021 | Rs 159 | In Stock |
| 2 × CJMCU-1051 | Amazon.in (Comimark) | Rs 2,012 | import listing |
| CJMCU-2551 MCP2551 module | Robu Rs 94 (In Stock); DNA Tech Rs 96.76 (11); ElectronicsComp Rs 139 | | |
| TJA1050 module | DNA Tech Rs 92.04 (21); Robu Rs 71 (Out of Stock); SmartElex at Robu Rs 151 (In Stock), Robocraze "Only 26 left" | | |
| MCP2562-E/P DIP-8 chip | Robu Rs 307 (In Stock); DNA Tech Rs 231.01 (Out of stock) | | |
| SN65HVD230DR chip (SOIC) | Evelta Rs 91.46 (64 in stock); DNA Tech Rs 112.10 (80); Hubtronics Rs 176 | | |
| TJA1051T/3,118 chip (SOIC) | Evelta lists SKU 025-TJA1051T-3118 (price not captured) | | |

### Sellers with nothing relevant, or not readable

- Silverline: "0 results" for "CAN transceiver" and "SN65HVD230".
- ElectronicsComp: only chips and the CJMCU-2551.
- Sunrom: site search returned unrelated products.
- Tanotis, Probots, Thingbits, Fab.to.Lab: result pages did not render useful product lists to the tools — **NOT VERIFIED**. (Fab.to.Lab did show the Seeed XIAO CAN breakout at Rs 1,047.99.)

### Shipping and delivery claims

| Seller | Claim as shown |
|---|---|
| Evelta | Free shipping above Rs 1,000 sub-total; below that a flat Rs 45 + GST. "Most orders are shipped within 24 hours"; "delivered within 2-5 business days". https://evelta.com/shipping-returns/ |
| DNA Tech | Charges "shown at checkout" (amount **NOT VERIFIED**). In-stock items "typically dispatch within 1–2 working days"; delivery "Usually 2–8 days". |
| Robu | "Free Delivery Above ₹999". Charge below that **NOT VERIFIED**. |
| Hubtronics | "Shipping Calculated at Checkout". A search snippet mentioned a dispatch-delay notice for orders from 26 November 2026 — **NOT VERIFIED** on the site. |
| Amazon.in | Per listing: free, Rs 65 or Rs 80; dates 20–28 December shown. |

---

## Part 3 — Counterfeit risk and bench tests

### What is documented

- **TI's own marking:** the SN65HVD230 in SOIC is "Marked as VP230" (TI datasheet SLOS346O, device table). So "VP230" on the chip is correct for a genuine part and proves nothing either way.
- **TI E2E forum** (threads returned HTTP 403 to the fetch tool; content below is from search-result summaries only — **NOT VERIFIED** by reading):
  - A user with two bought modules marked VP230 got bit-timing errors and asked if the chips were clones. https://e2e.ti.com/support/interface-group/interface/f/interface-forum/1290000/
  - A user reported "the bus doesn't even move" and a collapsing Vref; TI suggested comparing against a known-good TI part. https://e2e.ti.com/support/interface-group/interface/f/interface-forum/935506/sn65hvd230-can-driver-not-working-properly
  - A TI moderator is quoted as saying they are not allowed to validate devices from part markings on E2E.
- **GitHub, sandeepmistry/arduino-CAN issue #72** (read): https://github.com/sandeepmistry/arduino-CAN/issues/72 — a WCMCU-230 from Amazon received nothing; a later poster (June 2021) said the SN65HVD230 chips on their own PCB "were fakes that did not work at all" and had to be desoldered; another (January 2023) got nothing from two cheap Amazon boards.
- **esp32.com "About the CAN controller" thread, page 18** (bot check blocked the read; from search summary — **NOT VERIFIED**): boards ordered from AliExpress "could receive but not transmit"; replacing the chips with SN65HVD232 fixed it; the poster warned of fake VP230 transceivers. https://esp32.com/viewtopic.php?t=380&start=170 — **this matches the symptom already seen here: receiver works, driver never drives.**
- **mikrocontroller.net, "Can Bus Treiber defekt/fake"**, 9 February 2022 (read): https://www.mikrocontroller.net/topic/532286 — transceivers from old Chinese CAN shields worked only sporadically or not at all, CAN levels looked wrong on a scope; the working chips carried printed markings while the failing ones "showed only a single dot". A reply adds that on Chinese TJA1050 modules the S pin had to be tied to ground explicitly.
- **Not every failure is a fake.** Arduino forum thread 1397641 (July–August 2025, read): receive worked and transmit did not on a custom board with an SN65HVD230; the author traced it to supply and resistor mistakes, not a counterfeit. Arduino forum thread 1089185 (2023, read): a Waveshare SN65HVD230 board with an ESP32 on a VW at 500 kbit/s showed 2.5 V on both lines and no data; never resolved (the poster switched boards).
- **EEVblog, Reddit, Hackaday:** nothing specific surfaced in the searches run. **NOT VERIFIED.**
- Nothing found documents "works at low bit rate but not at 500 kbit/s" for fakes specifically. On genuine SN65HVD230 boards a large Rs resistor would do that (100 k gives 600–1,200 ns edges per the datasheet), so a wrong resistor on a clone board could look like a slow fake. **Inference.**

### Datasheet levels to measure against

**SN65HVD230** (TI SLOS346O, section 8.5, VCC 3.3 V):

| Parameter | Condition | Min | Typ | Max |
|---|---|---|---|---|
| Dominant bus voltage, CANH | D = 0 V | 2.45 V | — | VCC |
| Dominant bus voltage, CANL | D = 0 V | 0.5 V | — | 1.25 V |
| Recessive bus voltage, CANH and CANL | D = 3 V | — | 2.3 V | — |
| Dominant differential output | D = 0 V, loaded | 1.5 V (1.2 V in the second test circuit) | 2 V | 3 V |
| Recessive differential output | D = 3 V | −120 mV | 0 | 12 mV |
| Supply current, dominant or recessive, no load | | — | 10 mA | 17 mA |
| Supply current, standby (Rs = VCC) | | — | 370 µA | 600 µA |

Mode pin Rs: strong pull-down = high speed; 10 k–100 k to ground = slope control; pulled to VCC (above 0.75 VCC) = "low current standby mode (listen only) during which the driver is switched off and the receiver remains active".

**TJA1051** (NXP data sheet Rev. 9, 28 November 2017, Table 7, VCC 4.5–5.5 V, RL 60 ohm):

| Parameter | Condition | Min | Typ | Max |
|---|---|---|---|---|
| Dominant output voltage, CANH | TXD = 0 V, RL 50–65 ohm | 2.75 V | 3.5 V | 4.5 V |
| Dominant output voltage, CANL | same | 0.5 V | 1.5 V | 2.25 V |
| Dominant differential output | RL 45–65 ohm | 1.5 V | — | 3 V |
| Recessive output voltage, each line | no load | 2 V | 0.5 VCC | 3 V |
| Recessive differential output | no load | −50 mV | — | +50 mV |
| Supply current, recessive | | — | 5 mA | 10 mA |
| Supply current, dominant | | — | 50 mA | 70 mA |
| Supply current, Silent mode | | 0.1 mA | 1 mA | 2.5 mA |
| TXD dominant time-out | TXD = 0 V | 0.3 ms | 1 ms | 5 ms |

Pin S: LOW = Normal, HIGH = Silent ("the transmitter is disabled, releasing the bus pins to recessive state", receiver keeps working). TXD has an internal pull-up to VIO; S has an internal pull-down to ground. VIO range 2.8–5.5 V.

### Bench tests, in order (multimeter and the ESP32-S3 only)

These are my procedure built on the datasheet figures above and Espressif's TWAI documentation; they were not taken from a published guide.

1. **Prove the firmware first, with no transceiver.** Espressif: "For single-node testing, you can directly short the TX and RX pins to omit the transceiver." Join GPIO5 to GPIO6, enable `enable_self_test` (ACK not checked) and `enable_loopback` in `twai_onchip_node_config_t::flags`, send frames at 500 kbit/s and check they come back. https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-reference/peripherals/twai.html
2. **Idle (recessive) voltages.** Power the board, bus wires disconnected from the car, TX held high. Measure CANH and CANL to ground.
   - SN65HVD230: about 2.3 V on each, difference near 0.
   - TJA1051: 2–3 V on each (about 2.5 V), difference near 0.
   - On the CAN Pal also check the charge pump: about 5 V across the 10 µF output capacitor.
3. **Idle current** if a meter can be put in the supply lead: SN65HVD230 about 10 mA (17 mA max); TJA1051 recessive 5–10 mA at 5 V (about double that on the CAN Pal's 3.3 V input — inference).
4. **Static dominant test — SN65HVD230 only.** Put about 60 ohm across CANH/CANL (two 120 ohm in parallel; the board's own 120 ohm plus one more also works). Tie the TX pad to ground. Expect CANH 2.45 V or more, CANL 0.5–1.25 V, difference 1.5–3 V. **A chip with a dead driver, like the one already bought, shows the lines unmoved at about 2.3 V.** This is the one-minute test for any SN65HVD230 board.
   - This does **not** work on a TJA1051: its TXD dominant time-out releases the bus after 0.3–5 ms, so a meter will see recessive. That is correct behaviour, not a fault.
5. **Dynamic loopback through the transceiver.** Wire GPIO5 to TX and GPIO6 to RX, load the bus with 60 or 120 ohm (on the CAN Pal just slide Termination to ON for the bench), same self-test + loopback firmware, 500 kbit/s.
   - Frames return: the driver and the receiver both work at 500 kbit/s into a real load. The controller only reads its own bits back if the bus actually goes dominant, so a dead driver shows up as transmit failures / bit errors.
   - Repeat with no load at all. Failing unloaded but passing loaded is normal: with nothing to pull the lines back together, the recessive edge is slow.
   - While frames are streaming, a multimeter on DC across CANH–CANL reads a small positive average (a few hundred mV, depending on how busy the bus is) instead of 0. **Inference**, useful as a no-scope sanity check.
6. **Silent/listen-only check.** With the mode pin high (SLNT on the CAN Pal; Rs on an SN65HVD230), repeat step 5: transmissions must now fail and the differential must stay at 0, while frames from another node are still received.
7. **Only then connect to the car**, termination OFF, and start in listen-only.

---

## Part 4 — Wiring the best two to the ESP32-S3-Zero

Assumptions as given: CAN TX on GPIO5 with a 10 k pull-up to 3V3, CAN RX on GPIO6.

### 4.1 Adafruit CAN Pal (recommended)

| CAN Pal pad | Goes to | Note |
|---|---|---|
| Vcc | **ESP32-S3-Zero 3V3 pad** | Never the 5V/VBUS pad: Vcc also sets the RX logic level (schematic: VIO tied to VCC). |
| GND | GND | |
| TX | GPIO5 | Keep the 10 k pull-up to 3V3. The chip also pulls TXD up internally, so the bus stays recessive while the ESP32 boots. |
| RX | GPIO6 | 3.3 V level, direct, no divider. |
| SLNT | Centre of a switch (see below) | Chip pin S. |
| CANH (terminal block or header) | OBD pin 6 | |
| CANL | OBD pin 14 | |
| GND on the terminal block | OBD pin 5 (signal ground) | |
| Termination switch | **OFF** | The car already terminates the bus. Use ON only for bench tests. |

Hardware listen-only switch: fit a 10 k resistor from SLNT to 3V3 and a switch from SLNT to GND.
- Switch open: SLNT is high, the transmitter is disabled in hardware whatever the firmware does. This is the default, and it is also what happens if the switch wire breaks.
- Switch closed: SLNT low, normal mode, the adapter can send requests.
- The chip's internal pull-down is weak (input current 1–10 µA per the datasheet), so 10 k to 3V3 wins comfortably.
- A spare GPIO could read the switch position so the firmware knows which mode it is in; do not drive SLNT from a GPIO if the point is a control the firmware cannot override.

Conflicts and cautions:
- No TVS or common-mode choke on the board. The chip's own ratings (±58 V, ±8 kV IEC) are good for a bench prototype; the final PCB should still have its own protection.
- The 3V3 pad must supply transmit bursts of roughly 100–140 mA (inference). The ESP32-S3-Zero's regulator was identified in the earlier notes as an ME6217-series part; check that note for its rating before adding other 3V3 loads.
- The 7-pin header has to be soldered by the buyer: 2.54 mm pitch, manageable with a large iron.
- Charge-pump switching noise sits next to the radio; not expected to matter on a bench, **NOT VERIFIED**.

### 4.2 Waveshare SN65HVD230 CAN Board (runner-up)

| Board pad | Goes to | Note |
|---|---|---|
| 3.3V | ESP32-S3-Zero 3V3 pad | 3.0–3.6 V only. Never 5 V (absolute maximum 6 V, and RXD would follow). |
| GND | GND | |
| CAN TX (chip D) | GPIO5 with the 10 k pull-up | |
| CAN RX (chip R) | GPIO6 | 3.3 V level, direct. |
| CANH | OBD pin 6 | |
| CANL | OBD pin 14 | |
| — | OBD pin 5 to board GND | The board has no bus-side ground pad on the schematic; take it from the GND pad. |

Changes needed on the board:
- **Remove R2 (120 ohm).** It is soldered in with no jumper. With a large iron: heat one end and nudge, or lay the tip across the whole part with a blob of solder, or crush it with cutters. Confirm afterwards: CANH to CANL should read tens of kilohms, not 120 ohm.
- **Mode pin:** fixed in slope-control mode by R1 (10 k to ground). Fine at 500 kbit/s. There is no pad for a listen-only switch. One can be added by soldering a thin wire to the chip side of R1 (pin 8) and switching it to 3V3 through nothing more than the switch (the 10 k then just draws 0.33 mA); high on Rs is "standby (listen only)" per TI. That is fine SMD rework, awkward with a large iron.

Conflicts and cautions:
- The fixed termination and the missing mode pad both conflict with the stated needs; the CAN Pal has neither problem.
- Bus-pin absolute maximum is −4 V to +16 V. A slip that touches CANH or CANL to battery positive (up to about 14.5 V) is inside that, but only just.
- It is a different chip family from the planned PCB (3.3 V supply, about 2.3 V recessive level), so less of what is learned carries over.
- It is the same chip type as the board that failed, so only buy from a listing that is actually the Waveshare product, and run test 4 above on arrival.

### 4.3 If the 5 V-logic boards are used anyway (CJMCU-1051, TJA1050, MCP2551)

- Power the module from the 5V/VBUS pad.
- TX: GPIO5 direct. A 3.3 V high is above the TJA1051's input threshold only if VIO is 3.3 V; on a 5 V-I/O part the threshold is 0.7 × 5 V = 3.5 V, which 3.3 V does **not** meet on paper. It often works in practice but is out of specification.
- RX: needs a divider (for example 10 k in series, 20 k to ground) or a 3.3 V-powered buffer before GPIO6.
- That marginal TX threshold is a second reason to avoid these boards.

---

## Part 5 — Power and connector for the prototype

### (a) Simplest: power the ESP32-S3-Zero over USB

- No 12 V circuit at all. The board, transceiver and radio run from the USB-C socket; OBD pin 16 is left unconnected. Wireless still works.
- Sources: laptop (also gives a serial console), power bank, or a 12 V-socket USB car charger.
- **Ground must still be connected:** OBD pin 5 (signal ground) to the board's GND. CAN is differential, but the receiver only tolerates a limited common-mode range (SN65HVD230: −2 V to +7 V; TJA1051 far wider), so the two sides need a shared reference.
- **Laptop on battery or a power bank:** these float, so the OBD ground wire is the only reference. Safe and required.
- **Car charger:** the charger is a non-isolated step-down, so its USB ground is already the car's chassis/battery negative. Connecting OBD pin 5 as well makes a second path between the same two points. This is safe: both are the same node, and the few millivolts between two chassis points cannot push meaningful current through thin signal wire. It is engineering reasoning, not something read from a source today.
- **Laptop on its mains charger:** the laptop may be earthed through the charger while the car sits on its tyres, so there is still only one path. If the car is also on a mains battery charger at the same time, unplug one of them.
- Downsides:
  - A cable and a power source dangling in the footwell; the adapter is not self-contained.
  - Cheap car chargers are electrically noisy.
  - The prototype does not exercise the 12 V input stage, so that part of the eventual PCB stays untested.
  - Keep pin 16 insulated; a loose 12 V wire touching the perfboard would destroy the 3.3 V parts.

### (b) A 12 V to 5 V module with a reputation

- **Mornsun K7805-500R3** (5 V, 500 mA, 3-pin SIP, a drop-in for a 7805 footprint): DNA Tech SKU 8980, **Rs 163.55 incl. GST, In stock (197)**. https://www.dnatechindia.com/mornsun-k7805-500r3-dc-dc-converter-buy-in-india.html — ElectronicsComp lists it at Rs 249.
  - Input range 6.5–36 V per a distributor listing found by search; the Mornsun datasheet PDF was **NOT VERIFIED** today. A copy of the datasheet is reported to say input and output capacitors are required close to the pins; 2.54 mm pin pitch is **NOT VERIFIED**.
  - Mornsun is an established power-module maker, and DNA Tech has a dedicated Mornsun category.
  - Other variants at DNA Tech: K7805-1000R3 Rs 245.32 (15 in stock), K7805-2000R3 Rs 261.10 (40).
  - Output goes to the ESP32-S3-Zero's 5V pad. Do not plug in USB at the same time unless a diode separates the two (the 5V pad is VBUS directly).
  - Add a fuse (0.5–1 A) in the pin 16 lead. 36 V input covers normal running and jump-start voltages but not an unsuppressed load dump; acceptable for a supervised prototype.
- Cheaper generic options at Robu: "DC to DC 6-18V to 5V USB Output" Rs 53 (In Stock; 18 V maximum is a thin margin on a car), LM2596 modules Rs 54–117 (4–40 V claimed, generic). Evelta: "DC-DC 5V 3A BEC" Rs 79. None has a named maker.

### (c) OBD-II male connector

| Item | Seller | Price | Stock | What it physically is |
|---|---|---|---|---|
| "OBD2 16 Pin Male Connector", SKU 7436 | DNA Tech https://www.dnatechindia.com/obd2-16-pin-male-female-connector-socket-buy-in-india.html | **Rs 188.80 incl. GST** (Rs 160 ex.) | In stock (10) | Photo: a bare moulded J1962 male plug with a latch notch and 16 straight flat tails in two rows of 8 out of the back. No shell, no cable. The page gives no dimensions or tail pitch. |
| "OBD2 Connector with Board and Cover", SKU 7420 | DNA Tech https://www.dnatechindia.com/obd2-connector-with-board-and-cover-buy-in-india.html | **Rs 156.94 incl. GST** (Rs 133 ex.) | "Only 5 left" | Photo: a J1962 male plug sitting in a two-half screw-together cable shell, with a ribbed strain-relief boot at the side and two screws. Tails are visible inside the shell. **No circuit board is visible in the photo**, despite the title and the "integrated PCB" text. Whether all 16 pins are fitted is not stated. |
| MapOut24 "Ultra OBD-II 16 Pin Male Moulded Connector with 16 Core Open End Wire" (SMPL205) | Amazon.in https://www.amazon.in/dp/B09KRV2ZL5 | Rs 899 + Rs 65 delivery (page total shown Rs 964) | listed, delivery 27 December | Moulded plug with a 16-core cable ending in loose colour-coded wires. 4.8 stars. |
| Star AutoLink OBD2 male to open-end wire, 2 m (STAR043) | Amazon.in | Rs 890 + Rs 80 | listed | Same idea, 4.1 stars. 30 cm version (STAR206) Rs 699 + Rs 80. |
| MapOut24 Slim OBD-II 16 Pin Male Connector (SMPL201) | Amazon.in https://www.amazon.in/dp/B0BB2MGM5Q | Rs 328, free delivery | listed | Plug with ABS housing and brass pins for building a cable; 3.6 stars. |
| MapOut24 male 90-degree connector (SMPL069) | Amazon.in | Rs 334 + Rs 65 | listed | Right-angle plug for harness work. |

Suitability for perfboard:
- J1962 pins sit on a 4 mm pitch (earlier notes), so **neither DNA Tech connector drops into a 2.54 mm perfboard grid**. The practical method is to solder short wires to the tails of pins 4, 5, 6, 14 (and 16 only if powering from the car) and run them to the perfboard.
- The shelled one (SKU 7420) is the better buy for that: the shell gives a grip and strain relief, and it is cheaper.
- The moulded pigtails need no soldering at the plug at all. The wire colours must be buzzed out to pin numbers with a multimeter before use; do not trust a colour chart.
- Robu, Evelta, ElectronicsComp and Hubtronics list no bare J1962 connector (Robu only ELM327 dongles from Rs 249).

---

## Costed parts lists

Prices are incl. GST as shown today. "Est." lines are my estimates, not read from a page. The ESP32-S3-Zero is listed separately in case one is already in hand.

### Variant A — cheapest sensible

| Part | Seller | Price (Rs) |
|---|---|---|
| CJMCU-1051 TJA1051 module (5 V logic: needs the RX divider in 4.3; chip origin unknown) | DNA Tech | 168.74 |
| OBD2 male connector with shell, SKU 7420 | DNA Tech | 156.94 |
| Perfboard, pin headers, 10 k / 20 k resistors, slide switch, hook-up wire | local / any | 100 est. |
| Power: existing USB cable and power bank or laptop | — | 0 |
| **Sub-total** | | **about 426** |
| DNA Tech shipping | | NOT VERIFIED (shown at checkout) |
| ESP32-S3-Zero, if not already owned | Hubtronics, Rs 575, "31 in Stock" (https://hubtronics.in/esp32-s3-zero) | 575 |
| **Total with the ESP32 board** | | **about 1,001 + shipping from two sellers** |

Risk: this repeats the gamble that already failed once (unbranded transceiver board), and adds a 5 V RX line. Swapping the transceiver for the CAN Pal raises the sub-total to about Rs 871 including Evelta's shipping, and is what I would actually buy.

### Variant B — most trustworthy

| Part | Seller | Price (Rs) |
|---|---|---|
| Adafruit CAN Pal (TJA1051T/3) | Evelta | 560.50 |
| Evelta shipping (order under Rs 1,000) | Evelta | 53.10 (Rs 45 + GST) |
| MapOut24 moulded OBD-II male with 16-core open-end cable | Amazon.in | 964 (899 + 65 delivery) |
| Mornsun K7805-500R3, for car-powered use later (optional for a USB-powered start) | DNA Tech | 163.55 |
| Two capacitors and an inline fuse holder with 1 A fuse for the K7805 | local / any | 50 est. |
| Perfboard, pin headers, 10 k resistors, slide switch, hook-up wire | local / any | 100 est. |
| **Sub-total** | | **about 1,891** |
| DNA Tech shipping | | NOT VERIFIED |
| ESP32-S3-Zero (ESP32-S3FH4R2), if not already owned | Robu, Rs 651, "In Stock" (SKU 1738076) | 651 |
| **Total with the ESP32 board** | | **about 2,542 + DNA and Robu shipping** |

Cheaper form of Variant B: use DNA Tech's shelled connector (Rs 156.94) instead of the moulded pigtail and skip the K7805 at first. Sub-total about Rs 871 (CAN Pal 560.50 + shipping 53.10 + connector 156.94 + sundries 100), or about Rs 1,522 with the Robu ESP32-S3-Zero.

Optional spare for comparison: MCP2562-E/P DIP-8 from Robu, Rs 307.

---

## NOT VERIFIED — full list

1. TI E2E threads on SN65HVD230 clones/failures: HTTP 403; only search summaries read.
2. esp32.com thread on fake VP230 chips: blocked by a bot check; only a search summary read.
3. EEVblog, Reddit and Hackaday reports on fake transceivers: none found.
4. Thingbits price/stock for the CAN Pal; Tanotis, Probots, Fab.to.Lab, Sunrom search results; Silicon TechnoLabs, Rhydolabz, NSK Electronics, Vega Robokits not checked.
5. Seeed Studio's catalogue (search page empty); SparkFun's MicroMod CAN Bus Function Board page (404).
6. Schematics for every generic module (CJMCU-230, CJMCU-1051, TJA1050, CJMCU-2551, MCP2515 + TJA1050): none exist from a maker; details are from seller photos, one user's resistance measurements, or memory.
7. Whether the CJMCU-1051 actually shipped carries a TJA1051T (5 V I/O) as in DNA Tech's photo.
8. Authenticity of the Amazon.in "Waveshare" listing, and the Evelta product photo (not viewed).
9. Waveshare SN65HVD230 board's physical size and pad pitch; only the schematic was read.
10. AP3602A output current (from a search summary of the maker's page, not the datasheet); current drawn from 3V3 by the CAN Pal (inference).
11. WeAct CANFD DevBoard V1: transceiver part, input voltage range, schematic.
12. Waveshare ESP32-S3-RS485-CAN transceiver part number.
13. MCP2562 pinout and modes (memory, datasheet not re-read).
14. Mornsun K7805-500R3 input range (distributor listing via search), required capacitor values and pin pitch.
15. Shipping charges at DNA Tech, Robu (orders under Rs 999) and Hubtronics; Hubtronics' dispatch-delay notice.
16. Pin population and presence of a PCB in DNA Tech's shelled OBD connector; tail pitch of both DNA connectors.
17. Wire-colour-to-pin mapping of the Amazon pigtails.
18. The bench-test procedure and the car-charger ground reasoning are my own engineering reasoning from the datasheets, not a published procedure.
