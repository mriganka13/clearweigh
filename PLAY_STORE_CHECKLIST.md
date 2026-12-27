# Google Play Store Publishing Checklist (Clear Weigh)

This checklist covers everything left after publishing `Clear Weigh` (`io.github.mriganka13.clearweigh`) on GitHub.

## 1. Already Done in Code
- [x] Neutral, trademark-clean app name & package ID (`io.github.mriganka13.clearweigh`).
- [x] Minimum-necessary Health Connect permissions (`READ_WEIGHT` + 7 `WRITE_*` only; unused `READ_*` removed).
- [x] `PermissionsRationaleActivity` and `ViewPermissionUsageActivity` manifest alias wired for Android 9–17.
- [x] In-app privacy rationale matches `docs/privacy-policy.html` verbatim (including package ID, Limited Use clause, Diagnostics & Logging, and clickable links).
- [x] Health Connect UX & metadata guidelines applied (source app name/icon attribution, `HeightRecord` manual vs scale recording method, Android ≤13 Play Store update intent extras, double-cancel fallback with `Manage access`, paused sync toggle, neutral in-app wording).
- [x] `QN-Scale / Renpho (0xFFE0)` protocol verified live on hardware (`A4:C1:38:C5:4A:9B`) with profile-based body composition estimates and Yolanda/Renpho manufacturer attribution.
- [x] Long-press multi-select bulk delete in **History** with checkboxes, **All/None** toggle, and batched Health Connect deletion.
- [x] Raw BLE packet `Log.d` gated behind `BuildConfig.DEBUG` (disabled in release builds).
- [x] `targetSdk = 36` (meets Google Play's Android 16 requirement for new apps).
- [x] Adaptive layouts verified for compact portrait phones (360dp+), landscape phones with cutouts, tablets, and foldables.
- [x] R8 shrinking + release signing config wired via gitignored `keystore.properties` or env vars.

## 2. Before Uploading to Play Console
- [x] Push this repo to `https://github.com/mriganka13/clearweigh` *(initial release through `v1.1.2` live; push `v1.1.3` tag and publish release)*.
- [x] Enable **GitHub Pages** on `main` branch → `/docs` folder so the privacy policy is live at:
      `https://mriganka13.github.io/clearweigh/privacy-policy.html`
- [x] Generate your **upload keystore** (keep it backed up safely outside the repo!):
      ```bash
      keytool -genkeypair -v -keystore ~/clearweigh-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
      ```
- [x] Add `keystore.properties` (gitignored) and build a signed `.aab` (`v1.1.3`, `versionCode = 5`):
      ```bash
      ./gradlew bundleRelease
      ```
- [x] Test on a non-foldable Android phone (`moto g - 2026`, Android 16 — verified on `v1.1.2`; optionally upgrade to `v1.1.3`).
- [ ] Double-check `Chipsea-BLE` `0x4C` bone mass unit (`7.6 lb` vs `kg`) and `kg` display mode against the scale LCD/official app.
- [x] Create store icon (`play-store/icon-512x512.png`) and feature graphic (`play-store/feature-graphic-1024x500.png`).
- [x] Capture 4 phone screenshots (`docs/screenshots/01-weigh.png`–`04-scale.png`, `1080×2092`, MAC/profile redacted on `04-scale.png`). *(Optionally add unfolded tablet/foldable screenshots later.)*

## 3. Play Console Forms
- [ ] Developer account (\$25 one-time + identity verification).
- [ ] **Health apps declaration:** Declare Health Connect usage (Fitness & wellness / Body measurements).
- [ ] **Health Connect permission justifications** *(prepare a short screen recording if Play Console requests a demo)*:
  - Double-check whether to keep `WRITE_HEIGHT` (currently optional & default off, tagged as manual entry when sourced from profile) and be ready to demonstrate `READ_WEIGHT` via the **Sync → Recent in Health Connect** preview.
  - `READ_WEIGHT`: Displays recent weight entries inside the Sync tab to confirm successful syncs.
  - `WRITE_WEIGHT` / `BODY_FAT` / `BODY_WATER_MASS` / `LEAN_BODY_MASS` / `BONE_MASS` / `BASAL_METABOLIC_RATE` / `HEIGHT`: Saves measurements captured from the user's Bluetooth scale (or manual entry) into Health Connect so apps the user authorizes (such as Google Health / Fitbit) can read them.
- [ ] **Data safety form:** No data collected or shared off-device; data processed locally on-device only; users can delete individual or bulk-selected records inside the app (with optional Health Connect deletion) and revoke permissions anytime.
- [ ] **Privacy policy URL:** `https://mriganka13.github.io/clearweigh/privacy-policy.html`
- [ ] **Closed testing (personal account created after Nov 13, 2023):** Invite and keep at least **12 real testers opted in continuously for 14 days** before applying for production access. (Tip: recruit early testers from GitHub Releases!)
