# TV edition separated from car source 4.7.0-car (2026-11-28)
- applicationId com.example.duohome.tv (Java namespace stays com.example.duohome), version 4.7.0-tv, updater EDITION "-tv".
- Car keystore removed; TV signs with its own key from env/CI secrets (SARA_TV_KEYSTORE*). build-apk.sh still needs adapting (owned by tv-platform agent).
- Manifest: LEANBACK_LAUNCHER added, leanback/touchscreen/gps not required.
- Car-only modules still present: DriveScreen, TripTracker, RearScreen, Places (to be removed or gated by tv-platform).
