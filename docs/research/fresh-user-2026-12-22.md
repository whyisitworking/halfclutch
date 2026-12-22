# Fresh-user study: "Priya", 2026-12-22

One simulated non-technical participant, six sessions, on the Android emulator (`emulator-5554`) with a debug build of `cardiag-app` and the stage (`StageActivity`) standing in for the adapter and the car. A role-played study: one simulated participant, no real person. Treat it as a list of likely problems to check with real people, not as evidence of how people behave. Screenshots are in [fresh-user-2026-12-22/](fresh-user-2026-12-22/), shrunk to half size (540×1212).

## Summary (for a busy product owner)

1. **Priya never found out whether her car is OK.** That was the main thing she wanted. No screen says "no problems found", nothing mentions the check engine light, and the scan's result ("2 modules · 14 answers") told her nothing. **Blocker.**
2. **The scan scared her and then didn't pay off.** It took about 3 minutes on a running engine, said "Nothing is sent to the car until you do", showed raw codes (7E0, 7D0, Mode 21, Mode 22, 0000 to FFFF), and the only thing she could do with the result was share a `.zip` her mechanic can't open. **Blocker** for "show the mechanic something".
3. **"Helps you drive better" didn't happen.** She chose a lesson, drove and recorded, and afterwards nothing on any screen told her how she'd done. The lesson went back to "Chosen for the next drive". (Some of this may come from the stage; see the facilitator notes.) **Major.**
4. **Two permission pop-ups came up while she was driving** (microphone, then notifications) as soon as she tapped Record. She took the microphone one as "is it recording the kids?" and allowed it only once. She refused notifications. **Major.**
5. **What worked:** the plain "Connected / Not connected", the big Record button, "Mark moment" turning into "Moment saved" with a flag on the graph, the friendly lesson titles ("Fuel-saving habits"), and "Watch a sample drive" as a no-risk try-out.
6. **The engine drawing** looked impressive, but she couldn't read it. "Effort %", "rpm", "°C coolant" and "Pulling / Working hard / Cruising" were mostly noise to her.
7. **Would she keep it?** Probably not after the first week. "It's pretty and it's clearly clever, but I still don't know if my car is fine. I'd keep it if it told me that in one line."

## Setup (facilitator)

- Built with `./gradlew :app:assembleDebug`, installed with `install -r` on `emulator-5554` only, then `pm clear dev.cardiag` for a true first run.
- Session 1: started from the launcher with no adapter.
- Sessions 2 and 4 (parked): stage with `--ef speed 2 --ez answers true`. A board that can ask, on a parked car that answers a scan; the road speed is forced to 0.
- Session 3 (driving): stage with `--ef speed 2` only, because `answers` forces speed to 0 and so can't show a drive.
- Session 5: the app force-stopped and reopened from the launcher, no adapter (standing in for "later, at home").
- Session 6: free exploration, plus `--ez stranger true` once (a different car).
- Priya's permission choices: microphone "Only this time", notifications "Don't allow".

---

## Session 1: first open at home, no plug in the car

**Goal:** "What is this app? What will it do for me?"

| Step | Screen | What happened |
|---|---|---|
| 1 | [s1-01-first-open](fresh-user-2026-12-22/s1-01-first-open.jpg) | Grey engine drawing, "Not connected", dashes for rpm / km/h / °C coolant, "Plug in the adapter to wake the engine. Then switch on the ignition." Scan, History, Lessons, Coach, "Watch a sample drive". |
| 2 | [s1-02-sample-drive](fresh-user-2026-12-22/s1-02-sample-drive.jpg), [s1-03](fresh-user-2026-12-22/s1-03-sample-later.jpg) | She tapped "Watch a sample drive". Pistons moving, colours, "Effort 36 %", "800 rpm, 5 km/h", "Cruising." |
| 3 | [s1-04-record-tapped](fresh-user-2026-12-22/s1-04-record-tapped.jpg) | She tapped Record on the sample. It said "Recording 00:01"; the button became "Mark moment / Hold to say what happened" plus a square. |
| 4 | [s1-05-stopped](fresh-user-2026-12-22/s1-05-stopped.jpg) | She tapped the square. "Saved, 00:05". |
| 5 | [s1-07-lessons](fresh-user-2026-12-22/s1-07-lessons.jpg) | Back, then Lessons. A list of six lessons, each "Not practised yet". |
| 6 | [s1-08-lesson-fuel](fresh-user-2026-12-22/s1-08-lesson-fuel.jpg) | She opened "Fuel-saving habits": a long block of text plus a "Listen, about 1 min 40 s" button. |
| 7 | [s1-09-practise-tapped](fresh-user-2026-12-22/s1-09-practise-tapped.jpg) | She tapped "Practise on the next drive". She landed back on the home screen with no confirmation. |
| 8 | [s1-10-scan-noplug](fresh-user-2026-12-22/s1-10-scan-noplug.jpg), [s1-11-history](fresh-user-2026-12-22/s1-11-history.jpg) | Scan: "Plug in the adapter to start a scan", button greyed out. History: "Sample, today, 12:04 pm, 6 s". |

**Priya, thinking aloud:**

- (Home) "Okay, a drawing of… an engine? Those are the pistons, I think. 'Plug in the adapter to *wake the engine*'. Will the plug start my car? That's a strange thing to say. Then 'switch on the ignition', fine, that I know. What's rpm? km/h I know. Coolant is the water thing."
- "There's no line telling me what this app is *for*. My friend said it tells you what's wrong with the car. Where's that?"
- (Sample drive) "Oh, it moves, nice. But what am I watching? 'Cruising' at 5 km/h? That's not cruising, that's the school gate. 'Effort 36 %', whose effort, mine?"
- (Record) "Record. Is it recording a video? It says Recording, but nothing is being filmed. I'll stop it."
- (Lessons) "*This* I understand. Throttle, brake, fuel-saving, clutch. Fuel-saving, yes please, diesel is so expensive."
- (Lesson text) "Too much to read. 'Sixteen hundred and two and a half thousand revs', I don't know what revs I'm at. I'll press Listen some other time."
- (Practise tapped) "I pressed it and it just went back. Did it take it? I don't know if I've signed up for something."
- (Scan) "'Scan', I'd guess that checks the car. It says to plug in. Okay, that makes sense."

**Confusions**

- **Major.** No one-line answer to "what is this app for". The home screen is all instruments, no purpose.
- **Major.** "Wake the engine" reads as if the plug turns the car on. That alarmed her a little.
- **Minor.** "Cruising" at 5 km/h in the sample drive. The label contradicted what she could see.
- **Minor.** "Practise on the next drive" gave no feedback when tapped.
- **Minor.** Record on a *sample* drive saved a 6-second "Sample" entry to her History, which she took as clutter.

**Expected vs what happened:** she expected a "health check" button and a plain summary of what the app does. She got a live dashboard with nothing to show.

---

## Session 2: in the car, plugged in, engine idling

**Goal:** "Is it working? What is it telling me?"

| Step | Screen | What happened |
|---|---|---|
| 1 | [s2-01-plugged-in](fresh-user-2026-12-22/s2-01-plugged-in.jpg) | The app was still on History from last time, and nothing showed that the adapter had connected. |
| 2 | [s2-02-home-connected](fresh-user-2026-12-22/s2-02-home-connected.jpg), [s2-03](fresh-user-2026-12-22/s2-03-home-connected-later.jpg) | Back to home: "Connected", the drawing in full colour, "2,110 rpm, 0 km/h, 92 °C", "Idling, steady." |
| 3 | [s2-04-coach-tapped](fresh-user-2026-12-22/s2-04-coach-tapped.jpg) | She tapped Coach (a speaker with an X). A sheet opened: Coach switch off, "Lesson: Fuel-saving habits", Stop the lesson, Silent / Rare / Often, a list of habits. |
| 4 | [s2-05-coach-on](fresh-user-2026-12-22/s2-05-coach-on.jpg) | She switched Coach on. |

**Priya:**

- "Connected, okay good, something's working. Engine is moving in the drawing. 'Idling, steady', fine, it's standing still."
- "But is my car *okay*? It doesn't say. No green tick, nothing. The check-engine light isn't on in my car, does the app know that?"
- (Coach) "The speaker had a cross, so I thought it was muted. Coach, a voice? Good, I can't look at the phone while driving. The switch is off, so I'll turn it on. 'The lesson speaks on this drive even with the coach off or silent', so what does the switch do then? 'It can't see the road', okay, honest."
- "'Riding the clutch', I know that one, my husband says I do it. 'Slipping the clutch with power'? 'Straining at low revs'? Not sure."
- "Good, it remembered the fuel lesson I pressed at home. So that button *did* work."

**Confusions**

- **Blocker for this goal.** There is no health status at all. "Connected" only means the plug is working, not that the car is fine.
- **Major.** The Coach switch against "the lesson speaks even with the coach off": two controls that seem to fight each other.
- **Minor.** The muted-speaker icon reads as "the sound is off" more than as "Coach".
- **Minor.** "Effort %" was unexplained.

---

## Session 3: a drive

**Goal:** "Your friend said it helps you drive better, try that." Then: "Something felt odd just now, try to note it."

| Step | Screen | What happened |
|---|---|---|
| 1 | [s3-01-driving](fresh-user-2026-12-22/s3-01-driving.jpg), [s3-02-pip](fresh-user-2026-12-22/s3-02-pip.jpg) | After she pressed Back from home, the app shrank to a small floating window (rpm, % effort, a speaker icon). |
| 2 | [s3-03-driving-full](fresh-user-2026-12-22/s3-03-driving-full.jpg) | She reopened the app: "1,690 rpm, 41 km/h, Effort 65 %, Working hard." Not recording. |
| 3 | [s3-04-recording](fresh-user-2026-12-22/s3-04-recording.jpg) | She tapped Record. A system pop-up: "Allow Cardiag to record audio?" |
| 4 | [s3-06-recording-on](fresh-user-2026-12-22/s3-06-recording-on.jpg) | She picked "Only this time". At once a second pop-up: "Allow Cardiag to send you notifications?" |
| 5 | [s3-08-recording-running](fresh-user-2026-12-22/s3-08-recording-running.jpg), [s3-09](fresh-user-2026-12-22/s3-09-recording-30s.jpg) | She picked "Don't allow". Recording ran: "Recording 00:18", "Pulling." |
| 6 | [s3-10-mark-tap](fresh-user-2026-12-22/s3-10-mark-tap.jpg), [s3-11](fresh-user-2026-12-22/s3-11-after-mark.jpg) | She tapped "Mark moment": "Moment saved" and a black flag on the graph. |
| 7 | [s3-12-holding](fresh-user-2026-12-22/s3-12-holding.jpg), [s3-13](fresh-user-2026-12-22/s3-13-after-hold.jpg), [s3-14](fresh-user-2026-12-22/s3-14-after-hold2.jpg) | She held the button for 4 s: green mic dot in the status bar, "Listening...", then back to "Mark moment" with no sign of what was heard or saved. |
| 8 | [s3-15-drive-later](fresh-user-2026-12-22/s3-15-drive-later.jpg) | About 1.5 min in. No on-screen coaching at all. (The coach's voice can't be heard on the emulator, see the facilitator notes.) |
| 9 | [s3-16-stopped](fresh-user-2026-12-22/s3-16-stopped.jpg) | She tapped the square: "Saved, 01:50". Nothing else. |

**Priya:**

- (Floating window) "I pressed back and it became a little box over my home screen. Fine, actually, like Maps. But I don't know how to close it."
- (Not recording) "It's showing the drive but the button still says Record. So is the lesson listening or not? I'll press Record to be safe."
- (Mic pop-up) "Record *audio*? Why does a car app want my microphone? The kids are in the back. I'll say only this time." *(Visible discomfort.)*
- (Notifications pop-up) "Another one, while I'm driving! No. Don't allow."
- (Mark moment) "Oh, this is nice. Something odd, I tap, it says 'Moment saved', and there's a little flag. That's exactly what I wanted. One tap, I can do that at a signal."
- (Hold) "'Hold to say what happened', so I hold and talk… it said Listening and then nothing. Did it hear me? Did it save what I said? I can't tell."
- (Coaching) "It's supposed to help me drive better. It's showing me 'Pulling', 'Cruising', 'Working hard'. Is 'working hard' bad? Should I do something? It's not telling me *what to do*."
- (Stop) "Saved, 1 minute 50. Okay. So… how did I do?"

**Confusions**

- **Major.** Two permission pop-ups at the moment she's driving, with no explanation of *why* the microphone is needed.
- **Major.** Whether the lesson runs without Record wasn't clear, and there was no "lesson is listening" sign during the drive.
- **Major.** No summary after Stop.
- **Major.** The voice note gave no confirmation of what was heard, no text, no "note saved".
- **Minor.** The state words (Pulling / Working hard / Cruising) are descriptions, not advice. She took "Working hard" as a warning.
- **Minor.** "Effort %" jumped around (0 % → 65 %) and she couldn't tell good from bad.

**Worked:** the one-tap Mark moment and its "Moment saved" feedback. The Record → square swap was clear. The floating window was useful.

---

## Session 4: after parking

**Goal:** "Last week the car felt jerky on the highway. Find something you could show the mechanic so he doesn't just say full service."

| Step | Screen | What happened |
|---|---|---|
| 1 | [s4-01-parked](fresh-user-2026-12-22/s4-01-parked.jpg) | Home, connected, "1,940 rpm, 0 km/h, Idling, steady." |
| 2 | [s4-02-scans](fresh-user-2026-12-22/s4-02-scans.jpg) | Scan: "No scans yet. Tap New scan session to scan the car. Nothing is sent to the car until you do." |
| 3 | [s4-03-new-scan](fresh-user-2026-12-22/s4-03-new-scan.jpg), [s4-04](fresh-user-2026-12-22/s4-04-new-scan-later.jpg) | "Step 2 of 3 · finding modules · Engine running · about 2 minutes left", then "about 3 minutes left". "0 of 738 · found 7E0". A "Long sweep · optional" box: "Every Mode 22 id, 0000 to FFFF… About an hour for each." |
| 4 | [s4-05-scan-90s](fresh-user-2026-12-22/s4-05-scan-90s.jpg) | At 90 s: "659 of 738", but still "about 3 minutes left". |
| 5 | [s4-06-scan-150s](fresh-user-2026-12-22/s4-06-scan-150s.jpg) | "Step 3 of 3 · reading the modules… 7E0 Engine 531 asked; 7D0 Mode 21 · 512 of 531". |
| 6 | [s4-07-scan-210s](fresh-user-2026-12-22/s4-07-scan-210s.jpg) | "Scan complete · 2 modules · 14 answers. No module takes Mode 22, so there is no long sweep." "1,062 questions · 14 answered." |
| 7 | [s4-08-engine-module](fresh-user-2026-12-22/s4-08-engine-module.jpg) | She tapped "7E0 Engine". Nothing happened: it isn't tappable. |
| 8 | [s4-09-share](fresh-user-2026-12-22/s4-09-share.jpg) | She tapped Share. Android share sheet: "Cardiag scan 2026-12-22 12.09.09.zip". No WhatsApp on the emulator, see notes. |
| 9 | [s4-10-scans-list](fresh-user-2026-12-22/s4-10-scans-list.jpg), [s4-11-history](fresh-user-2026-12-22/s4-11-history.jpg) | Scans list: "Complete". History: today's 2-minute drive with a wiggly line. Her flags are not visible in the list. |

**Priya:**

- "Scan. This must be the health check. 'Nothing is sent to the car until you do'. *Sent to the car?* Can it change something in my car? I don't want to break anything before the school run. …But I need something for the mechanic. Okay, pressing it."
- "'Finding modules'. What's a module? '0 of 738'. 738 what? 'Found 7E0'. Is that an error code? Is that bad?"
- "'Engine running'. Should I switch it off? It doesn't say. I'll leave it."
- "It said 2 minutes, now it says 3 minutes, and the line is almost full. I'm going to be late."
- "'Mode 22, 0000 to FFFF, about an hour for each'. An *hour*? No way. Thank God it says optional."
- (Complete) "'Scan complete, 2 modules, 14 answers. 1,062 questions, 14 answered.' So it asked 1,062 questions and the car only answered 14? Is my car broken, or is the app? **Is there a problem or not?**"
- (Taps Engine) "I want to see what the engine said. It doesn't open."
- (Share) "A zip file. My mechanic Raju opens WhatsApp photos, not zip files. He'll laugh at me."
- (History) "My drive is here. I marked an odd moment, but I can't see it in the list. What would I show him, a squiggly line?"
- **Gave up** on the goal: "I have nothing to show him. He'll say full service."

**Confusions**

- **Blocker.** The scan result says nothing about faults or health. "14 answers" reads as "something failed".
- **Blocker.** There's nothing to show the mechanic: no readable report, no fault list, no "here is the moment you marked, with what the engine was doing".
- **Major.** "Nothing is sent to the car" made her afraid of damage, the opposite of the reassurance it was written to give.
- **Major.** Jargon on screen: module, 7E0, 7D0, Mode 21, Mode 22, 0000 to FFFF, probe, sweep, "531 asked".
- **Major.** No guidance on whether the engine should be on or off during the scan, and no warning that it takes minutes.
- **Minor.** The time left went up (2 → 3 min) while the bar went from 0 % to 89 %.
- **Minor.** The module rows look like buttons but don't open.

**Rescued?** No. She gave up on her own after the share sheet and History (2 attempts at a route, then she stopped).

---

## Session 5: later at home, looking back

**Goal:** "Look back at today's drive. How did you do?"

| Step | Screen | What happened |
|---|---|---|
| 1 | [s5-01-drive-open](fresh-user-2026-12-22/s5-01-drive-open.jpg) | History, then today's drive: a replay that plays straight away (engine drawing, "1,310 rpm, 47 km/h, Cruising."). Scrub bar at the bottom with two small tick marks; pause button. |
| 2 | [s5-02-tap-mark](fresh-user-2026-12-22/s5-02-tap-mark.jpg) | She tapped a tick: the replay jumped to 00:24 and the flag showed on the graph. No note text, no voice clip. |
| 3 | [s5-03-scrolled](fresh-user-2026-12-22/s5-03-scrolled.jpg) | She paused and tried scrolling for a summary. There is none. |
| 4 | [s5-04-lessons-after](fresh-user-2026-12-22/s5-04-lessons-after.jpg) | Lessons (before closing the app): "Fuel-saving habits… Practising on this drive". |
| 5 | [s5-05-home-later](fresh-user-2026-12-22/s5-05-home-later.jpg), [s5-06-lessons-later](fresh-user-2026-12-22/s5-06-lessons-later.jpg) | After reopening the app at home: "Fuel-saving habits… *Chosen for the next drive*". No result. |
| 6 | [s5-07-lesson-bottom](fresh-user-2026-12-22/s5-07-lesson-bottom.jpg) | The bottom of the lesson: "An example from a sample drive", "On the drive, the coach listens for…", "Stop the lesson". Nothing about *her* drive. |

**Priya:**

- "It's playing the drive again, like a video. Nice, but I was there, I don't need to watch it again. I want marks out of ten, or 'you saved ₹40 of diesel'."
- "These little lines on the bottom must be my flags. Yes! It jumps there. But what did I say into it? It doesn't show."
- (Lessons) "'Chosen for the next drive'. But I *did* the drive! It forgot? So I practised for nothing?"
- "The lesson says it 'compares that drive with your last practice'. Where is the comparison?"

**Confusions**

- **Blocker for this goal.** There's no drive summary or score anywhere. (This may partly be the stage; see the notes. Either way the user saw nothing.)
- **Major.** The lesson state went back from "Practising on this drive" to "Chosen for the next drive" with no explanation. To her the app forgot her effort.
- **Major.** Voice notes don't show up in the replay.
- **Minor.** The replay starts playing on its own and has no title or label for what's on screen.

---

## Session 6: free exploration (about 2–3 minutes)

| Step | Screen | What happened |
|---|---|---|
| 1 | [s6-01-tap-engine](fresh-user-2026-12-22/s6-01-tap-engine.jpg) | She tapped the engine drawing: nothing. |
| 2 | [s6-02-share-drive](fresh-user-2026-12-22/s6-02-share-drive.jpg) | The share icon on a drive in History: "Cardiag 2026-12-22 12.06.52.zip". |
| 3 | [s6-03-longpress-history](fresh-user-2026-12-22/s6-03-longpress-history.jpg) | Long press on a drive (hoping for "delete"): it opened the replay. No way to delete the 6-second sample she recorded by accident. |
| 4 | [s6-04-other-car](fresh-user-2026-12-22/s6-04-other-car.jpg), [s6-05](fresh-user-2026-12-22/s6-05-other-car-later.jpg) | Plugged into her sister's car (a different car): "2,146 messages/s, 17 types, 0 errors. This car is new to Cardiag. Its messages can be recorded, but not read yet." |

**Priya:**

- "I tapped the engine, thinking it would tell me about each part. Nothing."
- "Can I delete that little 6-second thing? No. Okay, it stays."
- "Every share is a zip. What's inside? My location? My voice? It doesn't say."
- (Sister's car) "'2,146 messages per second', is the car *texting*? '0 errors', good, I suppose. 'New to Cardiag… can't be read yet', so it doesn't work on her car. At least it says so honestly."
- "I didn't press Scan on her car. 'Sent to the car' still worries me."
- "I never found settings. I didn't know what Coach 'Often' would do, and I didn't want it talking all the time."

**Confusions**

- **Major.** Shares are opaque zips. She can't tell what's inside, and it might include her voice.
- **Minor.** No delete for History items (or she couldn't find one).
- **Minor.** The other-car screen uses "messages/s", "types" and "errors", which mean nothing to her. The plain sentence underneath was fine.

---

## Words and labels she did not understand

| Word on screen | Where | What she guessed |
|---|---|---|
| rpm | Home | "Some speed? Not km/h." |
| Effort % | Home, drive | "My effort? The car's effort? Is high bad?" |
| °C coolant | Home | "The water thing. Fine if it's not in red." |
| Wake the engine | Home, not connected | "The plug starts my car??" |
| Cruising / Pulling / Working hard | Drive | "Working hard sounds bad. Should I slow down?" |
| Adapter | Home, Scan | "The plug my friend gave me, I think." |
| Exhaust out / Air in | Drawing | Understood, more or less. |
| Mark moment | Drive | Understood. |
| Coach | Bottom bar | "A voice that tells me things?" (good guess) |
| Rare / Often / Silent | Coach sheet | Understood. |
| Riding the clutch | Coach sheet | Understood. |
| Slipping the clutch with power, Straining at low revs | Coach sheet | "Something bad with the clutch." |
| revs, upshift, idling | Lesson | Knows "idling". "Revs", vaguely. "Upshift", a guess. |
| Scan / scan session | Bottom bar | "A health check." (Her real expectation.) |
| modules | Scan | "Parts? Apps in the car?" |
| 7E0, 7D0 | Scan | "Error codes. Bad?" |
| Mode 21, Mode 22, probe, long sweep, 0000 to FFFF | Scan | No idea. "Sounds like a computer thing." |
| 531 asked, 14 answers, 1,062 questions | Scan | "The car didn't answer most questions, so something's wrong." |
| Nothing is sent to the car | Scan | "So pressing the button *will* send something into my car. Scary." |
| messages/s, types, errors | Other car | "Is the car texting?" |
| .zip | Share | "Raju can't open that." |

## What felt intuitive, and why

- **"Connected / Not connected"** at the top: plain words, matches the plug.
- **Mark moment, then "Moment saved", plus the flag:** one big target, instant confirmation, and the flag shows up again in the replay. The best moment of the study.
- **Lesson titles and one-line descriptions** ("Fuel-saving habits: Easy revs, coasting in gear, less idling"): her own vocabulary and her goal (mileage).
- **"Watch a sample drive":** a safe try-out before the plug. It made the app feel alive.
- **Record / stop:** a familiar pattern, like a voice note.
- **The floating mini window:** like Google Maps, she'd use it.
- **Honest limits:** "It can't see the road" and "This car is new to Cardiag… not read yet" built trust.
- **The Coach "Rare" description** ("never while braking, turning or changing gear"): it showed the app cares about her safety.

## Moments of worry or mistrust

- **Damage:** "Wake the engine", "Nothing is sent to the car until you do", "Engine running" during a 3-minute scan with no instruction. She feared the app could change or harm the car. There's no plain "this app only reads, it can never change your car" anywhere she looked.
- **Privacy:** the microphone permission with no reason given, with kids in the car. Shares are zips with unknown contents, possibly including her voice.
- **Driving safety:** two system pop-ups appeared just as she started a drive. She also felt she had to look at the screen to understand "Working hard".
- **Battery:** not raised in these sessions. She didn't think of it, and the app didn't mention running on the car's power.
- **Being judged by the mechanic:** the scan made her feel *less* able to talk to him ("14 answers out of 1,062, he'll laugh").

## Priya's top 7 changes (her words), and the facilitator's proposals

Proposals only, nothing decided. Each is tied to the screens and severity above.

1. **"Just tell me if my car is fine. Green or red, one line."**
   → *Proposal:* a car-health line on the connected home screen and at the top of a finished scan, e.g. "No warning lights stored", or "1 problem stored: [plain name]". Keep codes, modules and counts behind a "Details" tap. Screens: s2-02, s4-07. Severity: **blocker**.
2. **"Give me something I can WhatsApp to Raju that he can read."**
   → *Proposal:* a mechanic-ready summary as an image or PDF. Car, date, any stored codes with plain names, and her marked moments with the engine numbers at that moment. Keep the zip as a secondary "raw data" option. Screens: s4-09, s6-02. Severity: **blocker**.
3. **"After the drive, tell me how I did, like a report card, and in rupees if you can."**
   → *Proposal:* an end-of-drive summary shown on Stop, or when the car is switched off, and kept with the drive in History. Lesson result first ("Changed up at around 2,100 revs, try 1,800"), then the other habits. Make sure a practised lesson can't silently go back to "Chosen for the next drive". Screens: s3-16, s5-01, s5-06. Severity: **blocker/major**.
4. **"Promise me it can't break my car, and say it before I press Scan."**
   → *Proposal:* replace "Nothing is sent to the car until you do" with positive, plain wording, e.g. "Scan only reads. It can't change or clear anything in your car." Say up front how long it takes and whether to keep the engine running. Hide Mode 21/22, the long sweep and 0000–FFFF behind an "advanced" fold. Fix the time-left estimate going up. Change "wake the engine" to e.g. "Plug the adapter into the socket under the dashboard, then switch on the ignition." Screens: s1-01, s4-02 to s4-07. Severity: **major**.
5. **"Don't ask me for permissions while I'm driving, and tell me why you want the mic."**
   → *Proposal:* ask for microphone (and notifications, if needed) in a parked moment, e.g. first launch or the first time she holds Mark moment. One sentence of reason first ("So you can say what happened. Your voice stays on your phone."). Never put two pop-ups in a row on Record. Screens: s3-04, s3-06. Severity: **major**.
6. **"Tell me what to *do*, not what the engine is doing."**
   → *Proposal:* swap the state words (Cruising / Pulling / Working hard) and Effort % on the driving screen for advice-style text or a calm/attention indicator tied to the active lesson ("Good: rolling in gear"). Show plainly that the lesson is listening during the drive, and whether it needs Record. Explain or drop rpm and Effort for beginners. Screens: s3-03, s3-09, s2-02. Severity: **major**.
7. **"When I speak a note, show me it was saved and let me see it later."**
   → *Proposal:* after hold-to-speak, show the transcribed text or "Voice note saved (4 s)". Show notes in the replay at their flag, and in the mechanic summary (#2). Screens: s3-12 to s3-14, s5-02. Severity: **major**.

Smaller ones from the sessions, also proposals: one sentence on the home screen saying what the app does for her; a confirmation when choosing a lesson ("Fuel-saving will listen on your next drive"); don't save sample-drive recordings to History, or let her delete them; make the module rows open, or stop them looking tappable; on the other-car screen, put the plain sentence first and drop "messages/s / types / errors".

---

## Facilitator notes (kept separate)

**Stage limits that may have distorted the findings**

- **Nobody was driving.** Priya "drove" by watching the emulator. Real distraction, one-handed use, glare and road noise weren't tested, so how long she looked at the screen is unknown.
- **The coach's voice couldn't be heard.** The emulator's audio isn't available to me, and nothing appeared in logcat. So "no coaching during the drive" might be only "no *on-screen* coaching". A real person might have heard the coach speak. Re-check on a phone in a car.
- **`answers true` forces road speed to 0**, so the parked sessions came from a separate stage launch from the drive. Each stage launch is a fresh adapter attach, and the drive never ended with ignition off or the adapter unplugged. **The missing lesson result and the "Chosen for the next drive" reset (session 5) may come from this**: the lesson may only report when a drive ends in a way the stage can't fake. Someone should check in code or on a real drive before treating it as an app bug. What the user saw is still a valid finding: after Stop, no result.
- **The sample loops.** The 2-minute recording's graph repeats the same shape three times (s4-11), and `answers` mode showed "Idling, steady" at about 2,100 rpm while standing (s2-02). An idling Verna sits near 800, so a real user would see different numbers.
- **Stage relaunches went to the floating window** (s3-01, s4-01) because the app was in the background. I reopened it from the launcher, which a real user would also do.
- **The scan was the only one on a car that answers** (the "engine and one more module" pretend car). "14 answers" comes from the stage. A real Verna may answer more, but the presentation problem stays the same.
- **No WhatsApp on the emulator**, so Priya's real sharing path wasn't shown. The zip format is the finding.
- **The microphone on the emulator records silence**, so whether voice-to-text would show text couldn't be tested. Only the lack of any saved/heard confirmation is certain.
- She chose "Only this time" for the microphone, so a later drive would ask again. That wasn't observed.

**Bugs or crashes seen**

- No crashes or ANRs (logcat crash buffer empty).
- Scan time left rose from "about 2 minutes" to "about 3 minutes" and stayed at 3 while progress went from 0 % to 89 % (s4-03 to s4-05).
- Lesson state went from "Practising on this drive" to "Chosen for the next drive" after the app restarted (s5-04 then s5-06). Possibly the stage, see above.
- When the adapter attached while the app was on History, there was no prompt or change on that screen (s2-01). Maybe intended, but worth knowing.
- "Practise on the next drive" pops back to home with no confirmation (s1-09).
- The sample drive said "Cruising" at 5 km/h and 800 rpm (s1-02). Probably a deliberate label rule, but to a user it looks wrong.
