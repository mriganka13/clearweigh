# Clear Weigh — Google Play Store Listing Copy

Ready-to-paste copy and form answers for **Clear Weigh** (`io.github.mriganka13.clearweigh`).

---

## App Details
- **App name** *(11 / 30 chars)*:
  ```text
  Clear Weigh
  ```
- **Short description** *(69 / 80 chars)*:
  ```text
  Private Bluetooth smart scale sync for Health Connect & Google Health
  ```
- **Category:** Health & Fitness
- **Tags / keywords:** Health Connect, weight tracker, body composition, smart scale, Bluetooth scale
- **Privacy Policy URL:** `https://mriganka13.github.io/clearweigh/privacy-policy.html`
- **Website:** `https://mriganka13.github.io/clearweigh/`
- **Source code:** `https://github.com/mriganka13/clearweigh`

---

## Full Description *(paste into Play Console — under 4,000 chars)*

```text
Clear Weigh is a fast, private, open-source Android app that connects directly to compatible Bluetooth Low Energy (BLE) smart scales and syncs your measurements to Android Health Connect—so Google Health (formerly Fitbit) and your other authorized health apps stay up to date automatically.

No accounts. No remote servers. No ads. No tracking.

WHY CLEAR WEIGH
• Reliable Bluetooth connections: Built with a serialized single-queue BLE engine, wake-up scanning, retry backoff, and duplicate packet filtering so weigh-ins capture cleanly.
• Instant Health Connect sync: Writes weight, body fat percentage, body water mass, lean body mass, bone mass, basal metabolic rate (BMR), and optional height immediately after each weigh-in—using stable record IDs so re-syncing never creates duplicates.
• 100% on-device history: Every reading stays stored locally in an on-device database with interactive 7D, 30D, 90D, and All-time trend charts, change deltas, and long-press bulk delete (with optional Health Connect removal).
• One-tap CSV export: Export your entire history (in both kg and lb) straight to Downloads or Google Drive using Android's system file picker—no extra storage permissions required.
• Built for every screen: Clean Material 3 interface designed for portrait phones, landscape screens, tablets, and foldables.
• Built-in BLE GATT Inspector: View discovered GATT services, characteristics, and raw hex frames, and copy or share a diagnostic report if your scale needs a new decoder.

COMPATIBLE SCALES
• Select models sold as Weight Watchers (WW) by Conair (verified on Chipsea-BLE 0xFFF0/0xFFF1/0xFFF2)
• QN-Scale / Renpho (verified on 0xFFE0/0xFFE1–0xFFE4 with full body composition)
• Standard Bluetooth SIG Weight Scale (0x181D) and Body Composition (0x181B) scales
• Medisana / Trisa 0x78B2/0x7802 scales
• Chipsea / OKOK v1.0 & v1.1 GATT scales
• Yunmai (0xFFE0) and Lefu / Fitdays (0xFFB0) scales
• Other BLE scales can be inspected with the built-in GATT Inspector.

PRIVACY FIRST
• All measurements and optional profile details (unit preference, height, age, biological sex, user slot) stay on your device.
• On Android 12+, Nearby Devices permissions use neverForLocation—no GPS access needed.
• Only minimum-necessary Health Connect permissions are requested (write access for synced body metrics plus Read Weight solely to confirm recent entries in the Sync tab).
• Open source under the MIT License: https://github.com/mriganka13/clearweigh

DISCLAIMER
Clear Weigh is an independent open-source project and is not affiliated with, endorsed by, or sponsored by WW International, Conair LLC, Chipsea, Renpho, Yolanda/Qingniu, or Google.
```

---

## Release Notes (`What's new` for v1.1.3 — ≤500 chars)

```text
• Added verified QN-Scale / Renpho (0xFFE0) support with weight, impedance, and body composition (save Height, Age & Sex in Scale → Units & Profile).
• Added long-press bulk delete in History with checkboxes, All/None toggle, and batched Health Connect removal.
• Improved QN-Scale vs. Yunmai detection and handshake (0x13/0x02/0x20).
• Includes full Health Connect compliance, CSV export, and Chipsea-BLE 0xFFF0 support.
```

---

## Store Assets in This Folder
- **App icon:** `play-store/icon-512x512.png` (`512 × 512`, full-bleed opaque PNG)
- **Feature graphic:** `play-store/feature-graphic-1024x500.png` (`1024 × 500`, 24-bit RGB PNG, no alpha)
- **GitHub social preview:** `play-store/social-preview-1280x640.png` (`1280 × 640`, 24-bit RGB PNG, no alpha)
- **Screenshots:** 4 Pixel Fold cover-screen PNGs (`1080 × 2092`) ready in `docs/screenshots/` (`01-weigh.png`, `02-history.png`, `03-sync.png`, `04-scale.png` with MAC/height/age redacted).

---

## Play Console Form Quick Answers
- **Ads:** No, my app does not contain ads.
- **App access:** All functionality is available without special access / no login required.
- **Data safety:**
  - Does your app collect or share any required user data types? **No** (all data is processed locally on-device and only written to Android Health Connect when the user grants permission).
  - Deletion: Users can delete individual or bulk-selected readings (long-press in the **History** tab, with an option to also remove them from Health Connect), revoke permissions in **Settings → Health Connect**, or uninstall the app.
- **Health apps declaration:** Fitness & wellness → Body measurements (Health Connect).
- **Health Connect permission justifications:**
  - `READ_WEIGHT`: Displays recent weight entries in the Sync tab so the user can confirm syncing succeeded.
  - `WRITE_WEIGHT`, `WRITE_BODY_FAT`, `WRITE_BODY_WATER_MASS`, `WRITE_BONE_MASS`, `WRITE_LEAN_BODY_MASS`, `WRITE_BASAL_METABOLIC_RATE`, `WRITE_HEIGHT`: Saves measurements captured from the user's Bluetooth scale (or manual entry) into Android Health Connect so apps authorized by the user (such as Google Health / Fitbit) can access them.
