# The new coach, crude first: plan

Date: 2026-12-25. Replaces the nine-task plan written the same day. **The user:** "I dont mind it speaking often. Again, Im telling you not to pre-optimize. Make it crude as hell but crazy good. Finishing touches are done at the end."

**Design:** [2026-12-25-learned-coach-design.md](../specs/2026-12-25-learned-coach-design.md). Where they differ, this plan wins.

## Now

1. **Done:** `poc/coach/coach.py`: a drive goes in, what the coach would say comes out, praise included. `page.py` makes a page of it to judge.
2. The user judges the comments on 23 December ([page](../../research/coach-says-2026-12-23.html)); the model never learned from that drive.
3. Fix what they call wrong. Repeat until it is great.
4. Put it in the app, crude: the same arithmetic and trees in Kotlin, talking through the voice that is already there. First in History's playback, with the Coach switch, so it can be heard at home; then live. The screens are D66's, once the user approves the drawing.

## At the end, not before

Limits on how often it talks, a clean `teach/` folder, a model file with versions, comparing old and new models, marking comments in the app, how lessons fit in, other phones and cars. The design covers them.

## What stays, because it is the core

- A line is said only if its words are true, checked again when it is spoken.
- It is said within 4 seconds or not at all. Braking waits for the brake to come up. "Long wait" needs 5 seconds of standing.
- A model is judged only on drives it never learned from.
