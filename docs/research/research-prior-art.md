# What others have built (searched 2026-12-20)

Project facts come from READMEs and store listings, not from using the products. Stars and views are as of 2026-12-20.

**Finding:** connecting Claude to a car is common. Every part of Cardiag exists somewhere; no single product was found with the whole chain (whole-bus phone recording, mark with spoken note, LLM study, technician report, check after service, read-only).

## Closest

| Project | What overlaps | What differs |
|---|---|---|
| [car-diag](https://github.com/dotGiff/car-diag) | Claude Code, logged drives, cabin voice notes lined up with data, reports, check after repair | Laptop or Pi; polls through an OBD adapter; can clear codes |
| [OmniScan](https://github.com/naryzach/OmniScan) | Android, one big Mark button, hold to talk | No LLM seen; not tried on a real car; can clear codes |
| [Obdy](https://github.com/acdcteam15-prog/Obdy) | Android, "Mark symptom now", own LLM key, mechanic report, raw CAN monitor | Filters to 4 ids so Bluetooth keeps up; can clear codes |
| [CAR-OBD-Dashboard-AI](https://github.com/navyansh1/CAR-OBD-Dashboard-AI) | Indian; Hyundai Creta 1.6 petrol; read-only; Mode 21/22/1A; decodes by correlation | macOS; no driver marks seen. Its [video](https://www.youtube.com/watch?v=nuol8my7l2g) has 484,000 views |
| [OBDAI](https://play.google.com/store/apps/details?id=com.ontarioanalytics.obdai) | Recorded drives, return to the moment of the symptom, AI, mechanic report | Paid; can clear codes; no mark button found |
| [AI ELM](https://aielm.online/en) | Drives with markers, CSV, connects to Claude | Can clear codes; works with ELM327 |
| [CSS Electronics](https://www.csselectronics.com/pages/can-bus-data-analysis-ai-llm-claude) | Raw CAN logs studied by Claude | Aimed at engineers and fleets |

The mark button is not new: Hyundai/Kia's own GDS dealer tool has a trigger that keeps the previous ten minutes ([newsletter copy](https://freemen.su/inst/hyundai_kia_gds_vci_info_manual.pdf)).

## Useful to us

- **Mode 21 hypotheses, not facts.** [DPF Sentinel](https://github.com/vitorhpsousa/DPFSentinel-ESP32-S3/blob/HEAD/docs/pids.md) (GPL-3.0, 2014 ix35 1.7 CRDi, D4FD) decodes `2103` (needs 75 bytes; ours is 75) and `211B` (ours answers with two data bytes). [OBDb](https://github.com/OBDb/Hyundai-i30) (CC-BY-SA-4.0) has Mode 21 definitions for the i30. Most `2103` fields lie past byte 34, where the clone stops. Check the licences before copying anything.
- **Give the LLM computed features and plots, not raw rows:** [1](https://arxiv.org/html/2608.05921), [2](https://arxiv.org/html/2410.05440v3).
- **Technicians dislike being told the answer** ([1](https://www.motorbiscuit.com/chatgpt-car-repair-mechanic/)); a clear note of symptoms is better received ([2](https://www.motorbiscuit.com/driver-leaves-google-ai-overview-notes-mechanic-reddit)).
- **"ELM327 cannot read long blocks" is not true in general.** It is true of our clone.
- No independent test of LLM diagnosis against confirmed repairs on real cars was found.

## Gaps in the search

Reddit, X and Team-BHP could not be opened; Instagram, TikTok and LinkedIn barely appeared. No competing app was installed.
