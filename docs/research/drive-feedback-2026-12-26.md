# The coach-first build's first drives, 2026-12-26

Two drives, recorded by themselves from start to finish (auto-record's first use in the car): 19:23, 58 minutes, and 21:15, 49 minutes. No message was lost to a gap. Kept in `captures/phone-drives/shared-2026-12-26/`. The phone had the build from before the review's fixes; the numbers below come from running the corrected code on the recordings, with all six lessons on, in Feedback.

## What the user said

1. "The coach was fine, but trying to be funny a bit. I think simple clear communication would be more engaging."
2. "I wanted more from the coach in the feedback mode. Remember, I want to be micromanaged. Don't hesitate."
3. "The top coach line goes away after a while, leaving only the subtitle. Let's just keep a simple line there when nothing is been spoken."
4. Wanted: an Android Auto app, "they wont hold the phone up there"; and eventually wireless connections.

## What the drives show

- **It spoke 122 times in 78 minutes of moving**, 1.6 a minute, of about 890 moments it judged. The longest silence was 4 min 40 s of moving (first drive, from 22:45), much of it in crawling traffic.
- **What it said was mostly right**, read beside speed, revs and pedals (Claude's reading, not the user's). Doubtful: "drop to second" at 28 to 30 km/h straight after changing up (second drive, 40:44 and 41:51), and praise for first gear at walking pace as if a mistake were put right (34:34).
- **It is late by design:** 1.5 s or more after the moment, then 3 to 4 s of words.
- **The empty title** is what D71 asked for: the words leave after 4 s. Without a title only "This drive" is left.

## Tried on these drives, not built

| | Comments | A minute of moving | Longest silence while moving |
|---|---|---|---|
| As it is | 122 | 1.6 | 4 min 40 s |
| Early cues, short lines, speaks when 40 % sure | 192 | 2.5 | 2 min 18 s |

- **Early cues:** "Take second." once the revs fall under 1,060 in third with the clutch up; "Third now." once the next gear would turn at about 1,350 or more and the foot still presses. For 9 of the 16 times it spoke of too high a gear, the cue came first, by 1.5 to 6.8 s.
- **40 % instead of 50 % sure**, on the nine marked drives, each judged by trees that never saw it: corrections 138 → 180, of which right 90 → 105, unsure 30 → 42, fine as it was 18 → 32, the opposite 0 → 1. Praise (without lifting off) 129 → 190, right 80 → 103, fine 29 → 57.
- **Left out:** "clutch up" while rolling, since below 15 km/h second gear needs the clutch, and above it the driver was mostly braking. Twenty times above 15 km/h the clutch was down for 2.5 s or more; whether that is a mistake is the user's call. "Third now" at 2,000 rpm was tried first and dropped: at 30 km/h it contradicts "take second".
- **A contradiction in the dots:** a lift can be green and the braking right after it red (first drive, 10:41 and 10:44).

Samples to judge, with Trevor: [coach-plainer-2026-12-26.html](../design/coach-plainer-2026-12-26.html).

## Android Auto and wireless

Read on Google's pages on 2026-12-26.

- **The phone's USB port is taken.** Wired Android Auto [plugs into it](https://support.google.com/androidauto/answer/6348029), and so does the adapter.
- **Wireless Android Auto needs the phone's [5 GHz Wi-Fi](https://support.google.com/androidauto/answer/6348019).** An adapter on Wi-Fi (D23) may get in its way. Not tried.
- **The coach needs little:** the two broadcast messages it reads are 200 of the 1,135 a second, about 2 KB/s packed, against 24 KB/s for the whole bus. Bluetooth LE should carry that; to be proved on the bench. D23 found Bluetooth marginal for the whole bus.
- **No [category](https://developer.android.com/training/cars) fits a driving coach.** Google lists media, messaging, calling, navigation, points of interest, "internet of things", weather, and parked apps. The nearest is internet of things: ["relevant actions on connected devices"](https://developer.android.com/training/cars/apps/iot). Whether an adapter in the car counts is not said.
- **The engine can't be drawn there:** [no animation](https://developer.android.com/docs/quality-guidelines/car-app-quality), and only navigation apps draw on the screen themselves. What is left is words and small pictures in Google's own layouts.
- **Trying it in the car** needs an install [from Google Play](https://developer.android.com/training/cars/testing); an internal test is enough. On the Mac, Google's desktop head unit does.
- **The coach's voice uses the navigation channel**, which the same quality page keeps for navigation apps. That has to change first.

## Is it still the right kind of model? (asked by the user the same evening)

All 1,490 judged moments, each scored by a model that never saw its drive (`poc/coach/curve.py`, `sooner.py`). Score from 0 to 1, not comparable with the 0.82 to 0.87 of 25 December, which were on fewer and easier moments. Always saying "fine" is right on 72% of the moments Claude was sure of.

| Taught on | Boosted trees | Small neural network |
|---|---|---|
| 2 drives | 0.38, right 69% | 0.35, right 69% |
| 4 drives | 0.57, right 76% | 0.50, right 73% |
| 6 drives | 0.66, right 79% | not tried |
| 8 drives | 0.71, right 82% | 0.64, right 78% |

- **The trees are still improving with every drive,** by less each time. The network is not catching up. It was hardly tuned; the trees were.
- **A network first taught on unjudged driving** (to foretell the next 3 s) scores the same 0.64. What it saw, handed to the trees, gives 0.72 against 0.71: no real gain.
- **Judging sooner costs accuracy:** 1.5 s after the moment 0.72; 1.0 s 0.69; 0.5 s 0.65; at the moment 0.59; a second before 0.47, where it catches 45 mistakes of 144 instead of 93.
- **Braking is the weak spot at any delay:** about 20 of 37 mistakes caught. Perhaps because nothing it hears says what is on the road.
- **All of it is measured against Claude's marks,** of one driver in one car. The user has checked those of one drive.
- **Claude's advice:** keep the trees; judge the two new drives and teach them again; use plain arithmetic for early cues; run this test again as marks are added, and change when another model wins it.

## Taught again, and built plainer (the same night)

Claude read all 893 moments of the two drives and judged them: 75 to fix, 120 good, 582 fine, 116 unsure (`mark3.py`). The trees could not be left to judge the obvious ones themselves: where they were 90% sure a moment was fine, about 5% were not.

Each drive scored by trees that never saw it, on all eleven:

| | Before the two drives | With them |
|---|---|---|
| Score, 0 to 1 | 0.674 | 0.703 |
| Right, where Claude was sure | 80% | 81% |
| Mistakes caught of 219, at 40% sure | 139 | 158 |
| ...told as mistakes: unsure, fine, really good | 53, 29, 2 | 57, 37, 1 |
| Good moments caught of 343, at 40% sure | 165 | 190 |

What the built coach says on the two drives. These trees have learned from them, so this shows how much it talks, not how right it is.

| | In the car | Now |
|---|---|---|
| Comments, 78 minutes of moving | 122 | 195 |
| Longest stretch of moving without a word | 4 min 40 s | 3 min |

- **Where it is still quiet for over a minute** (16 times), mostly nothing was judged good or bad there.
- **At first it nagged:** five comments on one high gear within 16 seconds. Now the same mistake is not named twice within 5 seconds.
- **Praise for gentle braking came late or never:** it waited for the clutch to come up. In traffic the clutch is mostly down, so it no longer waits.

**A separate review replayed all eleven drives and found 24 points.** The ones that mattered, all put right:

- **"Third now." came as the foot was lifting,** often to change or to brake. It now needs a steady foot, and on the two evening drives comes 3 times instead of 14.
- **It blamed the driver for doing as told:** "Third now.", then "You changed up, then braked." Not any more.
- **It scolded too soon:** "Take second.", and a second later "Second gear." There are now 3 seconds to change in.
- **It praised what it was correcting:** "Good, steady speed." in the gear it had just called too high.
- **"Take second." came while slowing to a stop,** and over and over. It now waits longer with the foot off, and after two in vain for a minute.

Left as it is: after a while in Passive the first words may be "Third again", though nobody heard the first. It is true, and Polish works the same way.
