# What the coach says on the three recorded drives, 22 December 2026

Written by `CoachLinesTest` in `cardiag-app/core`, from the coach as it is in the app. To write it again after a change: `CARDIAG_WRITE_LINES=1 ./gradlew :core:test --tests '*CoachLinesTest'` in `cardiag-app/`. Do not edit it by hand.

The drives are played in order as one driver's, at the default pace (Often: a minute between lines). Times are from the start of the recording. Which wording of a point is used is chosen at random, so in the car the words differ but the points do not. The limits are first guesses.

## Drive 1797705265871

12 lines, 5 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:22 | Nice change. Right in the sweet spot. | praise | A good gear change | steady at 36 km/h, light pedal |
| 01:56 | Let the pedal up slowly. | advice | Dropping off the accelerator | gently slowing at 53 km/h, light pedal |
| 03:13 | Keep your foot off the clutch while moving. | advice | Riding the clutch | gently slowing at 39 km/h, foot off |
| 04:13 | Smooth, easing off like that. | praise | Dropping off the accelerator, mended | steady at 49 km/h, light pedal |
| 05:13 | Back there, braking earlier would be softer. | advice | Hard braking | steady at 30 km/h, light pedal |
| 06:16 | Lovely gear change, easy on the engine. | praise | A good gear change | steady at 33 km/h, light pedal |
| 07:44 | Lifting off sooner lets the car slow for free. | advice | Accelerating, then braking | gently slowing at 31 km/h, light pedal |
| 09:04 | Let the clutch up and let the engine help. | advice | Riding the clutch | gently speeding up at 36 km/h, light pedal |
| 10:17 | A slower clutch makes that change smoother. | advice | Rough gear change | gently speeding up at 32 km/h, light pedal |
| 11:39 | Nice change. Right in the sweet spot. | praise | A good gear change | gently speeding up at 22 km/h, light pedal |
| 13:16 | Nice even speed. | praise | A steady speed | steady at 30 km/h, light pedal |
| 14:20 | Next stop, let the engine slow the car first. | advice | Clutch in early before a stop | stopped for 2 s |

## Drive 1797707105762

4 lines, 1 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:39 | Back there, easing off sooner would save fuel. | advice | Accelerating, then braking | gently speeding up at 39 km/h, light pedal |
| 01:59 | Nice change. Right in the sweet spot. | praise | A good gear change | gently slowing at 52 km/h, light pedal |
| 02:59 | More space ahead means less braking. | advice | Many brake presses close together | steady at 41 km/h, light pedal |
| 04:28 | Back there, the clutch could stay up for longer. | advice | Clutch in early before a stop | stopped for 21 s |

## Drive 1797708944534

4 lines, 2 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:18 | Clutch up between gear changes. | advice | Riding the clutch | steady at 7 km/h, foot off |
| 01:18 | Easy start. Good. | praise | A gentle pull-away | steady at 27 km/h, light pedal |
| 02:35 | Next stop, let the engine slow the car first. | advice | Clutch in early before a stop | stopped for 4 s |
| 03:35 | Lovely stop, soft right to the end. | praise | A soft stop | stopped for 2 s |

## Before and after

Before is the coach up to commit 0bbeeee, from its golden files.

| Drive | Often before | Often now | of it praise | Rare before | Rare now |
|---|---|---|---|---|---|
| 1797705265871 | 7 | 12 | 5 | 1 | 2 |
| 1797707105762 | 2 | 4 | 1 | 0 | 1 |
| 1797708944534 | 4 | 4 | 2 | 1 | 1 |
| Together | 13 | 20 | 8 | 2 | 4 |

## Each point

Found and chances are over the three drives, and the points the coach had before are found as often as before. A point can be found and not said: another was said less than a minute before, no quiet moment came while it was fresh, or a fault about the same thing took the praise back.

| Point | Kind | Found | Chances | Said before | Said now |
|---|---|---|---|---|---|
| Clutch held down while waiting | advice | 3 | 4 | 0 | 0 |
| Riding the clutch | advice | 28 | 84 | 8 | 3 |
| Slipping the clutch with power | advice | 0 | 58 | 0 | 0 |
| Straining at low revs | advice | 0 | 90 | 0 | 0 |
| Revving a cold engine | advice | 0 | 0 | 0 | 0 |
| Clutch in early before a stop | advice, a little later | 3 | 3 | 2 | 3 |
| Accelerating, then braking | advice, a little later | 24 | 72 | 2 | 2 |
| Hard braking | advice, a little later | 4 | 44 | 0 | 1 |
| Rough gear change | advice, a little later | 3 | 52 | 1 | 1 |
| Long idling | advice, a little later | 0 | 2 | 0 | 0 |
| Dropping off the accelerator | advice | 9 | 137 | lessons only | 2 (1 as praise for mending it) |
| Slowing down with the pedal pressed | advice | 2 | 13 | lessons only | 0 |
| A good gear change | praise | 42 | 52 | new | 4 |
| Changing up late | advice | 0 | 52 | new | 0 |
| Lifting off early | praise | 5 | 47 | new | 0 |
| Coasting in gear | praise | 3 | 3 | new | 0 |
| Coasting out of gear | advice | 0 | 4 | new | 0 |
| A steady speed | praise | 3 | 3 | new | 1 |
| Pedal up and down at a steady speed | advice | 0 | 26 | new | 0 |
| Many brake presses close together | advice | 1 | 32 | new | 1 |
| A soft stop | praise | 5 | 5 | new | 1 |
| Stopping with a jerk | advice | 0 | 5 | new | 0 |
| A gentle pull-away | praise | 1 | 2 | new | 1 |
| A quick pull-away | report only | 0 | 2 | new | 0 |
| Idling to warm up | advice | 0 | 0 | new | 0 |
| Resting the turbo after hard work | reminder | 0 | 7 | new | 0 |
| A fast bend | report only | 0 | 5 | new | 0 |
| Braking in a bend | report only | 0 | 5 | new | 0 |
| A long stretch with nothing to correct | praise | 0 | 0 | new | 0 |
| Better than your last drive | praise | 0 | 0 | new | 0 |

Lifting off early was found five times and never said. Three times the same slowing also had a fault, braking hard or holding the clutch down, so the praise was dropped. Twice another line had been said less than a minute before.

## Never found on these drives

- **Slipping the clutch with power:** 58 chances. As before.
- **Straining at low revs:** 90 chances. As before.
- **Revving a cold engine:** 0 chances. The engine was warm on all three drives.
- **Long idling:** 2 chances. As before.
- **Changing up late:** 52 chances. Two changes were above the easy band, both with the pedal near half way, which is not a light pedal. Needs a real drive.
- **Coasting out of gear:** 4 chances. Every long roll was in gear.
- **Pedal up and down at a steady speed:** 26 chances. Needs a real drive: no speed held steady had the pedal swinging this much.
- **Stopping with a jerk:** 5 chances. Too few stops from speed to say more. Needs a real drive.
- **A quick pull-away:** 2 chances. Only two pull-aways from a full stop in all.
- **Idling to warm up:** 0 chances. Every recording began with the car warm and already moving. Needs a cold morning.
- **Resting the turbo after hard work:** 7 chances. The hardest pull lasted about seven seconds. Needs a long climb or a fast road.
- **A fast bend:** 5 chances. Few real bends on these roads. Needs a real drive.
- **Braking in a bend:** 5 chances. Few real bends on these roads. Needs a real drive.
- **A long stretch with nothing to correct:** 0 chances. Ten minutes on the move without a single fault: the clutch, or braking straight after the accelerator, comes up every minute or two.
- **Better than your last drive:** 0 chances. Needs ten chances in both of two drives running, and a clear gain.

## Limits changed after the first run, once

- **Coasting in gear** counts from 2.5 s instead of 3, the same length as for lifting off early, so one roll is not judged by two bars. Found went from 1 to 3.
- **A pedal swing** is 15 % instead of 10, for a steady speed and for the restless pedal alike. 15 % is what the coach already calls a steady foot when it decides whether it may speak. Steady speeds found went from 2 to 3, restless pedals from 6 to 0.
