# Cook ledger: Sara Home car UI

Started: 2026-12-01 00:13 UTC
Time: floor 8h | cap none
Bar (0-10): layout 9 | typography 9 | contrast 9 | color 9 | components 9 | motion 9
Calibration offset: none yet
Usage: 5h window, about 20% per hour, never 100%
Gate: stills approved no | final signed build not started
Best so far: round 0 (baseline)

## Decisions

- 00:14 Built on release/4.8.3-car (unreleased 102), next version 4.8.4-car (103), because it already contains 4.8.2-car plus two finished car fixes.
- 00:14 No references arrived; run without them, per the default for Q2.
- 00:20 Stills come from a CI emulator (cook-shots.yml), because this container has no Android SDK (dl.google.com blocked) and no KVM.
- 00:20 Shots at 1280x720 density 160 (the UI scales from a 960x540 base, README_AR 4.x), plus one 1920x720 wide shot.
- 00:20 Screenshot APK is signed with a throwaway key made inside the CI job; the car key is never used or touched.

## User feedback inbox

- 00:13 "نعم ارفق صور" | open: no images received yet.

---

## Harness notes (00:20 to 04:30)

The emulator harness took most of the first four hours. What broke and the fix, so nobody repeats it:
- Artifacts are not downloadable here (blob host blocked): stills are committed back to the branch by the job.
- `adb shell` inside `while read` swallowed the shot list: the list is read on fd 3.
- Jumping the guest clock 8 h dropped adb: the clock is left alone (the shots show the real time).
- Stopping the app while it is HOME made the system relaunch it, and stopping it twice dropped the emulator: it is launched as a plain activity.
- The app's one-time migration `editorial_v470` resets the theme on a bare prefs file: a first run seeds the file, shots edit only their keys.
- One emulator dies after a few shots on hosted runners: one emulator per group of two shots (matrix).
- Stills of the cancelled/aborted runs show the theme reset to warm editorial for every shot (S02-S04 are not their themes in r00 and r01).

---

## Round 00 (baseline, 4.8.3-car code)

Stills: `cook/stills/r00/` (S03-S05 readable), `cook/stills/r00-run3/` (with a system dialog over them).
Own review (self-scored, no critics yet):
1. 16:9 screens: the cards stop at 560 of 720 px; a quarter of the screen is empty under them (scale follows the width, row height fixed at 326 units).
2. Arabic UI shows the date in English ("Tuesday، 1 December 2026") when the box's locale is English.
3. English: prayer cells cut ("Maghr", "4:58 A"), "Quran radio" pill cut, prayer title runs under the speaker, "Latest news" wraps.
4. Quran card prev/next rings cut by the card edge (disc row 224 units in a 220-unit card).
5. Match titles cut to one line ("كاشيوا ريسول ضد كونغ آ...").

## Round 01

Changes: row of cards fills the free height (up to +35%), `fitHeroToScreen`; dates use `L10n.dateLocale()`.
Result (r01 stills of the first, aborted run, theme reset): cards reach the bottom, Arabic date fixed.
New gaps: match cards did not grow (empty band in the centre card); Quran card centred with a gap at its top.

## Round 02

Changes: prayer cells autosize to 70%; pills wrap their words (min 64); prayer title one line, clear of the speaker; "Latest news" one line; match titles two lines; disc row 216 units; match cards and the Quran disc row take the extra height.
Stills: pending (run 46573995199).
