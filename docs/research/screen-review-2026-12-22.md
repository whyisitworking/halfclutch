# What stays and what goes: every screen, 22 December 2026

Two independent design reviews of every screen, asked for by the user: one of purpose (the Intent skill: what is this for, for this driver, at this moment?), one of craft (the Impeccable skill: does it work at a glance?). Neither saw the other's verdict. Both judged the app as it will be once D58, D59 and D63 are built.

**Nothing here is decided.** These are proposals for the user. The evidence is thin in places: pictures and code, not a phone in a moving car, and one role-played user ([fresh-user-2026-12-22.md](fresh-user-2026-12-22.md)). The two after-drive sheets were judged from code only.

Checked by hand against the code: the small window shows no recording state; drives can't be deleted from the app; Stop is one tap, 12 dp from Mark moment; every lesson's example shows the same picture; the drawn health screens said "nothing stored" of parts that never answered (being corrected).

## Both reviews agree

| Screen | Goes | Stays | Changes |
|---|---|---|---|
| Parked, connected | Effort % | Engine, rpm, coolant, health line, Record | |
| Driving, recording | Effort %; the pink wash over the whole page; Scan and History | Mark moment, flags, Coach, recording time | The advice line becomes the biggest words; the engine is demoted below it |
| Small window | Effort % | Speaker, as the coach's state | Shows whether it is recording |
| Coach | "Speaks even with the coach off" | "It can't see the road" | Habit lists move behind "What it listens for"; lessons move in as the focus (D58) |
| A lesson | The paragraph that repeats the bullets; "Not practised yet" on every row | Listen, the bullets | What to do comes first; long text folded |
| After a drive | One of the two sheets | This drive / Last time table; no score | One report that names what to do, not a count |
| History | | Date, length, result line | Flags on each drive's line; deleting a drive |
| A past drive | Playing by itself on opening | Seek bar, speed line, marks | Opens on the report, at the top; the engine is secondary |
| Scans | The three-part bar on finished scans; "2 modules, 14 answers" | Steps and pause while running | A finished scan shows its result, the rest under Details; the long sweep hidden when it can find nothing |
| Unknown car's questions | | Both questions | Plainer heading |
| Other car | The frozen engine, empty graph and counters | Record, Scan | The plain sentence becomes the screen |
| Share | | Image first, preview before sending | |

## They disagree

| Question | Purpose review | Craft review |
|---|---|---|
| Stop while recording | Keep where it is; ask real drivers | Move it to the top right, away from Mark moment |
| rpm in the small window | Remove | Keep, larger |
| The line in the small window | Keep, as a sign of life | Remove, unreadable at that size |
| km/h when parked | Keep | Remove, always 0 |
| Warning lights and Scans | Merge into one "is my car fine" page | Keep the Scans list |
| Coach on a car the app doesn't know | Keep, greyed, with its reason | Remove |

## One review only

- **Purpose:** let the driver type a few words beside a mark before sending the mechanic image, since "voice note, on the driver's phone" is no use to a mechanic. Say "Not recording" while the car moves and nothing is being kept.
- **Craft:** red has eleven meanings; cut it to three (recording, heat inside the engine drawing, a fault in the car). Lesson and progress marks go to ink.

## What should move to another screen

A second pass by the same two reviewers, asked for by the user, again without seeing each other's answers.

**Both agree:**

| Thing | From | To | Why | Reopens |
|---|---|---|---|---|
| A drive's report | A sheet behind one line, on the live screen and the replay | The top of that drive's own page, with the replay below. Stop, History and the home screen all lead there | One result, one place | D56's shared sheet, D39's autoplay |
| Share for a drive | An icon on each History row; the drive itself has none | The drive's page, top right, as scans have it | You see it before you send it | |
| Scan and History while driving | The bottom row | Off the screen until parked; Coach stays | A scan can't run while moving, and History is reading | D53 |
| Recording state | Live screen only | Also the small window | With Maps in front you can't tell if the drive is being kept | D47 |
| Codes, module ids, counts, long sweep | The face of a scan | Details | Already D63 | |
| Lessons, their choice and Stop | Their own entry | Coach | Already D58 | |
| Last warning-light check | Live top bar only | Also the home screen without the adapter, always dated | The question is asked at home too | D63's "hidden without an adapter" |

**One review only:**
- **Purpose:** one page for the car behind "Scan" (latest check, Send to mechanic, Full scan, past scans); a thin recording strip on every other screen; "Next time: ..." links to Coach with that focus set; marks as a list on the drive's page.
- **Craft:** the coach's focus named under the Coach icon when parked; "What it listens for" on the general focus's own page.

**Tempting, but both say leave:** scans stay out of History (a scan is about the car, a drive about the driving); Record and Mark stay on the bottom edge; the row's free slot stays empty, since three larger targets beat a fourth item; no Settings screen.

**Order:** the drive's page comes first. The new home screen points at "last drive", and that needs somewhere to land.

## Leave alone (both)

Mark moment and its feedback; the live engine while parked; the look (paper, ink, Barlow, thin rules); the main button on the bottom edge; honest limits and no scores; the preview before sending.

## Decisions this would reopen

- **D37:** the whole screen warms with effort.
- **D39:** a past drive plays when opened.
- **D41:** effort beside the line.
- **D47:** the small window's contents (version B).
- **D53:** the row stays while recording.
- **D54:** Scans opens on its list (only if merged with Warning lights).

## Only a real drive can tell

Whether the moving engine pulls eyes off the road; whether Stop gets hit instead of Mark on a rough road; whether people forget to press Record; whether the coach is heard over road noise; whether the owner misses rpm in the small window.
