<div align="center">

# dialPlate

**Display Real-Time CGM Glucose Readings on Your Watch Face — 100% Local, Zero Cloud**

English | [简体中文](./README.zh-CN.md)

[![Build Debug APK](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml/badge.svg)](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-1B6B46.svg)](./LICENSE)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20HarmonyOS%204.x-3DDC84.svg)](#platform--phone-brand-compatibility)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF.svg)](./app/build.gradle.kts)
[![Watch](https://img.shields.io/badge/Tested-HUAWEI%20WATCH%20GT%205%20Pro-black.svg)](#quick-start)

</div>

---

## Overview

Lightweight smartwatches such as the **HUAWEI WATCH GT 5 Pro** (Lite Wearable / HarmonyOS) do not allow third-party `.hwt` watch faces or background apps to pull live external CGM data directly over the network.

**dialPlate** solves this cleanly on-device without any cloud server: it captures real-time continuous glucose monitoring (CGM) readings on your Android phone, writes a single rolling, alarm-free event into the system calendar (e.g., `6.4→ +0.2`), and lets your watch's native **"Next Schedule"** complication mirror the glucose value within seconds.

---

## Key Features

- **100% Local Zero-Cloud Closed Loop**: Works completely offline — no personal server, VPS, or third-party cloud relay required.
- **3-in-1 Local Data Ingestion**:
  - **CGM Notification Listener**: Parses Ottai Health (`com.ottai.tag`) and other CGM persistent notifications in real time (supports `mmol/L`, `mg/dL`, Chinese & English trend phrases, plus custom regex & live raw capture log).
  - **Local Broadcast Receiver**: Listens for `com.eveningoutpost.dexdrip.BgEstimate` intents from xDrip+ / AAPS.
  - **Embedded Loopback Nightscout Server**: Built-in `http://127.0.0.1:17580/api/v1/entries` HTTP endpoint with optional `api-secret` (plain or SHA-1).
- **Clean Rolling Calendar Sync**:
  - Creates a dedicated local sub-calendar (`Glucose Monitor`) so your personal meetings stay untouched (and lets you switch to any writable system calendar in one tap).
  - Updates the exact same event in place with `HAS_ALARM = 0` (zero calendar ring/vibration spam).
  - Automatically expires after a configurable TTL (default **15 minutes**) so stale readings vanish from your watch face instead of misleading you.
- **Split Keep-Alive & Disconnect Channels**: Low-importance silent keep-alive notification (hidable in one tap) separated from a one-shot high-priority disconnect alert when readings stop updating past TTL.
- **Multi-Brand Detection & Bilingual UI**: Auto-detects 8 Android / HarmonyOS 4.x device families with tailored keep-alive instructions and one-tap OEM settings shortcuts, plus instant **Auto / 中文 / English** switching.

---

## Architecture

```mermaid
flowchart LR
    CGM["CGM Sensor & Official App (e.g. Ottai)"] --> N["Notification Listener (com.ottai.tag)"]
    XD["xDrip+ / AAPS"] --> B["Local Broadcast (BgEstimate)"]
    NSApp["Local Uploader / Tool"] --> NS["Loopback Nightscout (127.0.0.1:17580)"]

    N --> Pipe["GlucosePipeline (Dedupe, Delta, Thresholds)"]
    B --> Pipe
    NS --> Pipe

    Pipe --> Cal["CalendarSyncManager (Rolling 15-min Event, No Alarm)"]
    Pipe --> Mon["StaleMonitorState (1-shot Alert after TTL)"]

    Cal --> SysCal["Android System Calendar"]
    SysCal --> Health["Huawei Health App"]
    Health --> Watch["GT 5 Pro Watch Face (Next Schedule)"]
```

---

## Platform & Phone Brand Compatibility

dialPlate runs natively on **Android 8.0+ (API 26–35)** and **HarmonyOS 4.x / EMUI** with automatic brand detection and tailored background settings shortcuts:

| Platform / Brand | Status | Recommended Background / Keep-Alive Settings |
| :--- | :---: | :--- |
| **Xiaomi / Redmi / POCO** (HyperOS / MIUI) | ✅ Verified | Set `Ottai`, `Huawei Health`, and `dialPlate` to Battery Saver **No restrictions**, enable **Autostart**, and lock in Recents. |
| **Huawei** (HarmonyOS 4.x / EMUI) | ✅ Supported | Settings → Apps → App launch → **Manage manually** (enable Auto-launch, Secondary launch, Run in background). |
| **Honor** (MagicOS) | ✅ Supported | Settings → Apps → App launch → **Manual** (enable all 3 background toggles) and lock in Recents. |
| **OPPO / OnePlus / Realme** (ColorOS) | ✅ Supported | App Info → Battery usage → Enable **Allow background activity** & **Allow auto-launch**, then lock in Recents. |
| **vivo / iQOO** (OriginOS / Funtouch OS) | ✅ Supported | i Manager → allow **Autostart** & **High background power consumption**, and lock in Recents. |
| **Samsung** (One UI) | ✅ Supported | App Info → Battery → **Unrestricted**, and add to **Never auto sleeping apps**. |
| **Meizu** (Flyme) | ✅ Supported | Phone Manager → Permissions → **Keep running in background** & **Autostart**, and lock in Recents. |
| **Google Pixel / Generic Android** | ✅ Supported | App Info → App battery usage → **Unrestricted**; keep Huawei Health Calendar Sync enabled. |
| **HarmonyOS NEXT (5/6)** | ⚠️ Cloud Relay Needed | Sandbox blocks cross-app notification reading (`@SystemApi`). Requires Ottai cloud Nightscout relay → signed `CalendarKit` app. |
| **iPhone (iOS)** | ⚠️ Cloud Relay Needed | iOS sandbox forbids reading other apps' notifications. Use Ottai cloud Nightscout relay → iOS Shortcuts / Sugarmate (`EventKit`). |

---

## Watch Face Display Format

The formatted calendar event title omits redundant timestamps because the watch's **Next Schedule** card renders the active time window (`HH:mm-HH:mm`) underneath automatically:

| Condition | Default Threshold | Watch Face Title | Meaning |
| :--- | :---: | :--- | :--- |
| **Normal range** | `3.9 – 10.0 mmol/L` | `6.4→ +0.2` | Glucose `6.4`, steady, `+0.2` from prior reading |
| **High glucose** | `> 10.0 mmol/L` | `▲11.2↑ +0.5` | High prefix `▲`, rising `↑`, `+0.5` change |
| **Low glucose** | `< 3.9 mmol/L` | `▼3.6↓ -0.4` | Low prefix `▼`, falling `↓`, `-0.4` change |
| **First reading / >30m gap** | — | `6.4→` | Delta omitted when no recent prior reading exists |
| **No update for >15 min** | Configurable (`5–60 min`) | *(Disappears)* | Event ends automatically; one disconnect alert is sent |

---

## Quick Start

1. **Download & Install APK**:
   - Download the latest **`dialPlate-debug-apk`** artifact from the [GitHub Actions](https://github.com/Zld1994/dialPlate/actions/workflows/build-apk.yml) page and install it on your phone.
2. **Grant Core Permissions**:
   - Open **dialPlate** (switch UI language anytime via **Auto / 中文 / English** at the top).
   - Grant **Notification Access**, **Calendar Read/Write**, **Post Notifications**, and **Ignore Battery Optimization**.
3. **Hide the Persistent Keep-Alive Notification (Optional)**:
   - Android requires a foreground notification while keeping background services & `127.0.0.1` active.
   - Tap **Hide** in the permissions card and toggle off **only `Silent Keep-Alive`** — your `CGM Disconnect Alert` channel remains active.
4. **Apply Phone-Specific Background Settings**:
   - Follow the auto-detected brand guide on the home screen (or tap **Open Phone Background / App Settings**) for your CGM app, Huawei Health, and dialPlate.
5. **Configure Huawei Health & Watch Face**:
   - In **Huawei Health**: `Devices → Your Watch → Device settings → Apps → Calendar` → enable **Sync calendar events to watch**.
   - On **GT 5 Pro**: Long-press a modular watch face → customize a slot → select **Calendar → Next Schedule**.
6. **Verify in One Tap**:
   - Tap **Test Write `6.4→ +0.2`** in dialPlate and check your watch face.
   - If your watch ignores the dedicated local `Glucose Monitor` sub-calendar, select your phone's default calendar in the dropdown and tap Test Write again.

---

## 3-in-1 Local Data Sources

1. **CGM Notification Listener (Primary)**:
   - Default package: `com.ottai.tag` (verified against live notifications like `4.9 mmol/L → · 更新时间：下午11:11` as well as English formats such as `6.4 mmol/L ↗ · Updated: 11:11 PM`).
   - Supports comma-separated package IDs and an optional custom regex (capture group 1) for other CGM apps.
2. **Local Broadcast (xDrip+ / AAPS)**:
   - Listens for `com.eveningoutpost.dexdrip.BgEstimate` (`Extras.BgEstimate`, `Extras.BgSlopeName`, `Extras.Time`).
3. **Embedded Local Nightscout (`127.0.0.1`)**:
   - Default endpoint: `http://127.0.0.1:17580/api/v1/entries` (`GET /api/v1/status.json`, `GET /api/v1/entries.json`, `POST /api/v1/entries`).
   - Example local test via ADB or terminal on-device:
     ```bash
     curl -X POST http://127.0.0.1:17580/api/v1/entries \
       -H "Content-Type: application/json" \
       -d '[{"type":"sgv","sgv":115,"direction":"FortyFiveUp"}]'
     ```

---

## Build from Source & CI

- **Requirements**: JDK 17, Android SDK (`compileSdk = 35`, `minSdk = 26`), Gradle `8.10.2`.
- **Run Unit Tests & Build Debug APK**:
  ```bash
  gradle testDebugUnitTest assembleDebug --stacktrace
  ```
- Output APK path: `app/build/outputs/apk/debug/app-debug.apk`.
- Every push to `main` and every pull request automatically runs tests and uploads the Debug APK via [build-apk.yml](.github/workflows/build-apk.yml).

---

## Medical Disclaimer

> [!WARNING]
> **dialPlate** is an unofficial, open-source display bridge intended strictly for convenience and trend awareness. Smartwatch synchronization, OEM battery management, and Bluetooth relays can introduce delays or dropouts. **Never make insulin dosing or urgent hypoglycemia/hyperglycemia treatment decisions based solely on smartwatch readings** — always verify with your official CGM app or a blood glucose meter.

---

## Contributing & License

- Contributions are welcome! See [CONTRIBUTING.md](./CONTRIBUTING.md) for guidelines on submitting new CGM notification samples, OEM guides, and pull requests.
- Licensed under the [MIT License](./LICENSE).
