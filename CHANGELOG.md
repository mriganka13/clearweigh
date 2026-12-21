# Changelog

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
