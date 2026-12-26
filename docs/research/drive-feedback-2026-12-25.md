# Feedback from the first drives with the new coach (from 2026-12-25)

The user's own words, sent from the car during breaks, on the version installed on 2026-12-25 at 20:24 (Trevor's voice, comments just above the engine; D65, D66, D70). **Only noted. Nothing here is to be acted on until the user is back and the drives are shared.**

The three recorded drives (24.7 minutes; most of the evening was not recorded) were copied from the phone on 2026-12-26 to `captures/phone-drives/shared-2026-12-26/`, which git ignores. No moment was marked in them.

## Report 1, received 2026-12-25 21:14, after about 10–15 minutes of driving

| # | The user's words | Kind | To look at in the drive |
|---|---|---|---|
| 1 | "I loved how the coach told me go to neutral instead of holding the clutch down." | Keep | Which moment and line it was |
| 2 | "I dont like that the last instruction stays on the screen long after it has been spoken." | Change | How long each one stayed |
| 3 | "I was lugging on 3rd, it told me to go to 2nd, but by that time my car already picked up speed. This is fine, but a little sooner would have been nice." | Timing | From when the engine began to labour to when the words began |
| 4 | "The graph below the engine is too mellow. In history it is much more dramatic. I would like something in between in both places." | Change, live and History | How each line is scaled |
| 5 | "I noticed that the threshold for it to detect mistakes is a little too high. I will explain later when you have access to the drives." | Open: the user will explain | The mistakes it said nothing about |

## Report 2, received 2026-12-25 23:58, phone back at the Mac

| # | The user's words | Kind | To look at |
|---|---|---|---|
| 6 | "I should have listened to you on this, the recording should start automatically and there should be a toggle for this. Otherwise I forgot to record most of my drive." | New: start recording by itself, with a switch | What was decided before; how the app can tell a drive has begun |

So most of tonight's driving was not recorded.

## What the drives show (2026-12-26)

Worked out with `python3 tonight.py ../../captures/phone-drives/shared-2026-12-26 all` in `poc/coach/`: the app's own trees and rules, run on the Mac. The number and kind of comments match each drive's page on the phone. It shows what the coach says about these drives; the app keeps no record of what was heard in the car. Times are from the start of the recording.

| Drive | Length | Comments |
|---|---|---|
| 9:03 pm | 12.2 min | 7: engine struggled (02:19, 02:34), take 2nd (04:16), matched revs (04:23), neutral (07:00, 08:00), good change (08:49) |
| 10:53 pm | 5.7 min | 2: neutral (01:03), steady (02:45) |
| 11:16 pm | 6.8 min | 3: good change (02:00, 04:02), neutral (03:51) |

1. **Neutral.** Said four times, 9.5 to 15 s after the clutch went down. In none of the four did the clutch come up before the car pulled away.
2. **Words that stay.** A comment stays until the next one and is only softened after 4.6 s (`lastLine`, `replayWords`). In the 9:03 pm drive the last one stood for the remaining 3 min 26 s; others for 158, 102 and 60 s.
3. **"Take 2nd" came late.** The press began at 04:13.4 (3rd gear, 25 km/h, about 1,000 rpm). The comment was due at 04:15.9, 2.5 s later, and the foot had left the accelerator by 04:15.5. Of the 2.5 s, 0.8 s confirms the press and 1.5 s is a fixed wait before judging (`AFTER`). The voice's own time comes on top and is not measured on the phone. The car had been in 3rd at about 1,000 rpm since about 04:06, so an earlier warning was possible.
4. **The line.** Both use the same height for the same revs (500 to 3,700). Live shows about the last 12 s, in which the revs typically move by 340 to 810, a tenth to a quarter of that height, and smooths them. History squeezes the whole drive into the same width, so every rise becomes a spike.
5. **The threshold.** Lowering it alone adds little. A comment needs 50%, and "nothing to say" must also be less likely, so below 50% that second condition decides. With it removed:

| Bar | Tonight's comments | 23 December corrections (right / debatable / not needed), never learned from |
|---|---|---|
| 50% (now) | 12 | 19 / 3 / 0 |
| 40% | 13 | 20 / 5 / 0 |
| 30% | 14 | 22 / 8 / 0 |
| 20% | 16 | 23 / 11 / 1 |

Moments it kept quiet about, for the user to judge:

| Drive | Time | What happened | Why it was quiet |
|---|---|---|---|
| 9:03 pm | 09:57 | Pulled away in 2nd at 12 km/h, about 870 rpm, 46% accelerator | 45% sure |
| 9:03 pm | 11:25 | Pressed to 44% in 2nd at 17 km/h, about 1,060 rpm | 22% sure |
| 10:53 pm | 00:00 | Clutch down for 39 s, 26 s of it standing | A wait already begun when the recording starts is not looked at |
| 11:16 pm | 05:46 | Up to 33 km/h, then the brake | 48% sure, and no line was allowed |
| 11:16 pm | 05:58 | Up to 32 km/h, then the brake again | 84% sure, but the clutch went down before the brake came up, and it speaks about braking only with both feet off |
| 11:16 pm | 06:18 | Clutch down for 25 s, 11 s of it standing | 36% sure |

Point 5 stays open until the user explains it.

## Drawn for approval (2026-12-26)

[design/auto-record-2026-12-26.html](../design/auto-record-2026-12-26.html), pictured in `design/auto-record-2026-12-26.png`, on the real 9:03 pm drive. Claude's proposals, nothing approved or built:

- **Recording starts when the car moves off,** not when the engine starts, so a warm-up at home makes no drive and Scan and Practice stay reachable. It ends as today: 60 s after the car goes silent, or with Stop. After Stop it stays stopped until the engine has been off. It would replace "Recording never starts by itself" (D64). The microphone stays off unless Mark moment is held.
- **The switch, Auto-record:** on by default, and said once. First drawn on History; the user questioned that (2026-12-26). Claude's new pick, waiting for the user: on the main screen, just above Record, while parked. It leaves while a drive is recorded and is back after Stop. D66 shows the Coach switch where the coach speaks, so this one belongs where recording starts. Also drawn: beside Coach (`design/auto-record-places-2026-12-26.png`; `auto-record-2026-12-26.png` still shows the History version). With it off, "Not recording. Press Record to keep this drive." is shown once as the car moves off.
- **The coach's words** leave 4 s after they have been said, live and in playback. Nothing takes their place.
- **One line for both:** the same height for the same revs (600 to 3,000), live over the last minute instead of 12 s, past drives averaged over 2 % of their length.
- **No dividers** (the user asked to see it, 2026-12-26): the line under the top of a page goes, as the user decided, and the lines between rows go too, on History, a drive's page and Practice, with every row's height unchanged (`design/no-dividers-2026-12-26.png`). Claude's verdict: better without, most of all on History, where each drive already ends in its own line. Weak spot: a calm drive's nearly flat line stands about as far from its own words as from the next drive. The lines between rows await the user's word.

## Balance and context (2026-12-26)

[design/balance-and-context-2026-12-26.html](../design/balance-and-context-2026-12-26.html) is now the drawing to go by; pictures: `buttons-`, `context-` and `spacing-2026-12-26.png`. It replaces the places of the switch above.

**Decided by the user:**
- The gaps between the words, the engine and the graph are balanced, and so are those between a page's top bar, title and content.
- One spacing system for the whole app, the same at every text size.
- Coach and Auto-record are toggle buttons, not small switches. Coach stands on home, also while recording, and where an old drive plays; nowhere else (not in Practice). This changes D66.
- A deeper page carries the context of the one before it. The example: pressing "Throttle control" opened a page headed only by its tip.
- A Download button beside Share on a drive's page.

**Claude's proposals, to approve:**
- The scale: 12 (belongs together), 24 (edges and headings), 36 (the next thing), measured from letter to letter. Home's big gaps: see the second round.
- A page is named by the very words that were pressed, with the page before it in small above. A tapped moment says what is coming.

**Second round, the same day. Decided by the user:**
- Coach and Auto-record both stand at the top of home. (`buttons-2026-12-26.png` shows the three places drawn before.)
- The title stands at the same height on home and on every other screen. So the coach's words move from just above the engine (D70) to the top.
- Share and Download are icons. Download saves the zip that Share sends.
- One movement between all screens: a smooth fade with a slight parallax.

**Claude's proposals, to approve:**
- Auto-record at the left, Coach at the right; Coach keeps its corner while recording and in old drives, Auto-record leaves while recording. The small status line moves from the top bar to under the title.
- The movement: the old page fades to blank paper (0.13 s), then the new one drifts in (0.3 s), the title 8 and what is under it 20, the bars not at all. The other way round going back; no sideways movement when the phone asks for less motion.
- The name of the main screen above Scan, History and Practice: "Home" or "Your car", drawn both ways for the user to choose.

Pictures: `top-bar-`, `movement-` and `home-name-2026-12-26.png`. `spacing-2026-12-26.png` and `context-2026-12-26.png` show the round before.

**Third round, the same day. Decided by the user:**
- The back arrow only fades, with no parallax.
- One gap, evenly: top bar, gap, title (and subtitle), gap, engine, gap, graph, gap, bottom bar. On other screens the content stands in the engine's place, and there is no graph.

**How it is drawn (Claude's):** the gap is worked out once from the phone's height (74 on the drawn phone, 48 on a small one) and is the same on every screen and at every text size; larger text makes the engine a little smaller instead. While an old drive plays there is no subtitle, so the lower gaps are 81. A drive's own graph counts as its content. Inside lists the 36 and 12 stay. Picture: `one-gap-2026-12-26.png`.

**Fourth round, the same day. Decided by the user:** the coach's longer comments show "action on top": what to do is the title, why is the line under it (`long-words-2026-12-26.png` shows the three ways compared). The voice still says the whole sentence.

**How it is drawn (Claude's, to approve):**
- All 36 comments are split and listed in [design/coach-lines-2026-12-26.md](../design/coach-lines-2026-12-26.md), some of them shortened. Each part fits on one line in every gear, also at the largest text size on a small phone. For that the title grows less than the rest with large text (30 to 36, or 33 on a small phone).
- The app's own messages in the drawing are split the same way. The rarer ones (adapter too old, storage full, a fault) are still to do.
- An old drive that plays now has the line under the title too, so its gaps are 74 like everywhere else, not 81.
- When a comment leaves, that line goes back to what the coach is working on.

**Approved by the user on 2026-12-26 ("Build it")** and built the same day (D71). The main screen is called Home.

To settle when building: the app must already be open, or in the background, as the car moves off.
