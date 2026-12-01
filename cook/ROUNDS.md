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
