# Clear Weigh

[![Latest release](https://img.shields.io/github/v/release/mriganka13/clearweigh?label=release)](https://github.com/mriganka13/clearweigh/releases/latest)
[![Total downloads](https://img.shields.io/github/downloads/mriganka13/clearweigh/total?label=downloads)](https://github.com/mriganka13/clearweigh/releases)
[![License: MIT](https://img.shields.io/github/license/mriganka13/clearweigh)](LICENSE)

**Private, open-source Bluetooth scale sync for Android Health Connect & Google Health.**

Clear Weigh connects directly to compatible Bluetooth Low Energy (BLE) smart scales—including select models sold as **Weight Watchers (WW) by Conair** and **Renpho / QN-Scale**—records weight and body composition locally on your phone, and syncs them to **Android Health Connect** (feeding **Google Health**, formerly Fitbit, and any other connected health app) with no accounts, no cloud servers, and no ads.

> **Disclaimer:** Clear Weigh is an independent open-source project and is not affiliated with, endorsed by, or sponsored by WW International, Conair LLC, Chipsea, Renpho, Yolanda/Qingniu, or Google.

## Screenshots

| Weigh | History | Sync | Scale |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/01-weigh.png" alt="Clear Weigh live weigh-in screen" width="210" /> | <img src="docs/screenshots/02-history.png" alt="Clear Weigh history trend chart" width="210" /> | <img src="docs/screenshots/03-sync.png" alt="Clear Weigh Health Connect sync screen" width="210" /> | <img src="docs/screenshots/04-scale.png" alt="Clear Weigh scale pairing and profile screen (MAC and profile redacted)" width="210" /> |

## Features

- **Reliable single-queue BLE engine** — uses explicit `TRANSPORT_LE`, serialized GATT operations, wake-up scanning, retry backoff, and deduplication of repeated scale packets.
- **Health Connect integration** — immediately writes `Weight`, `Body Fat %`, `Body Water Mass`, `Lean Body Mass`, `Bone Mass`, `Basal Metabolic Rate`, and optional `Height` using deterministic `clientRecordId` values (never duplicates on re-sync).
- **100% on-device history, bulk delete & CSV export** — WAL-enabled SQLite database keeps all weigh-ins permanently on your phone, with an interactive trend chart (`7D`, `30D`, `90D`, `All`), per-reading sync status, long-press multi-select bulk delete (with optional batched Health Connect removal), and one-tap CSV export (no storage permission required).
- **Adaptive Material 3 UI** — works cleanly on standard portrait and landscape Android phones, tablets, and foldables (bottom nav on compact widths, safe-area-aware navigation rail + dual-pane layout on wide screens).
- **Built-in BLE GATT Inspector** — discover services, characteristics, and live raw hex frames directly from any scale and copy/share a diagnostic report to help add support for new scale models.

## Scale Compatibility

| Protocol / Family | Status | Notes |
|---|---|---|
| **QN-Scale / Renpho (`0xFFE0` / `0xFFE1`–`0xFFE4`)** | **Verified on hardware** | Weight, impedance (`Ω`), and profile-based body composition (body fat %, water %, skeletal muscle %, bone mass, lean mass, BMR) verified live on a `QN-Scale` (`protocolType 0x15`) with Pixel Fold (Android 17). *Save your Height, Age, and Sex in **Scale → Units & Profile** to enable body composition calculations.* |
| **Chipsea-BLE `0xFFF0` / `0xFFF1` / `0xFFF2` (`0xCA 0xA0 0xF3/F4`)** | **Verified on hardware** | Weight, body fat %, body water %, muscle %, bone mass, and BMI verified live on a Conair/WW `Chipsea-BLE` scale with Pixel Fold (Android 17). *Please verify bone mass unit against your scale LCD.* |
| **Chipsea-BLE v1.0 / v1.1 (`0xCA 0x10 / 0x11`)** | Implemented (unit-tested) | Decodes single-frame and multi-packet live/history frames; sends user/time sync on `0xFFF2`. |
| **Bluetooth SIG WSS / BCS (`0x181D` / `0x181B`)** | Implemented (unit-tested) | Standard adopted Weight Scale and Body Composition services. |
| **Medisana / Trisa / Conair (`0x78B2` / `0x7802`)** | Implemented (unit-tested) | `0x8A21` weight, `0x8A22` body comp, `0x8A81` RTC sync. |
| **Yunmai (`0xFFE0` / `0xFFE5`)** | Implemented (unit-tested) | `0x0D` framing with XOR checksum. |
| **Lefu / Fitdays (`0xFFB0`)** | Implemented (unit-tested) | `AC 02` framing with checksum. |
| **Other BLE scales** | Inspectable | Use **Scale → Inspect** to capture GATT services & raw hex packets and open an issue. |

## Install

### Option 1: GitHub Releases (recommended right now)

1. **Find and download the APK**
   - Go directly to the [**Latest Release page**](https://github.com/mriganka13/clearweigh/releases/latest) (or browse all versions on the [**Releases page**](https://github.com/mriganka13/clearweigh/releases)).
   - *Finding it manually from this repo:* on desktop, click **Releases** in the right-hand sidebar; on mobile, scroll down past the file list to **Releases**.
   - Expand **Assets** (if collapsed) and tap the file ending in **`.apk`** (for example, `ClearWeigh-v1.1.3.apk`). You do **not** need the *Source code (zip)* or *Source code (tar.gz)* files.
   - If your browser asks whether to keep the file because it might be harmful, confirm **Download anyway** / **Keep** (Android shows this warning for any `.apk` downloaded outside Google Play).

2. **Install the APK on your Android phone (Android 9 or newer)**
   - Once the download finishes, tap the notification or open your **Files** app → **Downloads** and tap the `.apk` file.
   - If Android says your browser or Files app *"isn't allowed to install unknown apps"*, tap **Settings**, toggle on **Allow from this source**, press **Back**, and tap **Install**. *(You can turn that toggle back off afterward if you prefer.)*
   - If **Google Play Protect** displays a prompt about installing an unrecognized app, tap **More details** → **Install anyway** (this happens only because the app is not yet on the Play Store).
   - Tap **Open** when installation finishes. *(Note: some work/school-managed phones block sideloaded APKs.)*

3. **First-time setup in Clear Weigh**
   - Open **Clear Weigh → Sync → Grant Permissions** to connect **Android Health Connect**.
   - On Android 14+, go to **Settings → Security & privacy → Privacy controls → Health Connect → App permissions → Google Health (Fitbit)** and allow reading Body measurements.
   - Open **Clear Weigh → Scale**, step onto your scale to wake it up, and tap **Scan**, then **Pair & Connect** next to your scale.
   - *(Optional for impedance-only scales like `QN-Scale / Renpho`)* Save your **Height**, **Age**, and **Sex** in **Scale → Units & Profile** to enable body composition calculations.

> **Updating to a newer version later:** Download the new `.apk` from the Releases page and install it directly over your existing app—do **not** uninstall first. Your saved weigh-in history stays intact when upgrading between official releases signed with the same key. (You can also back up anytime via **History → Export CSV**.)

> **Optional verification:** If you want to verify the download wasn't altered, compare its SHA-256 checksum against the hash listed in the release notes.

### Automatic updates with Obtainium
If you prefer automatic update notifications without the Play Store, install [Obtainium](https://github.com/ImranR98/Obtainium), tap **Add App**, and paste:
```text
https://github.com/mriganka13/clearweigh
```
Obtainium tracks GitHub Releases and installs new `ClearWeigh-*.apk` builds directly over your existing app while keeping your local history intact.

### Option 2: Build from source
```bash
./gradlew testDebugUnitTest assembleDebug
```
To produce a signed release build (APK/AAB), create a gitignored `keystore.properties` in the repo root:
```properties
storeFile=path/to/upload.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=upload
keyPassword=YOUR_KEY_PASSWORD
```
Then run:
```bash
./gradlew assembleRelease bundleRelease
```

## Privacy

- All measurements and profile settings stay strictly on your device.
- Debug BLE packet logging (`Log.d`) is gated behind `BuildConfig.DEBUG` and disabled in release builds.
- Minimum-necessary Health Connect permissions: only `READ_WEIGHT` is requested for read-back verification, plus `WRITE_*` permissions for the metrics Clear Weigh exports.
- Full policy: [Privacy Policy](https://mriganka13.github.io/clearweigh/privacy-policy.html) (matches the in-app **Health Data & Privacy** screen).

## Helping Add Your Scale Model

If your scale connects as **Unknown (Inspectable GATT)** or doesn't decode readings properly:
1. Open **Clear Weigh → Scale → Inspect** next to your scale.
2. Step onto the scale and wait for the reading to lock.
3. Tap the **Copy** or **Share** icon in the **BLE GATT Inspector**.
4. Open a GitHub Issue with the scale model number (from the bottom label), the diagnostic report, and the exact numbers displayed on your scale's screen.

## License

[MIT License](LICENSE)
