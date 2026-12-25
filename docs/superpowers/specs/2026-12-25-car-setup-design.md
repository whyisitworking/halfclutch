# Car setup: the app learns the car it is in

**Status:** plan, 2026-12-25 (D69). For the next release. Nothing is built, and no screen is drawn.

## The idea

Plug in. If the app knows the car, it just works. If it does not, a short guided setup teaches it that car. What it learns stays on the phone.

**Not in this release:** the online car list, and sharing a learned car with other owners. See "Later".

## What the user goes through

### 1. About the car
The app asks for make, model, year and fuel. It does not ask about the gearbox here: the clutch step finds that out.

### 2. The app looks at the car by itself
Parked, ignition on, engine off. It first listens, sending nothing, then takes one of three paths:

| The car | Example | What the app does |
|---|---|---|
| Sends messages on its own | Verna | Goes straight to the pedals and listens |
| Silent, but answers questions | Perhaps the Honda City (not tested) | Runs the short scan, then keeps asking whatever answered |
| Silent, and answers nothing | | Checks the plug and ignition with the user, then says it can't read this car, and stops |

A talking car gets its short scan after the parked steps.

### 3. Parked steps
Each step is shown and spoken: do it, rest, three times over. Handbrake on, engine off, unless the step says otherwise. The clutch comes first, because it settles the gearbox: pressing it means a manual, and **No clutch pedal** on that screen means an automatic. Every prompt is listed under "Everything the app asks".

| Step | Manual | Automatic | Needed? |
|---|---|---|---|
| Clutch | Yes | Answers "No clutch pedal" | Needed (manual) |
| Brake | Yes | Yes | Needed |
| Accelerator | Yes | Yes | Needed |
| Reverse | Clutch held down | Part of the selector step | Optional |
| Selector: each position it has, such as P, R, N, D | No | Brake held down throughout, ending where it started | Optional |
| Indicators, headlights, seatbelt, handbrake | Yes | Yes | Optional |
| Steering, a little each way | Engine idling | Engine idling | Optional |

- For the handbrake step, the car is on level ground with the brake pedal held.
- On a silent car the user **holds** each position for a few seconds. Asking ran at about 19 questions a second on the Verna, so 40 blocks take about 2 seconds a round.
- Any step can be skipped. If nothing is found, the app says "Your car doesn't share this here" and moves on.

### 4. First drive
The user just drives. The app gives them nothing to do and nothing to touch while the car moves.

- **Manual:** it learns the gears (below).
- **Both:** it finds road speed and engine speed among the car's own messages, by comparing them with the standard answers (`01 0D`, `01 0C`).

### 5. Confirming the gears (manual only)
The app's guess is never used until the user has confirmed it.

1. Once it has seen a gear often enough, the app says its guess aloud after a gear change: "Third."
2. At the next stop, with the car standing still, the screen asks: "Did I get the gears right?" **Yes** / **No**.
3. On No, it lists the gears it called on that stretch, and the user corrects the wrong ones. It then tries again on the next stretch.
4. A gear it has not seen enough stays "not learned yet", and is confirmed on a later drive.

An automatic skips this. The app shows no gear number for it unless the car reports one itself.

### 6. Done
A summary of what was found, what was not, and what therefore works. Setup can be reopened to redo a step.

**Quitting midway:** each finished step is saved at once. The next time that car is plugged in, the app offers to carry on from there.

## Everything the app asks

One question or instruction at a time. Whatever the car already tells it, the app does not ask. The wording is Claude's draft.

**Before starting**

| Prompt | Answers | When |
|---|---|---|
| Let Halfclutch use the adapter? | Android's own question | When Android asks |
| Switch on the ignition, but don't start the engine. | None if the car is heard; otherwise **It's on** | Always. For a start button: press it without the brake or clutch |
| Is the car parked, with the handbrake on? | **Yes** | Always |
| What car is this? | Make, model, year, fuel | New car |
| Is this your Verna? | **Yes** / **Another car** | A car that looks known |
| Carry on from where you stopped? | **Carry on** / **Start again** | Setup was left midway |

**Pedals**

| Prompt | Answers |
|---|---|
| Press the clutch all the way down. Hold the button while it's down. | **Hold** / **No clutch pedal** |
| Now the brake, the same way. | **Hold** |
| Now the accelerator, all the way down. The engine stays off. | **Hold** |

**Gearbox**

| Prompt | Answers | For |
|---|---|---|
| How many forward gears? | 4 / 5 / 6 / 7 | Manual |
| Clutch down, then put it in reverse. | **It's in reverse** / **Skip** | Manual |
| Back to neutral. | **It's in neutral** | Manual |
| Which of these does your lever or dial have? | P, R, N, D and others, ticked | Automatic |
| Foot on the brake. Move it to R. | **It's in R** / **Skip**, for each position | Automatic |
| Back to where it started. | **Done** | Automatic |

**Optional extras,** each with **Skip**, and one **Skip all of these**

| Prompt | Answers |
|---|---|
| Left indicator on. / Off. Then the right one. | **It's on** / **It's off** |
| Headlights on. / Off. | **They're on** / **They're off** |
| Fasten your seatbelt. / Undo it. | **Fastened** / **Undone** |
| Foot on the brake. Let the handbrake off. / Put it back on. | **It's off** / **It's on** |
| Start the engine, in neutral or P. | None if the engine is heard; otherwise **It's running** |
| Turn the wheel a little left. / Right. / Straight. | **Done** |

**Finishing**

| Prompt | Answers | When |
|---|---|---|
| Once more, to be sure: the clutch. Then each pedal found. | **Hold** | Always, engine off, before the steering step |
| Setup is done. Drive as usual, and I'll learn the gears. | **OK** | Manual |
| Did I get the gears right? | **Yes** / **No**, then which were wrong | At a standstill, manual |

**When something goes wrong**

| Prompt | Answers |
|---|---|
| I didn't notice anything. Was it all the way down? | **Try again** / **Skip** |
| Those two looked the same. Let's do both again. | **Hold** |
| I can't hear the car. Is the plug in and the ignition on? | **Try again** |
| The car moved. Park it to carry on. | None; it carries on once parked |
| The engine is running. Switch it off for this part. | None if heard; otherwise **It's off** |
| The cable came out. Plug it back in. | None |
| This car doesn't answer. Halfclutch can't read it. | **OK** |
| I couldn't find the clutch, so the coach stays off. Everything else works. | **OK** / **Try again** |

## How it talks

For intelligent people who don't know cars. While the app works by itself, one short phrase shows at a time and changes every few seconds, like Claude's own working words, but **each phrase is true of what the app is doing just then**. (The user's, 2026-12-25; the wording is Claude's draft.)

| While the app is | Phrases |
|---|---|
| Listening to the car | Knowing your car · Listening in · Hearing the engine's computer |
| Scanning | Finding the car's computers · Asking who's there · Seeing what each one shares |
| Watching a pedal or switch | Discovering the controls · Watching for your foot · Telling the pedals apart |
| Learning on the first drive | Learning your gears · Matching engine to road |
| Saving | Remembering your car |

- When the user must act, the phrases stop and one plain instruction takes their place, shown and spoken: "Press the clutch all the way down."
- The phrases are not spoken, and none needs reading while driving.
- A phrase never claims a result. "Hearing the engine's computer" shows only once it has been heard.
- No CAN, Mode 21 or "module" on these screens. The technical side is under Details, as in Scan.
- Nothing found is said plainly: "Your car doesn't share this here."

Considered and turned down by the user as too much: a dashboard drawing that comes to life step by step, the car as a character, and setup as a detective story.

## How it works

### Knowing that the pedal was pressed
There are two unknowns: whether the user has pressed, and which data reports it (the user's point, 2026-12-25). The user settles the first, so that the app only has to find the second.

**The user holds a button on the screen for as long as the pedal is down,** three times. The app then knows when the pedal was down and looks for data that was different just then. Hand and foot never match exactly, so it allows for a short lag at each end, to be measured at the car.

- For anything that needs a hand (selector, reverse, steering, handbrake, switches), holding is awkward. The user does it and then taps, such as **It's in reverse**.
- On a silent car the button fills while the app reads, and says when to let go.
- When nothing matches, the app cannot tell "not pressed" from "not shared". It asks once for another try, pressed all the way. If that fails too, it records "not found", never "this car does not have it".
- When two pedals match the same data, one was probably pressed by mistake. The app asks for both again.
- A wrong pedal pressed every time cannot be noticed in that step alone. The next pedal's step, and the repeat at the end, are what catch it.

### Finding what follows a pedal
A bit or byte is accepted only if it:
- changes on every hold and returns after every release;
- stays still in the rests;
- does not follow any other step (this also rules out counters and checksums).

If several fit, the app keeps them all and uses the clearest. A match is saved as "likely". It becomes "confirmed" when it passes one more press, asked for at the end of the parked steps.

For the accelerator, the rest position becomes 0 % and the floor 100 %.

### Learning the gears
Each gear has its own ratio of engine speed to road speed. With the clutch up and the car moving steadily, the readings gather around one ratio per gear.

- The highest ratio is the lowest gear. The number of gears the user gave says how many to expect.
- Counting goes wrong if a gear was never used, which is why the user confirms.
- First gear is recognised by pulling away from a standstill. Reverse is left out when its signal is known; otherwise a drive's first metres are not used.

This replaces the fixed Verna ratios in `Ticks.kt`, which stop at 4th gear.

### Where it is kept
One file per car on the phone, in the format of `verna.json`, plus the gearbox type, gear ratios and setup progress. It is data only: it never makes the app ask anything outside the allowed services.

The car is recognised by the messages it sends, or on a silent car by which modules and questions answer. Two cars of one model can look alike, so the app shows the car's name and lets the user say "Not this car".

### Safety
- Read-only, as always (D2, D52). Setup adds no new service.
- Scans and parked steps run only when parked. If road speed shows movement, or can no longer be read on a car that gave it, setup pauses.
- The user answers questions only at a standstill.

## What works after setup

| | Manual | Automatic |
|---|---|---|
| Live values, recording, scans | Yes | Yes |
| Coach | If accelerator, brake, clutch, engine speed and road speed were all found | **Not yet** |

**Why the coach is not ready for automatics:** it takes no reading without a clutch signal, and it learned only from manual drives in one Verna. It needs its own version, trained on recorded automatic drives. We have none.

**Other manual cars** can run the coach, but it has only been taught on the Verna's diesel. Its advice there is unproven until drives from another car have been judged.

If something needed is missing, the app still works with what it has and says what is off.

## Building it, in order

1. **Test at the cars, before any code.**
   - Verna: a 5-minute parked recording of the steps above, with Mark moment before each.
   - Honda City: does it answer anything at all? A short scan, engine off. Note whether it is manual or automatic.
   - An automatic, if one can be borrowed: the same parked recording, and a normal drive.
2. **Standard values for any car** (the generic driver, D55), including road speed from `01 0D`.
3. **The finder and the gear learner,** in `:core`, tested on the recordings from step 1 and the drives we already have.
4. **Draw every screen** on the website, in all states. The user approves before anything is built.
5. **Build the setup** for talking cars, then for silent ones.
6. **Try it:** the Verna as if unknown, where the result must match `verna.json`; then the City and the Baleno.
7. **A coach for automatics,** once there are automatic drives to learn from.

## Open

- **For the user:** may the release go out with setup working for automatics but the coach off for them, or should it wait for step 7?
- **For the car tests:** whether silent cars reveal the brake and clutch at all. The standard values we use do not include them, so they would have to be in the maker's own data.
- **Not planned for yet:** electric cars, hybrids, and manuals without a clutch pedal.

## Later: the online car list

Discussed on 2026-12-25 and put off by the user:
- The app downloads the whole list, so looking up a car reveals nothing. This would be its only use of the internet, which it has no permission for today.
- A new car stays "unconfirmed" until a second owner's data agrees or we have reviewed it.
- Sharing is asked for politely at the end and shows exactly what goes: never the full VIN, location or audio. Saying no costs nothing.
