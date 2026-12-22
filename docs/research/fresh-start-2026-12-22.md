# Starting again: what each screen needs, 22 December 2026

Written at the user's request with past decisions set aside. **Proposals only.** The live screen can be played with in [live-lab-2026-12-22.html](../design/live-lab-2026-12-22.html).

## One idea for the whole app

Every screen answers one question, in one sentence, in the same place at the top. Everything else on the screen supports that sentence or goes.

| Screen | Its question | The sentence (example) | Under it | Goes |
|---|---|---|---|---|
| Live | What should I know now? | "No engine problems." or the coach's words | The engine, its thin moving line, the row | "Engine speed", "Effort", "Connected", pipe labels, every number; coolant becomes a sentence only while cold or too hot |
| Away from the car | How are things? | "Last drive went well. One thing to work on." | Last drive, last check with its date | The grey engine, dashes |
| Coach | What are we working on? | "Fuel-saving habits." | The skills to pick from, voice on or off | The levels, the habit lists |
| A skill | What do I do? | "Lift off early and let the car slow itself." | Listen, Work on this, more below | The wall of text |
| History | Which drive? | None: it is a list | Date, how it went, length | The share icon on every row |
| A drive | How did it go? | "Two things went well. Try changing up earlier." | Marked moments, play, share | Playing by itself |
| Scan | Is the car fine? | "No engine problems. 3 parts not checked." | Send to mechanic, past scans, Details | Module codes, counts, modes, the long sweep |
| A car it can't read | What can I do here? | "I can record this car, but can't read it yet." | Record, Scan | The frozen engine, messages, types, errors |
| Small window | Still recording? | The coach's words | Recording time | Engine speed, effort, the line |

**Why the numbers go.** The dashboard already shows them. See the next section for how this was reached.

## Which numbers are interesting (in discussion, 22 December 2026)

The user: one number alone looks odd, and coolant temperature is nothing to act on.

**Correction.** "60 standard values" was wrong. Of 59 the engine listed in the scan of 2026-12-22, **31 came back empty** (`0165` onwards: one byte, 00, which means nothing is behind it). Among them are boost, exhaust temperature and the particulate filter, which the TIMELINE and earlier notes say the car offers. 28 carry something, and several of those are settings, not measurements. The car does not list fuel rate, fuel level, oil temperature or outside temperature. All of this was read with the engine off, so check once with it running.

**The 17 "types"** the app counts are kinds of message, not values. The app reads 3 of the 17 (316, 329, 545), for 8 values. What the other 14 carry is not known.

| Candidate | Can it be had? | Verdict |
|---|---|---|
| Gear | Yes, now: revs divided by speed fall into clear groups (about 28, 40 and 70 rpm per km/h on the drives). Which is 3rd and which is 4th is inferred | Show |
| Km per litre, now | Perhaps: from air flow (`0110`) and air-to-fuel ratio (`0124`), both listed. Needs a check with the engine running, and stays an estimate | Show if it proves right |
| Distance coasted on no fuel | Yes, now: 1.4 of 7.3 km on the longest sample drive | Report, and "Free / coasting" in place of km per litre |
| Turns of the engine this drive | Yes, now: 19,555 on the same drive | Report, for fun |
| Fuel pressure (`0123`) | Listed; engine running not checked | Report, for fun, if it reads right |
| Coolant | Yes | Only as a sentence, while cold or too hot |
| Road speed | Yes | No: it is on the dashboard |

~~Proposed under the engine: gear, revs, km per litre.~~ Turned down by the user: hard to work out, and different in every car. That gives a rule for the live screen: **show only what any car can tell without a calculation.** Every petrol or diesel car reports its revs.

The revs alone, centred under the engine, were tried next. The user: every dashboard shows them, but leaving the space empty looks weird. Two designers were asked, separately. **Both say no number.** One would lengthen the engine and set it lower. The other would put back the moving line of engine speed, with no number and no label.

**Chosen by the user: the line.** The dashboard shows the revs now, but not the last few seconds; a flag lands on the line at Mark moment, so you see what you marked; and any petrol or diesel car can draw it. Thin, in ink, no red. It undoes this document's own proposal to drop the line from the live screen, which was Claude's, not the user's. Weak spot: parked, it is almost flat. If it draws the eye on a real drive, take it out and use the longer engine.

## Sizes that never move

- The engine's size comes from the phone and its text setting. Nothing said or measured changes it.
- The sentence has a fixed space. It starts at 30 and shrinks until it fits.
- Each number has a fixed column, wide enough for five digits.
- Checked at normal, large and largest text, on 390 × 844 and 360 × 640, with a 15-word sentence and 12,480 rpm.

## Record

An icon at the right end of the row, nearest the driver in a right-hand-drive car (the user's choice). Tapped, it opens into the whole row with the **Pen**, chosen by the user from three animations:

1. The red dot leaves Record and runs left, drawing a line along the foot of the row. Each icon goes as the dot passes it.
2. The line swells upwards into the bar while the dot rises and becomes Stop, at the left end.
3. The rest appears. From the left: Stop, Mark moment, the time, the recording light.

It takes 680 ms (820 in the first version) and closes a little faster, running backwards. A tap half way turns it round. With animations off it only fades. The place where Record was becomes part of Mark moment, and takes no taps until the bar is open, so a double tap neither stops the recording nor marks a moment. In Compose: one `Animatable` from 0 to 1 read only while drawing, so nothing is laid out again.

The hint is now "Hold to speak": the longer one ran into the time after 100 minutes on a small phone. A left-hand-drive car would want the row mirrored; not planned.

**The weak spot:** a small icon is easier to forget. Starting by itself with the coach on was offered and turned down: the user presses Record.

## The coach has too little to say

Measured on the three recorded drives (27 minutes):

| | Said today | Room for |
|---|---|---|
| Rare (the default) | 2 lines | 45 calm moments at least 20 s apart |
| Often | 13 lines, 8 of them the same clutch remark, no praise | |

So speaking more often is not enough: it would repeat itself. It needs more points. Today it has 14, of which 4 are only for lessons.

**New points, from signals the app already reads.** Counts are from the three drives, by a quick script with first-guess limits, so they show what is possible, not what is right.

| Point | Example | Found |
|---|---|---|
| Good gear change (praise) | "Nice change. Right in the sweet spot." | 42 |
| Coasting in gear (praise) | "Good. That stretch used almost no fuel." | 9 |
| Changing up late | "You could change up sooner." | 7 |
| Steady cruise (praise) | "Smooth and steady." | 6 |
| Many brake taps | "Lots of braking. A bigger gap helps." | 6 |
| Soft stop (praise) | "Lovely stop." | 4 |
| Gentle pull-away (praise) | "Easy start. Good." | 3 |
| Changing up too early | "A little more revs before you change." | 1 |
| Coasting out of gear | "Stay in gear to coast. It saves more." | 1 |
| Jerky last metre of a stop | "Ease off the brake just as you stop." | 0 |
| Quick pull-away | "Gentler starts save the most fuel." | 0 |
| Long braking downhill | "A lower gear can hold the speed." | 0 |
| Fast cruising | "A little slower saves a lot here." | 0 |

**Not measured yet:** accelerator going up and down at a steady speed; brake and accelerator together; braking inside a bend; fast bends; rolling away in the wrong gear; letting a hard-worked turbo idle before switching off; driving off gently instead of idling when cold; skipping a gear well; lifting off early before a stop (praise); better than your last drive (praise); a clean ten minutes (praise).

That makes 24 new points, 38 in all.

**How often, proposed:** up to one line a minute when there is something new to say; the same point not again for five minutes and at most three times a drive, then it waits for the report; about half praise; never while braking, turning, changing gear or pulling hard, as today.

**Limits:** the coach can't see the road, so it never says why you braked. The clutch and brake signals are still "likely" until the parked pedal test. No limit should be trusted until it has been tried on a real drive.
