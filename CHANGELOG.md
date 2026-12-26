# Changelog

## 1.1.3 — 2026-12-26
- Added **`QN-Scale / Renpho (FFE0)`** protocol support (`QnScaleFfe0Protocol`): handles `0x12` info handshake, `0x13` unit config on `0xFFE3`, `0x02` time sync on `0xFFE4`, `0x14` → `0x20` ack, and `0x10` live/final weight + raw impedance decoding (verified live on hardware `A4:C1:38:C5:4A:9B` at `86.05 kg`, `516 Ω`).
- Added calibrated body composition estimates (`QnBodyComposition`, MIT-licensed `renpho-escs20m` coefficients) computing BMI, body fat %, body water % / mass, skeletal muscle % / mass, bone mass, lean body mass, and BMR when the user's profile height is configured (closely matching Renpho Health output; ~0.6% body fat delta at `5'4"` vs. Renpho's `~5'3.6"` height setting, bone mass within `~0.02 kg`).
- Updated `ProtocolRegistry` to distinguish `QN-Scale / Renpho` (`0xFFE0` with `0xFFE1`/`0xFFE3`) from Yunmai (`0xFFE0` with `0xFFE4` notify), and added `reset()` / `buildReplyCommands()` hooks in `ScaleProtocol` and `ScaleBleManager`.
- Added **bulk delete** in **History**: long-press any reading to enter multi-select mode with checkboxes, **All/None** toggle for the active range, **Back** to exit, and a confirmation dialog with batched Health Connect deletion (surfaces a warning if Health Connect deletion is incomplete or unpermitted).
- Added Yolanda / Renpho device manufacturer attribution in `HealthConnectSyncManager`.

## 1.1.2 — 2026-12-20
- Brought in-app **Privacy Rationale** (`PermissionsRationaleActivity`) into verbatim parity with `docs/privacy-policy.html` (package ID, Health Connect Limited Use clause, **Diagnostics & Logging**, and clickable GitHub/policy links).
- Added source app **name and icon attribution** (`PackageManager.getApplicationInfo`, no `QUERY_ALL_PACKAGES`) in **Sync → Recent in Health Connect**.
- Added `height_from_scale` provenance tracking (SQLite `DB_VERSION = 2` migration) so `HeightRecord` uses `Metadata.manualEntry` for manual profile heights and `Metadata.autoRecorded(Device.TYPE_SCALE)` only for scale-measured heights.
- Updated Android ≤13 Health Connect Play Store redirect with `url=healthconnect://onboarding`, `overlay`, and `callerId` extras.
- Added double-cancel permission fallback banner with **Manage access**, updated **Choose data to share** / **Manage access** labels, renamed the sync toggle to **Sync with Health Connect** (pauses automatic preview reads when toggled off), and neutralized remaining `"WW"` UI strings.
- Expanded `README.md` with clickable **Releases** links and novice-friendly Android APK installation instructions.

## 1.1.1 — 2026-12-20
- Clarified **BLE GATT Inspector** instructions in the **Scale** tab so users tap **Inspect** in the app (next to their discovered scale or **Inspect GATT** on their paired scale) rather than looking for a button on the scale itself.
- Added Google Play Store graphics (`play-store/icon-512x512.png`, `play-store/feature-graphic-1024x500.png`) and ready-to-paste store listing & compliance copy (`play-store/STORE_LISTING.md`).

## 1.1.0 — 2026-12-20
- Added one-tap **CSV export** in the **History** tab (uses Android Storage Access Framework — no extra storage permissions required; includes formula-injection-safe escaping and both `kg` and `lb` columns).
- Clarified compatible hardware note in `README.md` to reference Weight Watchers (WW) by Conair descriptively.

## 1.0.0 — 2026-12-19
- Initial open-source release of **Clear Weigh** (`io.github.mriganka13.clearweigh`).
- Verified live capture and deduplication on Conair/WW `Chipsea-BLE` (`0xFFF0`/`0xFFF1`/`0xFFF2`, `0xCA 0xA0 0xF3/F4` 20-byte protocol).
- Added unit-tested decoders for Chipsea-BLE v1.0/v1.1 (`0x10`/`0x11`), Bluetooth SIG WSS/BCS (`0x181D`/`0x181B`), Medisana/Trisa (`0x78B2`/`0x7802`), Yunmai (`0xFFE0`), and Lefu/Fitdays (`0xFFB0`).
- Added built-in BLE GATT Inspector with duplicate collapse and Copy/Share diagnostic reports.
- Added instant Android Health Connect sync (`Weight`, `Body Fat`, `Body Water Mass`, `Lean Body Mass`, `Bone Mass`, `BMR`, optional `Height`) feeding Google Health / Fitbit.
- Trimmed Health Connect permissions to minimum-necessary (`READ_WEIGHT` + `WRITE_*` only) and gated BLE logcat output behind `BuildConfig.DEBUG`.
- Enabled R8 minification & resource shrinking for release builds with optional `keystore.properties` / env-var signing.
- Polished adaptive Material 3 layout for standard portrait phones, short landscape phones with camera cutouts, tablets, and foldables.
