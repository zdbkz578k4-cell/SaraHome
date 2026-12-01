# Cook ledger: Sara Home car UI

Started: 2026-12-01 00:13 UTC
Time: floor 8h | cap none
Bar (0-10): layout 9 | typography 9 | contrast 9 | color 9 | components 9 | motion 9
Calibration offset: none yet
Usage: 5h window, about 20% per hour, never 100%
Gate: stills approved yes (user: «موافق», after round 22) | final signed build done (run 46648207378)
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
Stills: `cook/stills/r02/` (all seven, first complete round).

Scores, eyeballed: 2 fresh critics (one same model, one sonnet), no calibration offset yet.

| Shot | Layout | Type | Contrast | Color | Components |
|---|---|---|---|---|---|
| S01 | 6 | 5 | 5 | 6 | 5.5 |
| S02 | 6 | 5.5 | 6 | 6 | 6 |
| S03 | 6 | 5.5 | 6 | 6.5 | 6 |
| S04 | 6 | 5.5 | 6.5 | 6.5 | 6 |
| S05 | 5.5 | 4.5 | 5 | 6 | 5 |
| S06 | 6 | 6.5 | 5.5 | 6 | 6 |
| S07 | 6 | 6.5 | 7 | 6 | 6.5 |

Weakest (both critics): typography and truncation on the prayer row and the media card; the warm editorial media card washed out.

## Round 03

Changes: titles and prayer cells autosize (maxLines 1, not singleLine); digits follow the app's language (`localDigits`); room between "آخر الأخبار" and the source chip.
Stills: `cook/stills/r03/`. Arabic titles now whole. English prayer times fit only at an unreadable size.

## Round 04

Found the washed-out cards: a paint alpha leak. `MeshHeroDrawable` (bronze hero) and `ScenicDrawable` (night backdrops) leave their Paint at a low alpha after the rim or the stars, and every draw after the first laid the base down at that alpha. Pre-existing in 4.8.3, shown by any relayout. Fixed by resetting colour and alpha at the start of draw; drawable alpha kept in a field.
Also: news headline autosizes 13.5 to 19 into its card; every prayer has a cell in all themes; English prayer cells show 4:58 without AM; LiquidGlassDrawable caches its sheen.
Stills: `cook/stills/r04/`. Measured: hero top-left pixel r02 (184,178,170) grey, r04 bronze again; royal obsidian background r03 (149,150,155) grey, r04 deep navy.

## Round 05

Changes: drive mode's next prayer centred and larger; disc grows with a taller card (up to 1.3x); league pill drops the channel when it would be cut; news head and Quran title shrink before a cut.
Result: the larger disc pushed the prev/next rings out of the card (row 251 units in 220): reverted in round 06. The fallback pill used the long league name: changed to the short one.

## Rounds 06 to 08

- 06: disc back to its size; league pill falls back to the short name; drive title autosizes; drive subtitle in the app's digits.
- 07: town name asked of the geocoder in the app's language (`loc_name_lang`), a stale-language name gives way to the listed city; news age in the app's digits; harness one emulator per shot.
- 08: match names on a taller, darker scrim (118 units + half the extra height); the disabled save tool at 0.5 (0.35 read as missing).
Stills `cook/stills/r08/`: "الرياض ٢١°", "قبل ١٦ دقيقة", "أبطال آسيا" pill whole.

Decisions:
- 06:10 Two shots per round came out as the stock launcher: ANR traces (harness now keeps them) show the main thread waiting in `RenderProxy::setStopped` with 0.2 s of CPU, the emulator's software renderer, not app code. Harness relaunches when the app is not in front.
- 06:15 Thin dashed white lines near x=500 at the top and x=1050 at the bottom of the warm editorial backdrop: probably the emulator's software rasteriser on a soft gradient. Not measured on a device; left alone.


## Round 09 critics (S01 from r08, S02-S07 from r09)

Scores, eyeballed: 2 fresh critics (same model, sonnet), no calibration offset.

| Shot | Layout | Type | Contrast | Color | Components | vs r02 |
|---|---|---|---|---|---|---|
| S01 | 6.5 | 6 | 5.5 | 6.5 | 6.5 | +0.8 |
| S02 | 6.5 | 6 | 7 | 7.5 | 6.5 | +1.1 |
| S03 | 6.5 | 6 | 7 | 6.5 | 6.5 | +0.6 |
| S04 | 6.5 | 6.5 | 7 | 7 | 6.5 | +0.6 |
| S05 | 6.5 | 6.5 | 5.5 | 6.5 | 6.5 | +1.3 |
| S06 | 6 | 6 | 5.5 | 6.5 | 6 | 0 |
| S07 | 6.5 | 7 | 8 | 7.5 | 7 | +0.9 |

Still below the bar (9) everywhere. Shared gaps: prayer row text small and low contrast; white tools on the light foot of the bronze card; header date line grey; «۞» before the name read as a second gear; wide screen leaves the cards stretched with empty space; drive tiles flat.

## Round 10

Drive mode: the player centred in its pane when there are no FM favourites.

## Round 11

No ornament before the name (pulses back only for an update); an umber floor under the last third of the bronze card; prayer names 13.5 and times 15 (autosize), inactive times in full ink; Latin channel isolated (FSI/PDI) in the league pill; editorial date line darker.

## Rounds 12 to 15

- 12: the five prayer times share one size after autosize (names keep their own fit after r13).
- 13: version 4.8.4-car (103) in the three places; what's new at the top of README_AR.
- 14: larger secondary text (news source 11, age 11, "آخر الأخبار" 13, mode pills 12.5, Quran subtitle 13.5, date line 16 with autosize).
- 15: third paint alpha leak, `MatchCardDrawable`: its border left the paint at 33%, so every redraw laid the club colours at a third (the "pastel" match cards critics flagged in light themes). Fixed like the other two; a wider scan of every draw/onDraw found no fourth. Prayer cells 5 units of inner padding.

## Round 14 critics

Scores, eyeballed: 2 fresh critics (same model, sonnet), no calibration offset.

| Shot | Layout | Type | Contrast | Color | Components |
|---|---|---|---|---|---|
| S01 | 6.5 | 6 | 5 | 5.5 | 6 |
| S02 | 6.5 | 6 | 7 | 7.5 | 7 |
| S03 | 6.5 | 6 | 6 | 6.5 | 7 |
| S04 | 6.5 | 6 | 5.5 | 6 | 6 |
| S05 | 5.5 | 5.5 | 5.5 | 6.5 | 5.5 |
| S06 | 5.5 | 6 | 6 | 6 | 6 |
| S07 | 7.5 | 7 | 7 | 7.5 | 7 |

S01 and S04 dropped from r09 because their match cards came out pastel in r14 (the leak fixed in r15). Gaps still named by both: small secondary text, the Quran card's empty band between the subtitle and the disc, English news content in Arabic (content, not UI), wide screen leaves room unused, the thin wave line of the night backdrop read as a glitch.

## Rounds 16 to 18

- 16: night backdrop's gold hairline 0x66 -> 0x38.
- 17: prayer times fit their cells again (padding 3, shrink to 55%).
- 18: the five prayer cells show «٤:٥٨» / «4:58» without ص/م or AM/PM: digits larger and one size.

## Round 18 critics (S02 from r17)

| Shot | Layout | Type | Contrast | Color | Components | vs r02 |
|---|---|---|---|---|---|---|
| S01 | 7 | 6 | 5.5 | 6.5 | 6.5 | +0.9 |
| S02 | 7 | 6 | 7 | 7.5 | 7 | +1.3 |
| S03 | 7 | 6 | 6 | 6.5 | 6.5 | +0.5 |
| S04 | 7 | 6 | 6 | 6.5 | 6 | +0.3 |
| S05 | 6.5 | 5.5 | 6 | 6.5 | 6 | +1.2 |
| S06 | 7 | 6 | 6 | 6.5 | 6.5 | +0.4 |
| S07 | 7 | 7 | 8 | 8 | 7 | +1.2 |

Calibration offset: none (no estimate from the user yet). The bar (9) is not met in any dimension.
Still below the bar, named by both critics:
1. Match cards: empty band between crests and names in tall cards; letter crests («ك», «C») for clubs ESPN has no logo for; the bright diagonal crossing the badge on the wide screen.
2. Secondary text size and the light-tan foot of the bronze card's controls in warm editorial; grey «سارة» half of the brand.
3. 1920x720: the cards only stretch; no extra content uses the width.
4. English UI shows Arabic news (content from Arabic feeds), the prayer title centred, not start-aligned.
5. Drive mode: tiles flat, countdown pill small.

Stop check: bar no | floor yes (8h at 08:13) | stills approved no | final not built -> gate: stills sent for approval.

## Rounds 19 to 22 (after the user's «أكمل جولات», 11:40 UTC)

User feedback inbox: "أكمل جولات" (continue rounds) | open.
- 19: match cards: crests and names kept together (free room above the crests), balanced two-line names, kick-off 12; a real badge for clubs without a logo (club colour disc, white mark, fine ring; Latin initials «CA»).
- 20: shots fell in live matches: a live score widened the centre and pushed the crests past the card's edges (in 4.8.3 too). Crests sized from the card's width.
- 21: score reserve measured (54/42 units); drive countdown 19 on firmer gold; drive tiles a shade lighter with a firmer edge.
- 22: news headline autosizes up to 23; drive «بث مباشر» centred; a bottom gutter under the cards (they touched the edge at 1920x720); match names 15.5, closer to the crests; kick-off 13.

## Round 21 critics

| Shot | r18 | r21 |
|---|---|---|
| S01 | 6.3 | 6.2 |
| S02 | 6.9 | 6.7 |
| S03 | 6.4 | 6.3 |
| S04 | 6.3 | 6.2 |
| S05 | 6.1 | 5.8 |
| S06 | 6.4 | 6.0 |
| S07 | 7.4 | 6.9 |

Flat within critic spread (different critics each round; the r21 shots show live matches, a harder state). The remaining asks are no longer defects but redesign: tone the club colours to each theme, fill the wide screen with more content, move the Quran card's controls, a second headline. Those change the look the owner chose (4.7.0 editorial, the clash match card), so they wait for the owner's word, not a critic's.

## Ship

- User approved the stills: «موافق».
- Pushed `release/4.8.4-car` (= claude/fervent-gates-v72alf at 6531877). Build SaraHome car APK, run 46648207378: success.
- Checked in the job log: `SaraHome-4.8.4-car.apk (version 4.8.4-car, code 103)`, apksigner "Verifies", v2+v3, one signer CN=SaraHome Car 2026, SHA-256 71a87312...4f6, the same certificate as release/4.8.2-car and release/4.8.3-car, so it installs over the car's copy. Artifact SaraHome-car-apk, 1,986,617 bytes (zip).
- Not done (needs the owner's word): tag v4.8.4-car / release, PR to main.
- Not checked: the APK on the Ottocast box itself.
- Published by the owner on github.com (tag v4.8.4-car on release/4.8.4-car, 6531877). Tag build run 46650246695: success, signature verified, same certificate (71a87312...4f6). Asset SaraHome-4.8.4-car.apk, 2,105,351 bytes, attached at 12:51 UTC.
- The download link answers 401 from this container (release asset host), not tested from a browser here.

## 4.8.5-car: «سماء اليوم» and the glass tab bar (rounds 23 to 25)

User asked for the X post «Sky Gradient Palettes» (ten skies by the sun's height) and the Glisse TabBar example. Mockups first (cook/mock/board1-4), then «نفّذ».
- SkyDay.java: the ten skies (four stops each, from the post), sun height from the car's place and time, mixed between neighbours, baked every ten minutes; day cards at sun >= 3 deg. New installs only; picker entry «سماء اليوم».
- GlassTabBar.java: الرئيسية · بحث (voice first) · المكتبة, well under the selection, lifted lens with rim and shadow, spring slide; round quick-menu button beside it. Settings, network and apps moved to the quick menu.
- Harness: S08-S13 hold the sky at six Riyadh times through the harness-only pref `sky_at`.
- r24: sun moved clear of the bar; gold selection on a dark bar. r25: touch-first sizes (user: «ليس هناك ريموت في السيارة»): tabs 64 x 50, menu circle 58.
- User: «موافق». release/4.8.5-car pushed; build run 46742776066 success, apksigner Verifies, same certificate (71a87312...4f6), SaraHome-4.8.5-car.apk (4.8.5-car, 104). No tag, no release.
- Not checked: touch on the box (lens lift, spring), real refraction (not implemented: the lens is lit glass, not a bend).
