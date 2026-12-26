# Coaching as a game: findings before the discussion (2026-12-26)

Nothing here is decided. It is what was found after the user asked for a more engaging coach, for the discussion with them.

## What the user asked for (2026-12-26)

1. The coach and the lessons are confusing together. The coach is the main feature, easy to reach and to configure. Lessons become its focus: several at once, no separate "everything". A tap turns one on or off; a separate button opens it.
2. More of a game: everything the driver does is marked on the timeline and judged good, bad or average. Modes of coaching: constant feedback, and "polish", which the user calls vague and wants structured.

## What the app's model can do today

On the drive of 23 December, which it was never taught (39 minutes, `poc/coach/live.py` moments, the app's own trees):

- It finds 232 moments, half of them within 6 s of the last. Its likeliest verdict: 32 bad, 142 average, 58 good. Today it says 66 of them (69 in the Python version).
- Where Claude's marks were sure (183), it agrees on 154, 84 %. Of 39 mistakes it calls 21 bad and 17 average. It called no moment bad that Claude marked good or not worth saying; 11 it called bad Claude had left unsure.
- Claude left 47 unsure. "Average" was taught as "not worth saying", not as "done averagely".
- Three more drives (25 December, 25 minutes): 94 moments, 14 bad, 73 average, 7 good. No marks to compare with.

By skill, what can be called good or bad at all:

| Lesson | Bad | Good |
|---|---|---|
| Throttle | pressing hard at low revs | nothing |
| Brakes | speeding up then braking, braking in a bend | braking gently |
| Clutch | waiting with it down | nothing |
| Gears | up too early, too high a gear, up then braking | clean change up, matched revs |
| Fuel | nothing | steady speed, rolling in gear |
| Warm-up | nothing | nothing |

In all 950 marks no press, pull or held clutch is marked good. Not found at all: moving off from standstill, stalling, a sudden lift, long idling.

## What was read

- **Feedback after against during.** 42 drivers in a simulator: real-time feedback alone did not reduce distraction; with feedback after the drive it did, with or without game elements ([IEEE THMS 2023, abstract](https://researchconnect.buffalo.edu/en/publications/gamification-of-driver-distraction-feedback-a-simulator-study-wit/), through a search result). It is about distraction, not about pedals and gears.
- **Looking at the road.** A screen with sound alerts lowered the time spent looking at the road ([Hibberd et al. 2015, abstract](https://eprints.whiterose.ac.uk/id/eprint/84910/)).
- **Constant feedback.** Often helps in complex tasks and early; may build dependence in simple ones ([Sigrist et al. 2013](https://link.springer.com/article/10.3758/s13423-012-0333-8), through a search result). Feedback only outside an accepted band fades by itself as the learner improves; the evidence is good for simple tasks, mixed for complex ones ([PMC3796837](https://pmc.ncbi.nlm.nih.gov/articles/PMC3796837) and others, through search results).
- **Praise.** Feedback after good tries often helped learning or motivation, in small studies; one found more confidence without more learning ([PMC3487418](https://pmc.ncbi.nlm.nih.gov/articles/PMC3487418)).
- **Games.** A small gain in learning on average (g = 0.26); it fails where people don't feel capable or free ([2023 meta-analysis](https://link.springer.com/article/10.1007/s11423-023-10337-7), through a search result). Streaks: strong opinions, little evidence.
- **Chess.com's Game Review** gives each move a class and is more generous with newer players ([help page](https://support.chess.com/en/articles/8572705-how-are-moves-classified-what-is-a-blunder-or-brilliant-and-more)).

## The user's answers, first round (2026-12-26)

- **Three modes, named by the user:** feedback, polish and passive. Passive: the coach is there, comments on nothing and only notes things down. (Claude's "Every move, Polish, Test drive" was turned down as unclear.)
- Driving is live, like a shooter, not slow and reflective like chess. The game must fit that. Think of a real Indian driving class.
- Marking a moment makes no sound.
- "Maybe" a long press on the Coach button opens the coach's page.
- The lesson's page stays as it is; its button turns the lesson on, and so does a press on its row in the coach's screen. A separate icon in the row opens the page.
- What would bring them back: much good feedback, genuine appreciation when they drive well, witty and constructive words when they don't, at once. Non-verbal feedback works better.

## Second round: tried on real drives

- **Putting it right:** on 23 December, 28 of the 31 bad moments that had a next one of their kind were followed by an average or good one, half within 24 s. On the three drives of 25 December, 7 of 12.
- **Repeats:** of 24 corrections said on 23 December, 19 were for something already said on that drive (10 of them "too high a gear").
- **Runs:** three or more good ones with no bad one between them: 7 times on 23 December, once in all on the three drives of 25 December. A strict streak would nearly always be broken.
- **Praise:** 45 lines on 23 December, 5 on the three of 25 December together. Ordinary drives earn little of it as the coach is taught now.
- The verdict comes about 1.5 s after the moment.

Read for it: [Forza Horizon's skill chains](https://support.forza.net/hc/en-us/articles/360022456853-FH4-Forza-Horizon-Skills-A-How-to-Guide) (skills add up, a crash loses the chain), [hit markers](https://www.pcgamer.com/games/fps/hit-markers-are-an-fps-crutch/), and Indian driving schools' own pages: [dual controls and stalling on the first day](https://drivexmotordrivingschool.com/first-driving-lesson-in-delhi/), [half clutch again and again, gears left to the teacher at first](https://www.bankbazaar.com/driving-licence/driving-classes-in-bangalore.html). No study of how Indian teachers talk was found.

## The user's answers, second round (2026-12-26)

- The phone is **mounted**, in view. No long press: the coach's page is reached from the bottom row.
- **Each moment is one coloured dot:** red bad, yellow fine, green good. Lilac later, as exceptional (they asked for a verdict).
- The dots must be denser. They asked whether several judges are the way.
- Sounds are left to Claude. The coach should sound like a **witty best friend**, actually human, not professional. It must understand Indian roads, not sound Indian. Always bring samples to judge.

## Third round: tried on real drives

- **Things done:** 9 to 11 a minute, one dot for each gear change, press of the accelerator, brake, lift of the foot, steady stretch or long clutch hold (blips of a pedal joined). Today's coach judges 58% of them on 23 December and 41% (70 of 171) on the three drives of 25 December. In the busiest minute of the 11:16 pm drive: 3 of 13.
- **Several judges** (each drive judged by judges that never saw it; 950 marks): one for everything 88% right on the marks that were sure, one per skill 89%, mistakes caught 87 and 94 of 127. No real gain. Red only when both agree: 114 reds instead of 131, 82 of them mistakes instead of 87, wrong or unsure ones 32 instead of 44.
- So the gap is in the finding, and in marks to teach from, not in the number of judges.
- **Colours:** red and green are hard to tell apart for red-green colour-blind eyes (measured 7.8 where 8 is wanted), so good sits above the line and bad below.
- **Voice samples:** [coach-voice-2026-12-26.html](../design/coach-voice-2026-12-26.html), 33 lines in Trevor's voice and two sounds. The first set was led by running jokes, and the user turned it down: "moving towards sarcasm more than content. Keep content intact. Sarcasm is subtle." The second set says what happened and what to do in every line; a repeated mistake is explained another way, one put right is told what got better, and the humour is a light touch.

Claude's proposals, not agreed: the Coach button goes Feedback, Polish, Passive, with no "off"; in Passive no dots while driving; sounds only for a mistake put right and for lilac, never for a mistake; red only when sure; lilac measured, not guessed, and taught last.
