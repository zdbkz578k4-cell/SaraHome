# Brief: Sara Home car launcher UI (4.8.4-car)

Target: lift the car launcher's own screens to the bar below, depth before breadth: the home screen first, then drive mode, then the Quran player. Stack: Java, views built in code (no XML layouts, no Kotlin), minSdk 26, targetSdk 37.
References: none attached yet (user said "yes, attach images" but none arrived). Bar rests on the rubric, the critics and docs/agents/car-ui-research.md + docs/UIUX_SYSTEM_AR.md. The first stills the user approves become the reference. Own style (Sara Home), not a copy of any product.
Bar (UI mapping, 0-10, critic median): layout and spacing 9, typography and legibility at arm's length 9, contrast in every theme 9, color 9, touch targets and component quality 9, motion 9.
Hard numbers (measured where possible): body text >= 24sp equivalent on 1280x720, touch targets >= 64dp with 24dp gaps, WCAG contrast >= 4.5:1 for text, no jank in steady state.
Calibration offset: none yet.
Rules: the user's nine standing rules (version in 3 places, -car suffix; signed build only on Actions; no auto audio; nothing heavy on the UI thread, backdrops drawn once and cached; RTL via L10n.dir()/textDir(); IBM Plex Sans Arabic; every new visible string through L10n.t() with English in assets/i18n/en.tsv; "what's new" section at the top of README_AR.md; own branch, no push to main, no release and no PR without permission; replies to the user in Arabic). Plus the cook ban list: eyebrow labels, monospace uppercase text, random serif fonts, purple gradients, beige, 01/02/03 counters, glowing orbs, shockwave rings, decorative particles, em dashes.
Time: floor 8h of rounds. Started: 2026-12-01 00:13 UTC.
Usage: 5h window, about 20% per hour, never 100%.
Hardware: Ottocast AI box (weak GPU). Static, cached drawing; no per-frame effects while driving.
Harness: .github/workflows/cook-shots.yml builds a throwaway debug-signed APK and captures tools/shots/shots.tsv on an API 34 emulator (no SDK or KVM in this container).
Deliverable: stills after every round; after the user approves them, a signed 4.8.4-car build on Actions. No tag, no release, no PR without permission.
Permissions: download no, push to branch claude/fervent-gates-v72alf yes, publish no.
Base: release/4.8.3-car (unreleased, versionCode 102) merged into the branch.
User's words: "استخدم cook" / "الافتراضي" / "٢- نعم ارفق صور" / "٣- الافتراضي".
