# JLCPCB fabrication + SMD assembly, landed in India: research notes

All pages read on **2026-12-19** (IST) unless stated. Prices are what the pages showed on that date.
Labels: **[PAGE]** = read from the page itself; **[LIVE QUOTE]** = read from JLCPCB's live quote form (no login, no Gerber uploaded, nothing added to cart); **[SNIPPET]** = seen only in a search-result summary, page itself blocked; **[MEMORY]** = my recollection, not checked; **NOT VERIFIED** = could not confirm.

Board assumed: 2-layer, 70 x 40 mm, 1.6 mm, green, 1 oz, qty 5.

---

## Part 1: JLCPCB PCB fabrication

### Price, 5 pcs [LIVE QUOTE] https://cart.jlcpcb.com/quote

| Config | Price shown |
|---|---|
| 100 x 100 mm, 2-layer, 1.6 mm, green, HASL (with lead), 2-day build | "Special Offer $2.00"; Calculated Price shown as ~~$4.00~~ **$2.00** |
| Same, LeadFree HASL | Surface Finish +$1.30 → **$3.30** |
| 70 x 40 mm, LeadFree HASL | Surface Finish +$1.20 → **$3.20** |
| 70 x 40 mm, HASL (with lead) | **$2.00** (inferred: $3.20 minus the $1.20 finish line; I did not click back to leaded at 70x40) |
| Build time | 2 days $0.00; 24 hours +$7.60; "24 hours PCBA Only" $0.00 |
| Parcel weight shown | 0.29 kg (5x 100x100); **0.17 kg** (5x 70x40), bare boards |

Other finishes offered: OSP ("New"), ENIG. Colours: green, purple, red, yellow, blue, white, black. Default via option "0.3mm/(0.4/0.45mm)".
Coupons shown on the page ("Save $20.00", "Save $15.00", "Assembly cost starting from $0 with coupon") were not examined; they need an account. Not counted in estimates.

### Capabilities [PAGE] https://jlcpcb.com/capabilities/pcb-capabilities

| Rule | Value |
|---|---|
| Min track / space, 1 oz, 1-2 layer | 0.10 / 0.10 mm (4/4 mil) |
| Min drill, 2-layer | 0.15 mm (range 0.15-6.3 mm). Quote form default (no surcharge) is 0.3 mm hole; holes < 0.3 mm cost extra per https://jlcpcb.com/help/article/in-what-cases-will-there-be-charged-extra |
| Min via | 0.15 mm hole / 0.25 mm diameter; via pad must be ≥ 0.1 mm (0.15 preferred) larger than hole. Free default: 0.3 mm hole / 0.4-0.45 mm pad |
| PTH annular ring (1 oz) | recommended ≥ 0.25 mm, absolute minimum 0.18 mm |
| NPTH pad annular ring | ≥ 0.45 mm |
| **Min plated slot width, 2-layer** | **0.5 mm** (multilayer 0.35 mm) |
| Min non-plated slot | 1.0 mm |
| Copper to routed board edge | ≥ 0.2 mm (V-cut edge ≥ 0.4 mm) |
| Silkscreen | line width ≥ 0.15 mm, text height ≥ 1.0 mm (40 mil) |
| Hole-to-hole | via 0.2 mm; pad hole 0.45 mm |
| Min board | 3 x 3 mm |

Page has internal contradictions (min drill 0.15 vs "0.1 mm, more costly"; max size). Not relevant here.
Slot routing fee only kicks in at very high slot density (≥ 80-120 m of routing per m²); a handful of OBD pin slots will not trigger it [PAGE, extra-charges article].

Practical design rules to adopt (my recommendation, comfortably inside the above): 0.2/0.2 mm track/space minimum, vias 0.3/0.6 mm, slots ≥ 0.7 mm wide, copper ≥ 0.3 mm from edge, silk 1.0 mm / 0.15 mm.

### Files and KiCad export [PAGE] https://jlcpcb.com/help/article/how-to-generate-gerber-and-drill-files-in-kicad-9

- Layers (2-layer): F.Cu, B.Cu, F.Mask, B.Mask, F.Silkscreen, B.Silkscreen, Edge.Cuts; **add F.Paste and B.Paste when ordering assembly or a stencil**.
- Plot: Gerber, coordinate format 4.6 mm, "Use Protel filename extensions" ticked, "Use extended X2 format" ticked, "Include netlist attributes" ticked, "Check zone fills before plotting" ticked, drill marks None, scale 1:1, plot mode Filled.
- Drill: Excellon, "Use alternate drill mode for oval holes" ticked, origin Absolute, units Millimeters, zeros Decimal format, **PTH and NPTH in a single file: unticked** → `<project>-PTH.drl` and `<project>-NPTH.drl`. Map file: not mentioned.
- Names: Protel extensions (.GTL .GBL .GTS .GBS .GTO .GBO .GTP .GM1), English filenames, no special characters/spaces, one .zip or .rar (max 100 MB per quote form).
- Note: the third-party Zbotic guide says "X2: NO"; that contradicts JLCPCB's own article. Follow JLCPCB.
- A KiCad-10-specific JLCPCB article: NOT VERIFIED (only the KiCad 9 one was read).

---

## Part 2: JLCPCBA rules

### Economic vs Standard [PAGE] https://jlcpcb.com/capabilities/pcb-assembly-capabilities

| Item | Economic | Standard |
|---|---|---|
| Layers / thickness | 2, 4, 6 / 0.8-1.6 mm | 1-32 / any |
| Single board size | 10x10 to 470x500 mm | 70x70 to 460x500 mm |
| **Order quantity** | **2 to 50 pcs** | 2 to 80,000 |
| Sides | **single-sided placement only** (SMT/THT) | single or double |
| Build time | 1-3 days | 4 days+ |
| Edge rails / fiducials | not necessary | necessary |
| Min package / IC pitch | 0402 / 0.4 mm | 01005 / 0.35 mm |
| Colour/finish | 1.6 mm green: HASL or ENIG, 2-50 pcs. Black HASL 2-50. Blue/purple HASL 5-30. Red/white leaded HASL only, 5-30 | no limit |
| Reflow | 255 ±5 °C fixed | 240 ±5 °C |

Triggers for Standard: double-sided placement, gold fingers / castellated holes / edge plating, non-standard stack-up, > 50 pcs, 01005 or < 0.4 mm pitch, colours/finishes outside the Economic list. A 70x40 green HASL single-side board with SOIC/SOT-23/0603 is squarely **Economic**. (A 70x40 board is also *below* the Standard minimum 70x70 single-board size, so Standard would need a panel/rails.)

"Assemble 2 of 5": the capability table gives Economic min qty 2 [PAGE]. The actual PCBA-qty selector on the order form could not be opened without uploading a Gerber: selector itself **NOT VERIFIED**. [MEMORY: the form offers "PCBA Qty 2 or 5" for a 5-board order.]

### Fees [PAGE] https://jlcpcb.com/help/article/pcb-assembly-price (current table) and https://jlcpcb.com/help/article/pcb-assembly-faqs (older, rounder numbers)

| Fee | Economic | Standard |
|---|---|---|
| Setup | **$8.18** | $25.56 single-side / $51.12 double |
| Stencil | **$1.53** | $8.21 / $16.42 |
| SMT joints | **$0.0016 / joint** | $0.0016 (tiered down) |
| Feeder loading | **$3.07 per Extended part type**; Basic = $0 | $1.53 per type, Basic *and* Extended |
| Hand-soldering labour (THT/"wave soldering" parts) | $3.58 per order + $0.0164 / joint (manual) + pre-reflow $0.016/joint | same |
| "Confirm parts placement" (optional) | $0.45 | $0.45 |
| Packing | free | $0.50 + area-based |
| Standard-only extras | n/a | fixtures $16.42 (1-29 pcs), handling fee ≥ $14.93, stencil/fixture storage $4.93 each |

FAQ page (older figures): setup $8.00, stencil $1.50, $0.0017/joint, "$3 per extended component", hand-solder $3.5 + $0.0173/joint. Use the price-table figures.

### Basic / Preferred (Promotional) Extended / Extended
- [PAGE] https://jlcpcb.com/parts/basic_parts : "All parts in this category (Basic & Promotional Extended) qualify for $0 Feeder Loading Fees in Economic PCBA." 1586 items in that combined category on 2026-12-19.
- [PAGE, FAQ]: Preferred Extended = formerly Basic, hand-loaded but **exempt from the loading fee in Economic PCBA**. Plain Extended = $3.07 per distinct part type per order (not per piece).
- Design consequence: every R/C/LED and ideally the diodes should be Basic or Preferred; the CAN transceiver, buck IC, inductor, TVS, PTC, ESD diode are the likely Extended ones (each adds $3.07). Checking each chosen part's class and stock: not done here (belongs to part selection).

### Mechanical rules for assembly
- **Tooling holes** [PAGE] https://jlcpcb.com/help/article/47-How-to-add-tooling-holes-for-PCB-assembly-order : "For Economic PCBA type, tooling holes are a must." 2-3 holes in opposite corners, 1.152 mm round non-plated, 0.148 mm mask expansion. If absent or wrong, "JLC will help to add the tooling holes by default" — so leave two free corner spots clear of copper/traces, or add them yourself.
- **Fiducials / edge rails**: not necessary for Economic [PAGE, capabilities]. For Standard: rails ≥ 5 mm, fiducials 1 mm pad / 2 mm mask opening, ≥ 3.35 mm from edge [PAGE] https://jlcpcb.com/help/article/how-to-add-edge-rails-fiducials-for-pcb-assembly-order
- **Component-to-edge clearance** [PAGE] https://jlcpcb.com/help/article/terms-and-conditions-of-jlcpcb-assembly-service : "The distance between the body of the components and the edge of the board must be equal or greater than 2.5mm." (No separate Economic figure found.)
- Board size limit Economic: 10x10 mm minimum. 70x40 is fine.

### Through-hole by JLCPCB
[PAGE, FAQ + price table] They will solder THT parts that are in their library (marked "wave soldering"/hand-solder): $3.58 labour per order + ~$0.0164-0.033 per joint, +1 day. Each such part is usually Extended (+$3.07/type) and must be a JLCPCB-stocked part number. A 16-pin OBD-II (J1962) male connector in their library: **NOT VERIFIED** (not searched). Since the user solders THT well, self-soldering headers and the OBD connector is cheaper and removes a stock dependency. Note the Economic "single-sided placement (SMT/THT)" rule: any JLC-assembled THT part must be on the same side as the SMD parts.

### Turnaround
- [PAGE, capabilities] Economic assembly 1-3 days after PCB fab; [LIVE QUOTE] PCB 2 days. [PAGE, FAQ] "90% of PCB assembly orders can be finished within 24 hours, 48 hours at most" after boards are made. Realistic: ~4-6 days order-to-dispatch.

### BOM and CPL formats
- BOM [PAGE] https://jlcpcb.com/help/article/bill-of-materials-for-pcb-assembly : columns **Comment, Designator, Footprint**, plus **JLCPCB/LCSC Part #** (the Cxxxxx number; this is what actually pins the part). .csv/.xls/.xlsx.
- CPL [PAGE] https://jlcpcb.com/help/article/pick-place-file-for-pcb-assembly : **Designator, Mid X, Mid Y, Layer (Top/Bottom), Rotation**; mm; positive rotation = counter-clockwise.
- KiCad [PAGE] https://jlcpcb.com/help/article/how-to-generate-the-bom-and-centroid-file-from-kicad : KiCad's .pos CSV headers must be renamed: Ref→Designator, PosX→Mid X, PosY→Mid Y, Rot→Rotation, Side→Layer. BOM: Reference→Designator, Value→Comment, add "LCSC Part #" field. JLCPCB itself recommends "Method 2", the Fabrication Toolkit plugin, with "Apply automatic component translations" ticked ("this fixes part rotations/positions for JLCPCB").
- Rotation offsets: KiCad's footprint zero-orientation differs from JLCPCB's tape orientation for many packages. [MEMORY: classic offenders are SOT-23 (180°), SOT-23-6, SOIC-8 (often 270°/-90°), SMA/SMB diodes and LEDs (180°), electrolytics.] Both plugins carry correction tables; always check the red-dot pin-1 preview on JLCPCB's placement review page and fix there (the preview is editable), and optionally pay $0.45 "Confirm parts placement".

### Plugins
- **Bouni "KiCad JLCPCB tools"** [PAGE] https://github.com/Bouni/kicad-jlcpcb-tools and /releases: README badges list KiCad v7, v8, v9, v10. Latest release **2026.12.10** (11 Dec 2026; adds KiCad 10 design variants, drops KiCad 6); nightlies dated 2026-12-17/18. Generates Gerbers+drill zip, `BOM-<project>.csv`, `CPL-<project>.csv`, searches the JLCPCB parts DB, assigns LCSC numbers, has a rotation-correction manager.
- **Fabrication Toolkit (bennymeg)** [PAGE] https://github.com/bennymeg/Fabrication-Toolkit and /releases: "KiCad 6+"; v5.3.0/v5.3.1 (15 May, year not shown, presumably 2026) add KiCad 10 support. Per-footprint override field `FT Rotation Offset` (fallbacks `Rotation Offset`, `RotOffset`); part-number fields `LCSC Part #`, `LCSC`, `JLCPCB Part #`, `MPN`, etc. KiCad 9 is not named explicitly on either release page but both span 6/7→10, and JLCPCB's own KiCad 9 article uses this plugin.

### Out-of-stock, pre-order, consigned
- No JLCPCB article found that states what happens when a part sells out between quote and payment: **NOT VERIFIED**. What the pages do say:
  - Parts are matched against live stock at BOM upload; a "Shortfall" flag means pick an alternative, or pre-order / global-source / consign and order once they arrive. Unresolved parts can be left unpopulated (boards ship without them). (https://jlcpcb.com/help/article/common-bom-and-cpl-matching-issues-and-explanations , [SNIPPET])
  - [PAGE, assembly T&C §4.1] if a part ends up unpopulated "because of the inventory mismatching or pick and place machine malfunction", JLC refunds the part cost, its joints and its extended fee, nothing more.
  - No automatic substitution is described.
  - [MEMORY: stock is only reserved once the PCBA order is paid; quotes do not hold stock.]
- **Pre-order** [PAGE] https://jlcpcb.com/help/article/what-is-jlcpcb-parts-pre-order-service : buy parts into a private "My Parts Lib" ahead of the PCBA order; in-stock Extended parts have no minimum, Basic and non-stock parts have minimums; final price confirmed within 48 h; parts can only be used on your assembly orders, never shipped to you. This is the way to lock the buck IC / transceiver before finalising the board.
- **Consigned** [PAGE, FAQ]: you can ship your own parts to JLCPCB. Not practical from India (export paperwork, their agent's clearance fee).

---

## Part 3: landed cost to India

### JLCPCB shipping to India [LIVE QUOTE, destination set to India, 5 bare boards]

| Method | 0.29 kg | 0.17 kg | Time | Limits |
|---|---|---|---|---|
| UPS Worldwide Express Saver | $9.11 | **$9.11** | 5-7 business days | |
| DHL Express | $24.30 | $24.30 | 2-5 business days | |
| FedEx Express | $25.50 | $25.50 | 6-7 business days | |
| E-POST (postal) | $10.39 | **$7.83** | 10-18 business days | ≤ 1.5 kg, ≤ $150, ≤ 50x30 cm |
| My DHL / My FedEx account | $2.00 | $2.00 | | |

- **No DDP option is offered for India.** For a US address the same form listed "UPS Express Saver (DDP)", "DHL Express (DDP)", "FedEx Express (DDP)" and "Global Standard Direct Line"; for India none of those appear. So duty is paid by the recipient on arrival.
- Assembled boards weigh a little more (est. 0.2-0.25 kg packed); UPS showed the same $9.11 at both 0.17 and 0.29 kg, so shipping should not change. Exact PCBA shipping quote: NOT VERIFIED (needs Gerber/BOM upload).
- [PAGE] https://jlcpcb.com/help/article/customs,-duties-and-taxes : India threshold "0 USD" (no de minimis); "All duties and taxes for international shipments are the responsibility of the customer"; India needs consignee **KYC** (government ID + address proof) uploaded to DHL India's KYC portal before clearance can start.

### Indian customs for an individual importing by courier
- **Official** [PDF read] Bengaluru International Courier Terminal FAQ, https://bangalorecustoms.gov.in/wp-content/uploads/2026/01/acc_faq_2025.pdf : "Personal imports get classified under CTH 9804. They attract total **30.98%** duty": 10% BCD on assessable value + SWS 10% of BCD + IGST 18% on (AV + BCD + SWS). Gifts (paid for by someone else): 43.96%. Documents: "KYC documents such as PAN/Aadhaar/Passport, address proof, authorization to courier, invoice". The courier files the Courier Bill of Entry. "Courier companies may levy handling or service charges separately."
- **Official** [PDF read] Bengaluru Customs FAQ 2026, https://bangalorecustoms.gov.in/wp-content/uploads/2026/02/cco_faq_2026.pdf : from 1 April 2026 the 9804 rate dropped from 20% to 10% BCD, with SWS 10% of BCD.
- If classified instead as bare PCB (HS 8534) at 10% BCD + SWS + 18% IGST the sum is the same 30.98% (third-party sources only; the 8534 BCD rate itself is **NOT VERIFIED** against the tariff, and one aggregator showed "Free"). Either way, plan on **~31% of (goods + shipping)**.
- Assessable value includes freight. Whether customs accepts JLCPCB's declared value as-is: usually yes, NOT VERIFIED.
- No de minimis for India (JLCPCB page; DHL India guide [SNIPPET]). Blog claims that "orders under ₹5,000 clear duty-free" (Zbotic) have no legal basis; small parcels sometimes slip through unassessed, especially by post, but do not budget on it.
- **CHIMS** [PAGE] https://www.lcsc.com/faqs/shipping-delivering/customs-duties-taxes : LCSC says for India "packages including chips" need a CHIMS registration certificate, plus KYC. That concerns loose ICs (HS 8542) bought from LCSC, a reason *not* to plan on ordering loose chips from LCSC to India. Whether customs ever asks this for an assembled PCBA: NOT VERIFIED (no report found).

### Courier clearance fees in India
- **DHL Express India** [PAGE] https://mydhl.express.dhl/in/en/ship/customs-services.html : Duty Tax Processing **₹1,300 or 2% of duties/taxes, whichever is higher** (for account and non-account receivers); Clearance Processing ₹1,100/shipment listed as a separate service (whether it applies to a simple courier-mode personal import: NOT VERIFIED). Page says these rates take effect 1 Jan 2027; the 2026 figures were not shown.
- **UPS India** [SNIPPET; ups.com returned Access Denied]: disbursement fee 3% of duties/taxes, **minimum ₹960** per shipment, effective 20 Sep 2026. NOT VERIFIED on the page.
- **FedEx India** [SNIPPET; fedex.com page blocked]: disbursement fee 2.5% of duty/tax or **₹960**, whichever greater, effective 5 Jan 2026. NOT VERIFIED on the page.
- **India Post (E-POST)**: [MEMORY] duty, if assessed at the Foreign Post Office, is collected by the postman with a small postal fee (order of ₹100). NOT VERIFIED.
- **Aramex**: not offered by JLCPCB for India; not researched.
- Whether 18% GST is added on top of these courier fees: assumed yes; NOT VERIFIED.
- Net effect: on a cheap parcel the courier's flat fee (≈ ₹1,000-1,500) can exceed the duty itself.

### Real-world reports from Indian hobbyists, 2025-2026
- **Reddit (r/PrintedCircuitBoard, r/IndianEngineers, r/developersIndia, r/AskElectronics): NOT VERIFIED. Reddit is blocked for both my fetch and search tools; I did not work around it.** No Reddit data point is included.
- diyaudio.com thread on JLCPCB/LCSC duties: blocked by a browser check. NOT VERIFIED.
- Yash Kudale blog, post dated 23 Feb 2025, https://www.yashkudale.com/electronics/jlc-pcbs-pcb-manufacturing-review/ : Indian buyer; ₹174 per PCB landed from JLCPCB vs ₹328 from PCB Power; shipping to India quoted "15 USD"; cheapest method with a "10-18 days" term arrived "within 14 days"; duty not mentioned.
- Zbotic (Indian reseller, competing PCB service; content reads as generic, treat with caution), 11 Mar 2026, https://zbotic.in/how-to-order-pcb-from-jlcpcb-and-pcbway-india-cost-guide/ : 8-14 days by the cheapest line to metros, DHL 4-6 days; claims small orders "routinely clear customs without duty assessment"; lists a "Global Standard Direct Line" to India that the live JLCPCB form does **not** offer today. A sister article [SNIPPET] gives "₹150 boards + ₹700 DHL + ₹0-250 customs" and, for ₹5,000-50,000 orders, "₹500-3,000 brokerage + duty".
- WHYPCB (Surat reseller that places JLCPCB-type orders for you in INR; has a commercial interest), pages dated 13 and 20 May 2026, https://www.whypcb.com/blog/jlcpcb-customs-duty-india : 10% BCD + 10% SWS + 18% IGST ≈ 30.9%; "DHL and FedEx will contact you to pay customs duty before releasing the package"; 1-5 extra business days when duty is assessed; 10-12 working days door to door via their service.
- Net: I found **one** genuine first-hand hobbyist report (Feb 2025, no duty figure) and no first-hand 2026 totals. The "several dated data points" asked for could not be met from sources I can reach.

### Restrictions / issues
- No India-specific suspension or restriction notice found on JLCPCB (searched; JLCPCB's "ships to most countries" page does not mention India). [PAGE] JLCPCB's "Account Restriction Notice" (16 Oct 2025, updated 28 Nov 2025) closes "a small number of accounts" by IP/activity risk and names no country.
- Payment: Indian cards need international transactions enabled [Zbotic; MEMORY agrees]. Bank forex markup typically 2-3.5% + GST [MEMORY].

### Estimate in INR

**Rate used: 1 USD = ₹92.39**, open.er-api.com, "last update Fri 18 Dec 2026 00:02 UTC" (https://open.er-api.com/v6/latest/USD). RBI reference rate for the day not retrieved; MSEI's mirror of RBI showed 92.91 on 27 Nov 2026 [SNIPPET]. I add 3% for card forex markup on the JLCPCB charge. Duty = 30.98% of (goods + shipping). Courier fee includes assumed 18% GST.

#### (a) 5 bare boards, 70 x 40 mm

| | Low | Likely | High |
|---|---|---|---|
| Assumption | leaded HASL, E-POST, not assessed | leaded HASL, UPS, duty + UPS min fee | lead-free, DHL, duty + DHL fee |
| PCB | $2.00 | $2.00 | $3.20 |
| Shipping | $7.83 | $9.11 | $24.30 |
| Paid to JLCPCB | $9.83 = ₹908 | $11.11 = ₹1,026 | $27.50 = ₹2,541 |
| Card markup 3% | ₹27 | ₹31 | ₹76 |
| Duty 30.98% | ₹0 | ₹318 | ₹787 |
| Courier fee (+18% GST) | ₹0 | ₹960 → ₹1,133 | ₹1,300 → ₹1,534 |
| **Total** | **≈ ₹950** | **≈ ₹2,500** | **≈ ₹4,950** |

If UPS collects duty without applying its minimum fee, "likely" falls to ≈ ₹1,400. E-POST with duty assessed ≈ ₹1,350.

#### (b) 5 boards, economic PCBA, ~30 SMD parts/board, ~18 part types, 6 Extended

Joint count per board: 15 R/C x2 = 30, 2 LEDs = 4, SOIC-8 = 8, SOT-23 = 3, SOT-23-6 = 6, inductor 2, 2 diodes 4, TVS 2, PTC 2 → 61, call it 65.
Parts cost per board is **my estimate** from typical LCSC pricing [MEMORY, not looked up]: transceiver $0.5-1.0, buck IC $0.15-0.8, inductor $0.1-0.3, TVS $0.1-0.3, PTC $0.05-0.15, ESD $0.05-0.2, diodes $0.06, R/C/LED ~$0.2 → $1.5-4.0, likely $2.50.

| Line | Low (assemble 2) | Likely (assemble 5) | High (assemble 5) |
|---|---|---|---|
| PCB x5 | $2.00 | $2.00 | $3.20 (lead-free) |
| Setup | $8.18 | $8.18 | $8.18 |
| Stencil | $1.53 | $1.53 | $1.53 |
| Extended loading 6 x $3.07 | $18.42 | $18.42 | $18.42 |
| Joints @ $0.0016 | 130 → $0.21 | 325 → $0.52 | 325 → $0.52 |
| Parts | $4.00 | $12.50 | $20.00 |
| Confirm placement | $0 | $0.45 | $0.45 |
| **JLCPCB goods subtotal** | **$34.34** | **$43.60** | **$52.30** |
| Shipping | E-POST $7.83 | UPS $9.11 | DHL $24.30 |
| Paid to JLCPCB | $42.17 = ₹3,896 | $52.71 = ₹4,870 | $76.60 = ₹7,077 |
| Card markup 3% | ₹117 | ₹146 | ₹212 |
| Duty 30.98% | ₹0 (not assessed) | ₹1,509 | ₹2,193 |
| Courier fee (+GST) | ₹0 | ₹1,133 | ₹1,534 |
| **Total** | **≈ ₹4,000** | **≈ ₹7,700** | **≈ ₹11,000** |

- "Low" assumes the postal parcel is not assessed; if it is, add ≈ ₹1,200-1,300 → ≈ ₹5,300.
- Assembling 2 instead of 5 saves only parts + joints (≈ $7.80 → ≈ ₹950 including duty). The fixed costs (setup, stencil, 6 extended fees = $28.13) dominate, so assembling all 5 is the better value: ≈ ₹1,540 per assembled board (likely case).
- Each Extended part swapped for a Basic/Preferred one saves $3.07 ≈ ₹370 landed.
- Excluded: through-hole parts (headers, OBD connector) bought locally; any JLCPCB coupon.

---

## Part 4: Indian alternatives (brief)

- **LionCircuits** (Bengaluru) [PAGE] https://www.lioncircuits.com/pcb-assembly : "No MOQ", turnkey fab + assembly, online instant quote from Gerber + BOM, "SuperRush starts at ₹2000*" with 2-day dispatch. Component-sourcing page returned 404; whether they buy from authorised distributors: **NOT VERIFIED** [MEMORY: they source from Digikey/Mouser/element14-type distributors, which means import lead time and cost for parts not stocked locally]. Actual quote for this board: NOT VERIFIED (needs login/upload).
- **PCB Power** (Gandhinagar) [PAGE] https://www.pcbpower.com/pcb-assembly : no minimum quantity, turnkey with component sourcing, instant-quote tool; lead-time options 7-10 / 10-14 / 14-18 working days; no prices on the page; sourcing origin not stated: **NOT VERIFIED**. One 2025 blog data point: bare PCB ₹328 each vs ₹174 from JLCPCB (Yash Kudale).
- **Robu.in**: has an "Online PCB Manufacturing Service" (bare boards, stencil add-on) [SNIPPET; robu.in returned 403]. SMD assembly service and prices: **NOT VERIFIED**; reviews in the snippet mention 2 weeks to a month delivery.
- Generic Indian PCBA cost per Zbotic [SNIPPET, low reliability]: setup/stencil ₹3,000-15,000, assembly ₹200-2,000 per board, bare 2-layer ₹100-500 per board. If right, a 5-board local turnkey job lands around ₹6,000-20,000, i.e. no cheaper than JLCPCB's likely ≈ ₹7,700, but with no customs step and INR/GST invoicing.
- **Bare boards + local SMD assembly**: possible (order JLCPCB bare boards ≈ ₹950-2,500 plus a JLCPCB stencil, or a local fab; hand to a local assembler). You would then have to source the SMD parts yourself in India, which is the original problem (Mouser/Digikey lead times), and one-off 5-board jobs carry the local setup fee. Looks worse than JLCPCB turnkey for this board unless a local assembler with stocked parts is already known. No specific local assembler was researched.

---

## NOT VERIFIED list (consolidated)

1. Reddit and diyaudio first-hand reports: sites blocked; no 2026 hobbyist totals found anywhere reachable.
2. PCBA quantity selector ("2 or 5") on the order form, and the exact PCBA shipping quote: need a Gerber upload. Capability table does say Economic minimum 2.
3. JLCPCB behaviour when a part sells out between quote and payment: no official statement found.
4. UPS India (₹960 min / 3%) and FedEx India (₹960 / 2.5%) fees: search snippets only. DHL ₹1,300 / 2% is from DHL's page but labelled effective 1 Jan 2027; whether DHL's ₹1,100 clearance fee also applies is unknown. GST on these fees assumed.
5. India Post handling fee for E-POST parcels.
6. BCD rate for HS 8534 in the tariff (personal-import 9804 rate of 30.98% **is** verified from Bengaluru Customs).
7. CHIMS applicability to an assembled PCBA.
8. Component prices (my estimate), Basic/Extended class and stock of the specific parts, and whether JLCPCB stocks an OBD-II J1962 male connector.
9. Rotation offsets per package (from memory; verify in JLCPCB's placement preview).
10. KiCad 9 named support on plugin release pages (range 6/7→10 is stated); JLCPCB KiCad 10 export article.
11. LionCircuits / PCB Power / Robu: prices for this board and parts provenance; Robu assembly service.
12. RBI reference rate for the day (used open.er-api.com 92.39).
13. Leaded-HASL price at exactly 70x40 (inferred $2.00), coupon effects.
