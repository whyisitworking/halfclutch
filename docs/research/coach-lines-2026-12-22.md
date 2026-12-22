# What the coach says on the three recorded drives, 22 December 2026

Written by `CoachLinesTest` in `cardiag-app/core`, from the coach as it is in the app. To write it again after a change: `CARDIAG_WRITE_LINES=1 ./gradlew :core:test --tests '*CoachLinesTest'` in `cardiag-app/`. Do not edit it by hand.

The drives are played in order as one driver's, an hour apart, at the default pace (Often: a minute between lines). Times are from the start of the recording. Which wording of a point is used is chosen at random, so in the car the words differ but the points do not. The limits are first guesses.

## Drive 1797705265871

12 lines, 5 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:22 | Ease off the accelerator slowly. | advice | Dropping off the accelerator | steady at 36 km/h, light on the accelerator |
| 01:56 | Nice change. Right in the sweet spot. | praise | A good gear change | gently slowing at 53 km/h, light on the accelerator |
| 03:13 | The clutch lasts longer with your foot off it. | advice | Riding the clutch | gently slowing at 39 km/h, foot off the accelerator |
| 04:13 | Smooth, easing off the accelerator like that. | praise | Dropping off the accelerator, mended | steady at 49 km/h, light on the accelerator |
| 05:13 | Back there, braking earlier would be softer. | advice | Hard braking | steady at 30 km/h, light on the accelerator |
| 07:14 | Smooth change. The engine likes that. | praise | A good gear change | gently speeding up at 34 km/h, light on the accelerator |
| 08:14 | Off the accelerator sooner, and the car slows for free. | advice | Accelerating, then braking | steady at 50 km/h, light on the accelerator |
| 09:33 | Let the clutch up and let the engine help. | advice | Riding the clutch | gently speeding up at 39 km/h, light on the accelerator |
| 10:40 | A slower clutch makes that change smoother. | advice | Rough gear change | gently speeding up at 26 km/h, light on the accelerator |
| 11:58 | Smooth change, nicely done. | praise | Rough gear change, mended | gently speeding up at 25 km/h, light on the accelerator |
| 13:00 | Good change, just the right revs. | praise | A good gear change | steady at 28 km/h, light on the accelerator |
| 14:20 | Next stop, let the engine slow the car first. | advice | Clutch in early before a stop | stopped for 2 s |

## Drive 1797707105762

5 lines, 2 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:39 | Try easing off the accelerator a little earlier. | advice | Accelerating, then braking | gently speeding up at 39 km/h, light on the accelerator |
| 01:59 | Neat change, quick and smooth. | praise | A good gear change | gently slowing at 52 km/h, light on the accelerator |
| 02:59 | Behind another car, more space means less braking. | advice | Many brake presses close together | steady at 41 km/h, light on the accelerator |
| 04:28 | Clutch up a little longer when you slow down. | advice | Clutch in early before a stop | stopped for 21 s |
| 07:22 | Nice, you eased off the accelerator before braking. | praise | Accelerating, then braking, mended | stopped for 138 s |

## Drive 1797708944534

4 lines, 2 of them praise.

| Time | Words | Kind | Point | The car then |
|---|---|---|---|---|
| 00:18 | After a gear change, bring the clutch fully up. | advice | Riding the clutch | steady at 7 km/h, foot off the accelerator |
| 01:18 | Lovely gear change, easy on the engine. | praise | A good gear change | steady at 27 km/h, light on the accelerator |
| 02:35 | Back there, the clutch could stay up for longer. | advice | Clutch in early before a stop | stopped for 4 s |
| 03:35 | Nice and soft at the end there. | praise | A soft stop | stopped for 2 s |

## Before and after

Before is the coach up to commit 0bbeeee, from its golden files.

| Drive | Often before | Often now | of it praise | Rare before | Rare now |
|---|---|---|---|---|---|
| 1797705265871 | 7 | 12 | 5 | 1 | 2 |
| 1797707105762 | 2 | 5 | 2 | 0 | 1 |
| 1797708944534 | 4 | 4 | 2 | 1 | 1 |
| Together | 13 | 21 | 9 | 2 | 4 |

## Each point

Found and chances are over the three drives. A point can be found and not said: another was said less than a minute before, no quiet moment came while it was fresh, or a fault about the same thing took the praise back.

| Point | Kind | Found | Chances | Said before | Said now |
|---|---|---|---|---|---|
| Clutch held down while waiting | advice | 3 | 4 | 0 | 0 |
| Riding the clutch | advice | 28 | 84 | 8 | 3 |
| Slipping the clutch with power | advice | 0 | 58 | 0 | 0 |
| Straining at low revs | advice | 0 | 90 | 0 | 0 |
| Revving a cold engine | advice | 0 | 0 | 0 | 0 |
| Clutch in early before a stop | advice, a little later | 3 | 3 | 2 | 3 |
| Accelerating, then braking | advice, a little later | 24 | 72 | 2 | 3 (1 as praise for mending it) |
| Hard braking | advice, a little later | 4 | 44 | 0 | 1 |
| Rough gear change | advice, a little later | 3 | 52 | 1 | 2 (1 as praise for mending it) |
| Long idling | advice, a little later | 0 | 2 | 0 | 0 |
| Dropping off the accelerator | advice | 9 | 137 | lessons only | 2 (1 as praise for mending it) |
| Slowing down with the accelerator pressed | advice | 2 | 13 | lessons only | 0 |
| A good gear change | praise | 42 | 51 | new | 5 |
| Changing up late | advice | 0 | 48 | new | 0 |
| Lifting off early | praise | 4 | 47 | new | 0 |
| Coasting in gear | praise | 3 | 3 | new | 0 |
| Coasting out of gear | advice | 0 | 4 | new | 0 |
| A steady speed | praise | 3 | 3 | new | 0 |
| Accelerator up and down at a steady speed | advice | 0 | 26 | new | 0 |
| Many brake presses close together | advice | 1 | 32 | new | 1 |
| A soft stop | praise | 4 | 5 | new | 1 |
| Stopping with a jerk | advice | 0 | 5 | new | 0 |
| A gentle pull-away | praise | 1 | 2 | new | 0 |
| A quick pull-away | report only | 0 | 2 | new | 0 |
| Idling to warm up | advice | 0 | 0 | new | 0 |
| Resting the turbo after hard work | reminder | 0 | 7 | new | 0 |
| A fast bend | report only | 0 | 5 | new | 0 |
| Braking in a bend | report only | 0 | 5 | new | 0 |
| A long stretch with nothing to correct | praise | 0 | 0 | new | 0 |
| Better than your last drive | praise | 0 | 0 | new | 0 |
