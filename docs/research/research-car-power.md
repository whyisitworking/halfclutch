# Car-power research for the OBD-II adapter PCB (12 V → 5 V for an ESP32 dev board)

All facts below were read on **2026-12-19** unless marked *memory* or **NOT VERIFIED**.

## How the facts were read

- **JLCPCB stock, class, price**: from the JLCPCB parts-library search API that the jlcpcb.com/parts page itself calls
  (`POST https://jlcpcb.com/api/overseas-pcb-order/v1/shoppingCart/smtGood/selectSmtComponentList`), not from rendered pages.
  Class mapping: `componentLibraryType = base` → **Basic**; `expand` + `preferredComponentFlag = true` → **Preferred Extended**; otherwise **Extended**.
  The "Preferred" flag was not cross-checked against the label in the web UI. Prices are USD at the qty-1 tier. Stock is JLCPCB assembly stock.
- **Part parameters (inductor Isat, etc.)**: LCSC product API (`https://wmsc.lcsc.com/ftps/wm/product/detail?productCode=Cxxxx`). These are LCSC listing values, not read from the maker's PDF unless stated.
- **Datasheets and app notes**: PDFs fetched and text-extracted locally; efficiency curves read by eye from the rendered graph.
- JLCPCB's per-part-type fee for Extended parts (about $3 each, none for Basic) is *memory*, **NOT VERIFIED** today.

---

## Part 1 — Buck converter ICs in the JLCPCB library

### 1.1 Candidates checked

| Part | C-number | Class | Stock | Price (1+) | Package | JLC listing | Verdict |
|---|---|---|---|---|---|---|---|
| TI **LMR51610XDBVR** (400 kHz, PFM) | C20539658 | Extended | 26,047 | $0.5615 | SOT-23-6 | 1 A, 4–65 V | **Shortlist** |
| TI LMR51610YDBVR (1.1 MHz) | C22427220 | Extended | 573 | $2.31 | SOT-23-6 | 1 A, 4–65 V | low stock |
| TI LMR51606XDBVR | C21260865 | Extended | 395 | $0.73 | SOT-23-6 | 0.6 A, 4–65 V | low stock |
| TI LMR51606YFDBVR | C22439294 | Extended | 3,293 | $1.14 | SOT-23-6 | 0.6 A, 4–65 V | FPWM, 1.1 MHz, dearer |
| TI LMR51420XDDCR | C5246146 | Extended | 17,226 | $0.7373 | SOT-23-6 | 2 A, 4.5–36 V | only 36 V |
| TI LMR16006XDDCR | C87080 | Extended | 43,253 | $0.529 | SOT-6 | 0.6 A, 4–60 V | good runner-up (non-synchronous, needs diode) |
| TI LMR16006YDDCR | C290195 | Extended | 13,035 | $1.06 | SOT-23-6 | 0.6 A, 4–60 V | |
| TI LMR14206XMKX/NOPB | C48239 | Extended | 6,708 | $0.5632 | SOT-23-6 | 0.6 A, 4.5–42 V | |
| TI LMR14203XMKX/NOPB | C545163 | Extended | 601 | $0.94 | SOT-23-6 | 0.3 A, 4.5–42 V | too little current, low stock |
| TI TPS54202DDCR | C191884 | Extended | 110,610 | $0.169 | SOT-23-6 | 2 A, 4.5–28 V | **too low (28 V)** |
| TI TPS54302DDCR | C311983 | Extended | 14,852 | $0.2482 | TSOT-23-6 | 3 A, 4.5–28 V | **too low (28 V)** |
| TI TPS54331DR | C9865 | Preferred Ext. | 430,928 | $0.2816 | SOIC-8 | 3 A, 3.5–28 V | **too low (28 V)** |
| TI TPS54360BDDAR | C524806 | Extended | 37,731 | $0.7308 | SOIC-8-EP | 3.5 A, 4.5–60 V | works, but needs RT, COMP network: more parts |
| TI **TPS5430DDAR** | C9864 | **Basic** | 306,530 | $0.5404 | SOIC-8-EP | 3 A, 5.5–36 V | **Shortlist** |
| TI LM2596SX-5.0/NOPB | C10002 | Preferred Ext. | 28,056 | $1.0205 | TO-263-5 | 3 A, 4.5–40 V | big, 150 kHz |
| TI LM2596S-5.0/NOPB | C116713 | Extended | 2,420 | $1.64 | TO-263-5 | 3 A, 4.5–40 V | |
| LM2596S-5.0 clones: UMW | C347421 | Extended | 70,250 | $0.6022 | TO-263-5 | 3 A, 7–40 V | |
| … HGSEMI LM2596S-5.0/TR | C194349 | Extended | 42,571 | $0.5339 | TO-263-5 | | |
| … XLSEMI XL2596S-5.0E1 | C74190 | Extended | 97,398 | $0.4834 | TO-263-5 | 3 A, 4.5–40 V | |
| XLSEMI **XL1509-5.0E1** | C61063 | **Basic** | 323,800 | $0.2443 | SOIC-8 | 2 A, 4.5–40 V, fixed 5 V | **Shortlist** |
| XLSEMI XL1509-ADJE1 | C74192 | Preferred Ext. | 278,611 | $0.2655 | SOIC-8 | 2 A, 4.5–40 V | |
| XLSEMI XL7005A | C50848 | Extended | 142,339 | $0.3091 | SOIC-8-EP | 0.4 A, 5–80 V | 0.4 A is under the 0.5 A peak requirement |
| XLSEMI XL7015E1 | C73013 | Extended | 38,227 | $0.5078 | TO-252-5 | 0.8 A, 5–80 V | viable high-voltage alternative (datasheet not read) |
| MPS MP2451DT-LF-Z | C14123 | Extended | 12,449 | $2.97 | SOT-23-6 | 0.6 A, 3.3–36 V | expensive |
| MPS MP2459GJ-Z | C39578 | Extended | 2,403 | $1.59 | TSOT-23-6 | 0.5 A, 4.5–55 V | expensive (clones MSKSEMI C45367195 $0.29, 13,972 in stock) |
| MPS MP4560DN-LF-Z | C40133 | Extended | 2,554 | $4.43 | SOIC-8-EP | 2 A, 3.8–55 V | expensive |
| MPS MP9486AGN-Z | C404013 | Extended | 1,889 | $2.95 | SOIC-8-EP | 1 A, 4.5–100 V | expensive |
| Diodes AP63205WU-7 | C2071056 | Extended | 19,521 | $0.4606 | TSOT-23-6 | 2 A, 3.8–32 V | only 32 V |
| Diodes AP64501SP-13 | C2071517 | Extended | **0** | $3.36 | SOIC-8-EP | 5 A, 3.8–40 V | out of stock |
| Other 40–60 V Chinese parts seen (all Extended) | | | | | | | datasheets not read |
| … XDS TX4137 | C691124 | Extended | 79,226 | $0.2492 | SOT-23-6 | 0.6 A, 5.5–60 V | |
| … Holtek HT7463D | C18198956 | Extended | 34,081 | $0.2395 | SOT-23-6 | 0.6 A, 4.5–60 V | |
| … Siproin SSP9458 | C45359458 | Extended | 29,297 | $0.1361 | SOT-23-6 | 0.6 A, 4.5–60 V | |
| … Silergy SY8301ABC | C2927130 | Extended | 37,989 | $0.2263 | SOT-23-6 | 1 A, 4.5–40 V | |
| … TI LV2862XLVDDCR | C3200285 | Extended | 51,983 | $0.529 | SOT-23-6 | 0.6 A, 4–60 V | |

**Only two buck converters in the whole "DC-DC Converters" category are Basic: TPS5430DDAR (C9864) and XL1509-5.0E1 (C61063).**
SGMICRO parts were not specifically searched (**NOT VERIFIED**).

### 1.2 Shortlist

1. **TI LMR51610XDBVR** — 65 V, synchronous (no diode), all-ceramic. Extended.
2. **XLSEMI XL1509-5.0E1** — Basic, fixed 5 V (no feedback resistors, no bootstrap cap). 40 V.
3. **TI TPS5430DDAR** — Basic, 36 V. Included because it is Basic, but it is the weakest fit (see below).

---

### 1.3 LMR51610XDBVR — datasheet SLUSEY1B (June 2023, rev. Dec 2023)

Source: https://www.ti.com/lit/ds/symlink/lmr51610.pdf

| Item | Value | Where |
|---|---|---|
| Abs max VIN, SW to GND | –0.3 to **70 V** | §6.1, p.4 |
| Abs max EN | –0.3 to VIN + 0.3 V | §6.1, p.4 |
| Abs max FB / CBOOT–SW | 5.5 V / 5.5 V | §6.1, p.4 |
| Recommended VIN | **4 to 65 V** | §6.3, p.4 |
| Output current | 1 A (LMR51610) | §6.3, p.4 |
| Switching frequency | X = 400 kHz, Y = 1.1 MHz; "XDBVR" = 400 kHz, PFM, adjustable | Device table p.3 |
| High-side peak current limit | 1.25 / 1.6 / 1.95 A (min/typ/max) | §6.5, p.6 |
| Low-side valley limit | 0.9 / 1.1 / 1.3 A | §6.5, p.6 |
| EN thresholds | on above 1.227 V typ, off below 1 V typ; **must not float** | §7.3.3, p.13 |
| Feedback reference | 0.8 V | §8.2.2.2, p.18 |

**Typical application circuit, 5 V out (Figure 8-1 p.17, Table 8-1 row "400 kHz / 5 V / 1 A", §8.2.2):**

| Ref | Value | Datasheet note |
|---|---|---|
| CIN | 2.2 µF, X7R, **100 V** in the example (24 V in). Rating must exceed max input; TI recommends twice the max input | §8.2.2.6, p.20 |
| CIN (HF) | 0.1 µF close to the pins | §8.2.2.6 |
| Bulk input | 10 µF or 22 µF electrolytic if the source is more than a few inches away | §8.3, p.23 |
| L | **33 µH**; saturation current must exceed the peak current limit; example part 1.5 A RMS, 2.5 A saturation | §8.2.2.4, p.19 |
| COUT | **22 µF / 25 V** X7R ceramic | Table 8-1; §8.2.2.5 |
| CBOOT | **0.1 µF**, ≥16 V, X7R/X5R, between CB and SW | §8.2.2.7, p.20 |
| RFBT / RFBB | **118 kΩ / 22.1 kΩ**, 1 % (RFBT range 10 k–100 k recommended; ≤1 MΩ) | Table 8-1; §7.3.2 p.13 |
| EN | Simplest: **tie EN to VIN**. Optional divider for UVLO (example 768 k / 200 k for 6.0 V rising) | §7.3.3, §8.2.2.8 |
| Catch diode | **None** (synchronous). An external one is optional | §8.2.2.9 |

**Layout guidance (§8.4.1, p.23–24), paraphrased:** input ceramic as close as possible to VIN and GND with a local top-side ground; keep the SW trace to the inductor short and only as wide as needed; output capacitor at the VOUT end of the inductor, grounded close to the GND pin; both feedback resistors right at the FB pin, away from SW and the inductor; BOOT capacitor close to the IC; wide VIN/VOUT/GND copper; GND/VIN/SW copper is the heat path, with vias to a ground plane.

**Efficiency, 12 V in, 5 V out, 400 kHz PFM (Figure 6-3, p.7, read from the graph):** about **92 % at 100 mA**, about **93 % at 200 mA**, about 90 % at 10 mA.

**JLCPCB parts for this circuit**

| Ref | Part | C-number | Class | Price | Note |
|---|---|---|---|---|---|
| U | LMR51610XDBVR | C20539658 | Extended | $0.5615 | |
| L 33 µH | cjiang FXL0630-330-M, 7×6.6 mm | C177245 | Extended | $0.0979 | LCSC: Isat 2.5 A, Irms 2 A, DCR 310 mΩ. Matches the datasheet example (2.5 A sat) |
| L 33 µH (more margin) | Coilank AAPS0650M330A, 7.7×6.6 mm | C47327340 | Extended | $0.171 | LCSC: Isat 3.53 A, Irms 2.32 A, DCR 178 mΩ, automotive grade |
| CIN 2.2 µF 100 V X7R 1206 | YAGEO CC1206KKX7R0BB225 | C577211 | Extended | $0.1071 | exact datasheet value |
| CIN Basic alternative | Fenghua 1206B475K500NT, 4.7 µF 50 V 1206 | C29823 | Basic | $0.0555 | deviation: 50 V rating, not 2× input. Dielectric not verified |
| 0.1 µF (HF + CBOOT) | YAGEO CC0603KRX7R9BB104, 50 V X7R 0603 | C14663 | Basic | $0.0045 | used twice |
| COUT 22 µF 25 V | Samsung CL31A226KAHNNNE, 1206 | C12891 | Basic | $0.08 | **X5R**, datasheet says X7R. 0805 option C45783 (Basic, $0.0621) |
| RFBT 118 k 1 % 0603 | UNI-ROYAL 0603WAF1183T5E | C25806 | Extended | $0.0016 | |
| RFBB 22.1 k 1 % 0603 | UNI-ROYAL 0603WAF2212T5E | C25961 | Extended | $0.0016 | |
| Basic resistor alternative | 27 kΩ C22967 + 5.1 kΩ C23186 (both Basic 0603 1 %) | | Basic | | gives 0.8 × (1 + 27/5.1) = **5.04 V** (my arithmetic; a deviation from the datasheet values) |

**Extended part types: 5 if copied exactly** (IC, inductor, 100 V input cap, 118 k, 22.1 k). **2 with the Basic substitutions** (IC and inductor).
My arithmetic for this load: inductor ripple ≈ 0.25 A at 14.4 V in, so peak ≈ 0.62 A at 0.5 A load; the 2.5 A-saturation inductor has large margin.

---

### 1.4 XL1509-5.0E1 — datasheet Rev 2.6

Source: https://www.xlsemi.com/datasheet/XL1509-EN.pdf

| Item | Value | Where |
|---|---|---|
| Abs max input | –0.3 to **45 V** | p.4 |
| Abs max EN, SW | –0.3 to VIN | p.4 |
| Abs max FB (5 V version) | –0.3 to 7 V | p.4 |
| Operating input | **4.5 to 40 V** (5 V version specified for VIN 7–40 V) | p.5, p.6 |
| Output current | 2 A; switch current limit 4 A typ | p.1, p.6 |
| Switching frequency | 127 / **150** / 173 kHz | p.6 |
| Quiescent current | 2 mA typ, 10 mA max | p.6 |
| Switch saturation voltage | 1.2 V typ, 1.4 V max at 2 A (bipolar switch) | p.6 |
| Dropout | 1.5 V minimum | p.1 |
| EN | **low = on**, high = off; floating defaults to low (on). Thresholds 0.8 V / 1.4 V | p.2, p.6 |
| θJA | 100 °C/W (SOP-8, free air) | p.4 |

**Typical application circuit, 5 V (Figure 7, p.10, confirmed against the rendered figure):**

| Ref | Value |
|---|---|
| CIN | 470 µF / 35 V electrolytic |
| C1 | "105" = 1 µF ceramic, placed close to pin 1 and pins 5–8 (p.7 calls it optional) |
| L1 | **68 µH / 2 A** (table p.8: 68 µH for 5 V out with max input 20 V or 40 V) |
| D1 | 1N5820 (3 A Schottky). Table p.9: choose reverse voltage equal to the system's max input, e.g. SK34 / 1N5822 for 40 V |
| COUT | 180 µF / 35 V electrolytic |
| FB | straight to the output, no resistors |
| EN | to ground (or a logic signal) |

**Layout guidance (p.2, p.7), paraphrased:** keep the heavy-current loops (input cap–IC–diode, and diode–inductor–output cap) short on a ground plane; keep the feedback trace away from the inductor; the IC ground pins should sit outside the diode-to-output-capacitor ground path.

**Efficiency:** the datasheet gives only 82 % typ at 12 V → 5 V, **2 A** (p.5). There is **no light-load curve: efficiency at 100–200 mA is NOT VERIFIED.** My own estimate from Iq (24–120 mW at 12 V), switch drop and diode drop is roughly 75–85 % at 150 mA.

**JLCPCB parts**

| Ref | Part | C-number | Class | Price | Note |
|---|---|---|---|---|---|
| U | XL1509-5.0E1 | C61063 | **Basic** | $0.2443 | |
| L 68 µH | SXN SMDRI127-680MT, 12.3×12.3 mm | C9907 | Extended | $0.2279 | LCSC: Isat 4 A, Irms 2.1 A, DCR 140 mΩ. Meets "68 µH / 2 A" |
| L 68 µH (smaller) | SXN SMMS0650-680M, 7.1×6.6 mm | C2894721 | Extended | $0.1844 | LCSC: Isat 2 A, Irms 1.5 A, DCR 442 mΩ. Fine for 0.5 A, below the datasheet's 2 A figure on Irms |
| D1 | MDD SS34, SMA, 3 A / 40 V | C8678 | **Basic** | $0.0342 | VF ≤ 0.55 V at 3 A, IR ≤ 0.5 mA at 25 °C (MDD datasheet). 40 V is tight against a TVS clamp; SS36 (60 V) is C7420367, Preferred Ext., $0.0376 |
| CIN 470 µF 35 V | Honor RVT1V471M1010, SMD 10×10.2 mm | C3350 | Extended | $0.114 | a 50 V version: ROQANG RVT1H471M1213, 12.5×13.5 mm, C90272, Extended, $0.1364 |
| C1 1 µF 50 V | Samsung CL21B105KBFNNNE, 0805 X7R | C28323 | **Basic** | $0.0232 | |
| COUT 180 µF 35 V | nearest stocked: KNSCHA 220 µF / 35 V, 6.3×7.7 mm | C7471881 | Extended | $0.0923 | LCSC: ESR 160 mΩ, ripple 600 mA at 100 kHz. Exact 180 µF/35 V SMD exists only in low stock (C46528087, 1,803) |

**Extended part types: 3** (inductor, input electrolytic, output electrolytic). No Basic power inductors or Basic SMD electrolytics were found.

---

### 1.5 TPS5430DDAR — datasheet SLVS632L (rev. April 2026)

Source: https://www.ti.com/lit/ds/symlink/tps5430.pdf

| Item | Value | Where |
|---|---|---|
| Abs max VIN, PH | –0.3 to **40 V** | §5.1, p.4 |
| Abs max ENA / VSENSE / BOOT–PH | 7 V / 3 V / 6 V (boot cap must be rated ≥10 V) | §5.1, p.4 |
| Recommended VIN | **5.5 to 36 V** | §5.3, p.4 |
| Output current | 3 A continuous | p.1 |
| Switching frequency | 500 kHz fixed | p.1 |
| θJA | 42.3–45 °C/W with the pad soldered | §5.4 |
| ENA | may be left floating (internal pull-up); if driven, use open-drain | pin table p.3, §6.3.3 |

**Typical application, 12 V → 5 V (Figure 7-1, p.12; §7.2.1.2):**

| Ref | Value |
|---|---|
| C1 (input) | 10 µF ceramic (25 V in the example; minimum 4.7 µF X5R/X7R). 100 µF electrolytic bulk if the source is far (§7.3) |
| C2 (boot) | 0.01 µF |
| L1 | 15 µH (Sumida CDRH104R-150, 3.4 A saturation, 3.6 A RMS) |
| D1 | B340A (40 V, 3 A, VF 0.5 V) |
| C3 (output) | 220 µF (the wide-input circuit, Figure 7-9, names a Sanyo POSCAP 10TP220M) |
| R1 / R2 | 10 kΩ / 3.24 kΩ |
| ENA | floating |

The wide-input variant (Figure 7-9, 10–35 V in, p.19) uses 22 µH and 2 × 4.7 µF input.

**Layout guidance (§7.4.1, p.23), paraphrased:** ceramic bypass tight to VIN with minimum loop area; ground pour under the IC soldered to the exposed pad, with vias; inductor, catch diode and boot capacitor close to the PH pin with small PH copper; keep the VSENSE trace away from PH.

**Efficiency (Figure 7-2, p.18):** the curves start at about 0.25 A (roughly 85–88 % there at 12 V in, read from the graph). **No data at 100–200 mA: NOT VERIFIED.**

**JLCPCB parts**

| Ref | Part | C-number | Class | Price |
|---|---|---|---|---|
| U | TPS5430DDAR | C9864 | **Basic** | $0.5404 |
| C1 10 µF 50 V 1206 | Samsung CL31A106KBHNNNE (X5R) | C13585 | Basic | $0.0665 |
| C2 10 nF 50 V 0603 | Fenghua 0603B103K500NT | C57112 | Basic | $0.004 |
| L1 15 µH | APV APH0630T150M, 7×6.6 mm (LCSC: Isat 4 A, Irms 3 A, DCR 113 mΩ) | C5349699 | Extended | $0.0852 |
| D1 | MDD B340A (exact) C64982, Extended, $0.0402 — or MDD SS34 C8678, Basic, $0.0342 | | | |
| C3 220 µF low-ESR | **no verified match.** Candidates: AVX TPSD227K010R0100 tantalum, C2764452, Extended, $1.54, stock 1,613; Lelon OVZ221M1ATR-0606 polymer, C311623, Extended, $0.2051 | | Extended | ESR vs. the datasheet's compensation **NOT VERIFIED** |
| R1 10 k | UNI-ROYAL 0603WAF1002T5E | C25804 | Basic | $0.0017 |
| R2 3.24 k | UNI-ROYAL 0603WAF3241T5E | C22994 | Extended | $0.0016 |

**Extended part types: 3** (inductor, output capacitor, 3.24 k), 4 with the exact B340A.
Weak points: 40 V abs max; internally compensated, so the output capacitor's ESR matters; exposed pad.

### 1.6 Comparison and pick

| | LMR51610X | XL1509-5.0 | TPS5430 |
|---|---|---|---|
| Abs max / recommended VIN | 70 / 65 V | 45 / 40 V | 40 / 36 V |
| Class | Extended | Basic | Basic |
| External parts (types) | L, 2 caps + 0.1 µF ×2, 2 resistors | L, diode, 3 caps | L, diode, 3 caps, 2 resistors |
| Extended types (exact copy / with Basic swaps) | 5 / 2 | 3 | 3–4 |
| Efficiency 12 V → 5 V at 100–200 mA | ~92–93 % (graph) | not given (est. 75–85 %) | not given below 0.25 A |
| Size | SOT-23-6, 7 mm inductor, ceramics | SOIC-8, 7–12 mm inductor, two electrolytics | SOIC-8-EP, 7 mm inductor |

**Recommended: LMR51610XDBVR.** Its 65 V rating is above a 24 V jump start and above a suppressed load dump (about 35 V), so the converter rides through them without the TVS having to conduct. The 40–45 V parts depend on a TVS that would be overloaded by those same events (Part 3).
**Fallback: XL1509-5.0E1** if a Basic, fixed-5 V part with no feedback network is preferred.

---

## Part 2 — Linear alternative

| Part | C-number | Class | Stock | Price | Package |
|---|---|---|---|---|---|
| ST L78M05ABDT-TR | C58069 | **Basic** | 117,836 | $0.1887 | DPAK (TO-252) |
| ST L78M05CDT-TR | C55509 | Extended | 120,174 | $0.1473 | DPAK |
| ST L7805CDT-TR | C310413 | Extended | 92,080 | $0.3683 | DPAK |
| ST L7805ABD2T-TR | C86206 | Extended | 29,856 | $0.285 | D²PAK (TO-263) |
| ST L7805CD2T-TR | C15077 | Extended | 3,252 | $0.4264 | D²PAK |

Datasheets: L78M DS0425 Rev 24 (https://www.st.com/resource/en/datasheet/l78m.pdf), L78 DS0422 Rev 38 (https://www.st.com/resource/en/datasheet/l78.pdf).

| | L78M05 (DPAK) | L7805 (D²PAK) | Where |
|---|---|---|---|
| Abs max input | 35 V | 35 V | Table 1 (p.5 / p.4) |
| Dropout | 2 V typ | 2 V typ at 1 A | Table 3 / electrical tables |
| Quiescent current | 6 mA max | 4.3 mA typ, 6 mA max (L7805AB table; the L7805C row was not read) | Table 3 |
| RthJA | **100 °C/W** | **62.5 °C/W** | Table 2 |
| RthJC | 8 °C/W | 3 °C/W | Table 2 |
| Operating Tj max | 125 °C | 125 °C | Table 1 |

The ST datasheets give a single RthJA figure per package and **no figure for a given PCB copper area: on-copper thermal resistance is NOT VERIFIED.**

**Junction temperature (my arithmetic):** input at the regulator 14.4 − 0.5 = 13.9 V. Dissipation = (13.9 − 5) × 0.15 A + 13.9 × 0.006 A = 1.335 + 0.083 = **1.42 W**.

| Package | RthJA used | Tj at 40 °C ambient |
|---|---|---|
| DPAK, datasheet figure | 100 °C/W | **182 °C** — over the limit, thermal shutdown |
| D²PAK, datasheet figure | 62.5 °C/W | **129 °C** — just over the 125 °C limit |
| DPAK on a generous copper pour | ~50 °C/W (*memory*, typical figure) | ~111 °C |

At the 300–500 mA peaks the dissipation is 2.7–4.5 W, which neither package can sustain. Efficiency is 5 / 13.9 = 36 %. The 35 V abs max also sits below every TVS clamp voltage in Part 3. The linear option is workable only with a large copper area and is marginal.

---

## Part 3 — Input protection

### 3.1 What is on a 12 V battery line

| Event | Numbers | Source |
|---|---|---|
| Cranking dip | down to 6 V (ST); severe cold crank can go to 3.2–4 V (TI) | ST AN2689 §1.2.2 p.6; TI TIDUB49 §1, TI SLYT707 p.2 |
| Jump start | 24 V for up to 60 s (ST); ISO 16750-2 §4.3.1.2: Vmax **26 V**, 60 s | AN2689 p.6; TIDUB49 §4.2.1 p.16 |
| Reverse battery | ISO 16750-2 §4.7: **−14 V** for 60 s | TIDUB49 §4.2.2 p.16–17 |
| ISO 7637-2 pulse 1 | **−75 to −100 V**, Ri 10 Ω, 2 ms (inductive load disconnected) | TI TIDUC41 Table 3 p.8; TIDUB49 §4.1.5 |
| Pulse 2a | **+37 to +50 V**, Ri 2 Ω, 50 µs | TIDUC41 Table 4 p.9; AN2689 §4.2 p.21 |
| Pulse 3a | **−112 to −150 V**, Ri 50 Ω, 0.1 µs bursts | TIDUC41 Table 5 p.10 |
| Pulse 3b | **+75 to +100 V**, Ri 50 Ω, 0.1 µs bursts | TIDUC41 Table 6 p.10 |
| Load dump, unsuppressed (ISO 16750-2 Test A, formerly pulse 5a) | **79–101 V**, Ri 0.5–4 Ω, **40–400 ms** (older 7637-2 figure: 65–87 V) | TIDUC41 Table 7 p.12; TI SNOAAA1 p.1; AN2689 §4.4 p.28 |
| Load dump, suppressed (Test B, formerly 5b) | clamped by the alternator to **35 V** on 12 V systems (TI also says "typically 30–40 V", varies by maker) | SNOAAA1 p.1; TIDUC41 §2.3.1.4 p.11 |

URLs: https://www.st.com/resource/en/application_note/an2689-protection-of-automotive-electronics-from-electrical-hazards-guidelines-for-design-and-component-selection-stmicroelectronics.pdf · https://www.ti.com/lit/pdf/tidub49 · https://www.ti.com/lit/pdf/tiduc41 · https://www.ti.com/lit/pdf/snoaaa1 · https://www.ti.com/lit/pdf/slyt707

**NOT VERIFIED:** the Littelfuse load-dump application note (HTTP 403), the Littelfuse automotive TVS note on mouser.com (timed out). No Vishay or Infineon note was read. The ISO standards themselves were not read; all numbers are as quoted by TI and ST.

### 3.2 What [PTC] + [TVS] + [series Schottky] + [input capacitor] does and does not do

**Protects against**
- Pulses 2a, 3a, 3b and pulse 1: short, low-energy. A 600 W SMB TVS plus the input capacitor absorbs them. A unidirectional TVS placed before the series diode also clamps the negative pulses to about −1 V.
- Reverse polarity: the series Schottky blocks it. (The OBD-II plug is keyed, so this mainly matters on the bench.)
- Short dips: the diode stops the input capacitor discharging back into the car.
- A short circuit on the board: the PTC limits the current drawn from the OBD port.

**Does not protect against**
- **Unsuppressed load dump** (79–101 V, 0.5–4 Ω, up to 400 ms). That is tens of amps for hundreds of milliseconds; a 600 W (10/1000 µs) TVS is rated for roughly a thousandth of that energy. It needs a load-dump-rated TVS (SM8S / SLD class) or a series pass circuit. The TVS would fail, normally short, and the PTC would then trip.
- **Sustained overvoltage above the TVS breakdown.** A TVS is not a shunt regulator: at a 26 V jump start or a 35 V suppressed load dump, a 24 V-standoff TVS conducts continuously and overheats before a PTC trips (the PTC takes 0.15 s even at 8 A). So the regulator itself must tolerate those voltages, with a TVS standoff above them.
- Deep cranking dips: below about 6.5–7 V in, a buck cannot hold 5 V and the ESP32 may reset. The 10.5 V dip described is fine for all three bucks.
- ESD and transients on the CAN / K-line pins: separate matter.

### 3.3 TVS comparison

Littelfuse SMBJ datasheet (via https://datasheet.lcsc.com/datasheet/pdf/4ab84a227fae39f9eac85241b8264ead.pdf?productCode=C224017), electrical table; MDD SMBJ and SMAJ datasheets give identical numbers.

| Part | Standoff VR | VBR min–max (at 1 mA) | Clamp VC at IPP | Peak power | < XL1509 45 V? | < TPS5430 40 V? | < LMR51610 70 V? |
|---|---|---|---|---|---|---|---|
| SMAJ24A | 24 V | 26.7–29.5 V | 38.9 V at 10.3 A | 400 W | yes | yes (1.1 V margin) | yes |
| SMBJ24A | 24 V | 26.7–29.5 V | 38.9 V at 15.5 A | 600 W | yes | yes (1.1 V margin) | yes |
| SMBJ26A | 26 V | 28.9–31.9 V | 42.1 V at 14.3 A | 600 W | yes | **no** | yes |
| SMBJ28A | 28 V | 31.1–34.4 V | 45.4 V at 13.3 A | 600 W | **no** | **no** | yes |
| SMBJ33A | 33 V | 36.7–40.6 V | 53.3 V at 11.3 A | 600 W | no | no | **yes** |

- With the 40–45 V parts only the 24 V-standoff TVS fits under the abs max, and its 26.7 V minimum breakdown is only just above a 26 V jump start and well below a 35 V suppressed load dump — so it conducts in exactly the long events it cannot survive.
- With the LMR51610 an **SMBJ33A** fits: it stays off at 26 V and at 35 V (minimum breakdown 36.7 V) and clamps at 53.3 V, under the 70 V abs max.

JLCPCB TVS parts (none are Basic):

| Part | C-number | Class | Stock | Price |
|---|---|---|---|---|
| SMBJ33A (hongjiacheng) | C19077586 | Preferred Ext. | 43,605 | $0.0525 |
| SMBJ33A (Brightking) | C78419 | Extended | 18,306 | $0.0723 |
| SMBJ28A (MDD) | C113997 | Extended | 68,812 | $0.0572 |
| SMBJ28A (Littelfuse) | C178227 | Extended | 27,036 | $0.1088 |
| SMBJ26A (MDD) | C123820 | Extended | 46,266 | $0.0596 |
| SMBJ24A (MDD) | C123819 | Extended | 42,194 | $0.0586 |
| SMBJ24A (Littelfuse) | C224017 | Extended | 10,216 | $0.1171 |
| SMAJ24A (MDD) | C113962 | Extended | 54,221 | $0.0404 |

The hongjiacheng datasheet was not read; its JLC listing shows the same 33 V standoff and 11.26 A.

### 3.4 Series Schottky

| Part | C-number | Class | Price | VRRM | VF max | Source |
|---|---|---|---|---|---|---|
| MDD SS14 (SMA, 1 A) | C2480 | **Basic** | $0.0189 | 40 V | 0.55 V at 1 A | MDD datasheet p.1 |
| MDD SS34 (SMA, 3 A) | C8678 | **Basic** | $0.0342 | 40 V | 0.55 V at 3 A (lower at 0.2 A) | MDD datasheet p.1 |
| MDD SS16 (SMA, 1 A) | C2481 | Extended | $0.0219 | 60 V | 0.70 V at 1 A | MDD datasheet p.1 |
| CJ B5819W (SOD-123, 1 A) | C8598 | **Basic** | $0.0235 | 40 V | 0.6 V at 1 A, 0.9 V at 3 A | CJ datasheet p.1 |
| MDD SS210 (SMA, 2 A) | C14996 | **Basic** | $0.0311 | 100 V (per part family) | datasheet not read | **NOT VERIFIED** |

Forward drop at the actual 70–250 mA is lower than these maxima (typically 0.3–0.4 V; typical curves not read, *memory*).
SS34 is the low-drop Basic choice for the input diode. With a unidirectional TVS ahead of it, the diode only ever sees the capacitor voltage plus about 1 V in reverse, so 40 V is adequate.

### 3.5 Fuse / PTC (none are Basic)

| Part | C-number | Class | Stock | Price | Vmax | Hold / trip |
|---|---|---|---|---|---|---|
| TECHFUSE mSMD050-60V, 1812 | C70113 | Extended | 287,257 | $0.0844 | **60 V** | 0.5 A / 1.0 A |
| BHFUSE BSMD1812-050-60V | C883142 | Extended | 53,364 | $0.0884 | 60 V | 0.5 A / 1.0 A |
| LUTE 1812L050/60GR | C19078719 | Extended | 85,013 | $0.0638 | 60 V | 0.5 A |
| RUILON SMD1812P050TF/30 | C12559 | Extended | 189,350 | $0.1016 | 30 V | 0.5 A |
| TECHFUSE mSMD075-33V | C70117 | Extended | 76,325 | $0.058 | 33 V | 0.75 A / 1.5 A |
| BHFUSE BSMD1812-075-33V | C883146 | Extended | 44,820 | $0.0713 | 33 V | 0.75 A |

TECHFUSE datasheet (https://datasheet.lcsc.com/datasheet/pdf/e1487bc6c2f1d36a5880d4066745cc77.pdf?productCode=C70113), p.1 table: mSMD050-60V Vmax 60 V, Imax 100 A, Ihold 0.50 A, Itrip 1.00 A, trips in 0.15 s at 8 A, resistance 0.15–1.0 Ω; hold current derates to 0.30 A at 70 °C and 0.23 A at 85 °C (p.2).

- **24 V jump start:** 30 V and 33 V PTCs are above 26 V but below a 35 V suppressed load dump; a **60 V** part clears both. 24 V-rated PTCs must be avoided.
- **Hold current:** with a buck, the input current is about 70 mA average and about 0.25 A at a 0.5 A output peak (my arithmetic at 12 V, 90 %), so 0.5 A hold is ample even when hot. With a linear regulator the input current equals the output current and 0.75 A hold would be needed, which is only stocked up to 33 V.

### 3.6 Input capacitors

- Ceramic at the IC: 2.2 µF / **100 V** X7R 1206, C577211 (Extended, $0.1071, stock 1.99 M) — the LMR51610 datasheet value.
- Bulk after the series diode: 100 µF / **50 V** SMD electrolytic, ROQANG RVT1H101M0607 6.3×7.7 mm, C3151829 (Extended, $0.0612, stock 477,280). 50 V is above the 35 V suppressed load dump. The SMBJ33A's 53.3 V clamp figure applies only at its full 11.3 A rating; pulses 2a (≤50 V source) and 3b (50 Ω source) cannot push it there.
- Basic ceramic options at 50 V: 10 µF 1206 C13585; 4.7 µF 1206 C29823; 1 µF 0805 C28323; 0.1 µF 0603 C14663.

### 3.7 Recommended front end (for the LMR51610)

OBD pin 16 → **PTC mSMD050-60V (C70113)** → node A; **SMBJ33A (C19077586)** from node A to ground; node A → **SS34 (C8678)** → **100 µF/50 V (C3151829)** + 2.2 µF/100 V (C577211) + 0.1 µF (C14663) → LMR51610 VIN.
Extended types added by the front end: PTC, TVS (flagged Preferred), 100 µF electrolytic.

---

## Part 4 — Two 5 V sources at once (car rail and laptop USB)

**The technique.** Put a Schottky in series from the board's car-derived 5 V rail to the dev board's 5 V pin. Each source then feeds the dev board's 5 V node through its own diode; the higher one supplies the load and neither can push current back into the other.

**Reference.** Raspberry Pi Pico 2 datasheet, §5.5 "Powering Pico 2", p.15–16 (https://pip-assets.raspberrypi.com/categories/1005-raspberry-pi-pico-2/documents/RP-008299-DS-3-pico-2-datasheet.pdf). It says USB VBUS reaches VSYS through the on-board Schottky D1, and that the simplest safe way to add a second supply is to "feed it into VSYS via another Schottky diode", which ORs the two so neither back-powers the other; the stated cost is one diode drop on the second supply. It also shows a P-channel MOSFET version that removes the drop.
The original Pico datasheet's "Powering Pico" section (https://datasheets.raspberrypi.com/pico/pico-datasheet.pdf, §4.5) could not be fetched (file over the 10 MB fetch limit): **NOT VERIFIED directly**; the Pico 2 text is the same guidance for the RP2350 board.

**What the dev board's own diode does.** On Espressif's ESP32-DevKitC V4 the schematic lists a **BAT760-7** Schottky (D3) on the VBUS / EXT_5V nets and an **AMS1117-3.3** regulator (https://dl.espressif.com/dl/schematics/esp32_devkitc_v4-sch.pdf — part names and net names read from the PDF text; the exact wiring was not checked visually). That diode stops the 5 V pin from back-feeding the laptop's USB port. **Whether the actual dev board to be used has this diode is NOT VERIFIED** — some clones omit it, in which case the car rail would drive the laptop's VBUS directly and our series diode does not help in that direction.

**Voltage the board sees.** 5.0 V minus the diode drop, about 4.6–4.7 V at 150 mA (drop figure typical, *memory*; datasheet maxima are 0.55–0.6 V at 1 A).

**Does the AMS1117-3.3 still regulate?** AMS1117 datasheet (via https://datasheet.lcsc.com/datasheet/pdf/e6935943fc6b1bbf350a1a0f3e90dc4a.pdf?productCode=C6186; advanced-monolithic.com failed with a TLS error): dropout **1.1 V typ, 1.3 V max at 0.8 A** (p.3), lower at lighter load (p.1); max input 15 V. So it needs 4.4 V typ / 4.6 V worst case at 0.8 A. At 4.6–4.7 V in and 150–500 mA it regulates, with little margin — the same position as running from USB through the board's own diode.
- XL1509-5.0 output tolerance is 4.8–5.2 V (p.5); at 4.8 V minus a diode the AMS1117 is at its dropout limit and 3.3 V may sag slightly.
- With the adjustable LMR51610 the output can be set a little high to cover the diode: 56 kΩ (C23206, Basic) over 10 kΩ (C25804, Basic) gives 0.8 × 6.6 = **5.28 V**, about 4.9 V after the diode (my arithmetic; a deviation from the datasheet's 118 k / 22.1 k).

---

## NOT VERIFIED list

1. XL1509 efficiency at 100–200 mA (datasheet gives 82 % at 2 A only).
2. TPS5430 efficiency below 0.25 A; a JLCPCB output capacitor matching its ESR requirement.
3. PCB-copper thermal resistance for DPAK / D²PAK (ST gives free-air figures only).
4. Littelfuse, Vishay and Infineon application notes (blocked or not read); ISO texts themselves.
5. Original Pico datasheet §4.5 (too large to fetch) — Pico 2 datasheet §5.5 used instead.
6. Whether the user's ESP32 dev board has a VBUS series diode; DevKitC V4 wiring not visually confirmed.
7. JLCPCB's Extended-part fee; the "Preferred Extended" label as shown in the web UI.
8. Inductor saturation currents are LCSC listing values, not read from the makers' datasheets.
9. Dielectric of C29823 (4.7 µF/50 V); SS210 ratings; hongjiacheng TVS datasheet.
10. Datasheets of the non-shortlisted bucks (LMR16006, XL7015, TPS54360, Chinese 60 V parts) — table entries are JLC listing text.
11. Typical Schottky forward drop at 100–250 mA (datasheet maxima at 1 A / 3 A only).
