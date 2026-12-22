# Cardiag plan 2a: a long press records the driver's words

**Status (2026-12-22):** built (D38, 2026-12-20): `SpeechEnd`, `Wav`, `WordTaker` and `PhoneMicrophone` exist. Checked on an emulator, not yet with a real voice on the phone or in the car (D38). The button's words changed: "Something felt off" became "Mark moment" (D41), and since D56 a second line reads "Hold to say what happened". Voice to text, left out of this plan, is still not built (review milestone M5).

**Goal:** a long press on "Something felt off" marks the moment and keeps the sound of what the driver then says, so that one normal drive also gives the voice samples needed to choose the voice to text.

**Spec:** [D38](../../DECISIONS.md), D30, and "Marking a moment" in [the design](../specs/2026-12-19-cardiag-app-design.md). Built in the main session.

**Not in this plan:** turning the sound into text, automatic marks, setup and settings pages.

## Rules

- The mark is saved first, whatever happens to the sound. A long press is stamped when the finger went down.
- The microphone is on only between the two beeps. No new kind of background service: when the app leaves the screen, listening ends.
- 16 kHz, mono, 16 bit, as a plain WAV: what voice-to-text models take, with nothing lost.
- Listening ends after 2 seconds of quiet, after 20 seconds, after 6 seconds without a voice, when the button is pressed again, or when the drive ends.
- Nothing said: nothing kept but the mark. If the driver ends it by pressing, the sound is kept even if no voice was recognised.
- The sound is never in a shared drive.
- The screen changes only in the words on the button: "Listening…", then "Words saved", "Words not saved", "Nothing heard" or "Microphone is off".

## Parts

| File | Does |
|---|---|
| `core/words/SpeechEnd.kt` | hears from the sound alone whether someone spoke and has finished, over the noise of a car |
| `core/words/Wav.kt` | samples to a WAV file's bytes |
| `core/words/WordTaker.kt` | one listening from start to end; `Microphone` and `Sound` are what it needs from a phone |
| `core` `DriveStore`, `DriveClerk`, `Recorder` | `words-<time of the mark>.wav` beside the drive; `RecorderState.words` counts those really on storage |
| `app/words/PhoneMicrophone.kt` | the real microphone, the beeps, and pausing the phone's music meanwhile |
| `ui` `Parts`, `LiveScreen`, `LiveText` | the long press and the words on the button |
| `app` `MainActivity`, `CardiagApp`, manifest | the permission, asked with the first Record, and putting it together |

## Likely to bite

1. A steady loud cabin must not sound like speech, and speech over it must be heard.
2. Stop pressed while speaking: what was said is kept in that drive.
3. Permission refused: the mark is still saved, and the button says why there are no words.
4. The app leaves the screen while listening: what was said is kept.
5. The sound must not slip into the shared zip.
