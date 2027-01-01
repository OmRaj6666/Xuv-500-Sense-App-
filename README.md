<div align="center">

<img src="docs/logo/xuv500-sense.webp" width="128" alt="Xuv 500 Sense 3D Emblem">

# Xuv 500 Sense

**Native Android companion app built exclusively for the Mahindra XUV500.**

[![Version](https://img.shields.io/badge/version-2.1.2-1D9BF0.svg)](#download-apk)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9337)-3DDC84.svg)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.3.21-7F52FF.svg)](#tech-stack)
[![UI](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4.svg)](#tech-stack)
[![3D Engine](https://img.shields.io/badge/3D-OpenGL%20ES%203.0-FF6B1A.svg)](#key-highlights)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

*One live 3D XUV500 across every screen — real-time telemetry, head-unit media & volume controls, streaming app sync, 3D cabin audio stage, owner-matched paint & HSRP number plates, garage tools, and SOS safety.*

**[Download APK](#download-apk)** · **[Live Demo](#live-demo--walkthrough)** · **[Screenshots](#screenshots)** · **[Architecture](#architecture--flow-diagrams)** · **[Build](#build--verify)**

</div>

---

> **Author & Disclaimer:** Built and maintained by **[Om Raj](https://www.linkedin.com/in/om-raj-vit/)**. *Xuv 500 Sense* is an independent, unofficial project and is **not** affiliated with, endorsed by, or sponsored by Mahindra & Mahindra Ltd. or the original BlueSense developers. Package ID is `org.opensense.app` for clean in-place upgrades.

---

## Download APK

| Release | Version | Size | Android | File / Link |
| --- | --- | --- | --- | --- |
| **Phase 1 Production Release (Signed)** | `v2.1.2` (`versionCode 33`) | `2.8 MB` | Android 8.0+ (API 26–37) | [**Download APK (`Xuv500Sense.apk`)**](https://github.com/OmRaj6666/Xuv-500-Sense-App-/releases/latest/download/Xuv500Sense.apk) |

- **SHA-256 (`Xuv500Sense.apk`, v2.1.2):** `fdcd457ff4170d56ed3dea077460bab28f19898c8380516d8cca6eb720f6fa65` ([verify file](https://github.com/OmRaj6666/Xuv-500-Sense-App-/releases/latest/download/Xuv500Sense.apk.sha256))
- **Signed with:** RSA-4096 release key (built, linted, verified, and published by GitHub Actions)
- **Releases page:** [github.com/OmRaj6666/Xuv-500-Sense-App-/releases](https://github.com/OmRaj6666/Xuv-500-Sense-App-/releases)

> **Install note:** Enable *Install unknown apps* for your file manager/browser on Android, install `Xuv500Sense.apk`, then grant **Nearby devices** (and optional **Notification Access** for live Spotify / YouTube Music sync). If upgrading from an older debug-signed APK, uninstall once first (use **Settings → Back up and restore** to save your garage data).

---

## Live Demo & Walkthrough

<div align="center">

<img src="docs/media/xuv500-sense-demo.gif" width="320" alt="Xuv 500 Sense v2.1.2 live 3D walkthrough">

**Full walkthrough video:** [Watch / Download MP4 (`docs/media/xuv500-sense-demo.mp4`, 465 KB)](docs/media/xuv500-sense-demo.mp4)

</div>

---

## Screenshots

All screenshots below were captured from **Xuv 500 Sense v2.1.2** on the **Android Emulator GPU (OpenGL ES 3.0)** so the live 3D XUV500, solid steel roof, curved HSRP plates, translucent cabin seats, and 3D Sony/JBL/tweeter drivers appear exactly as on a phone. Screens showing range, economy, tyres, plate, and paint use sample saved data (`Pearl White`, `W8`, `MH 02 AB 5005`) with no car connected.

| Welcome (Volcano Black 3D) | Car (Dark Mode) | Car (Light Showroom) | Climate (3D Cabin) |
| :---: | :---: | :---: | :---: |
| ![Welcome 3D XUV500](docs/screenshots/v2.1.2/welcome.png) | ![Car Dashboard Dark](docs/screenshots/v2.1.2/car.png) | ![Car Dashboard Light](docs/screenshots/v2.1.2/car-light.png) | ![Climate Control 3D Cabin](docs/screenshots/v2.1.2/climate.png) |

| Media (3D Sony/JBL/Tweeters) | Tyres (TPMS) | Lights & Wipers | Trips |
| :---: | :---: | :---: | :---: |
| ![Media with 3D Sony/JBL/Tweeters](docs/screenshots/v2.1.2/media.png) | ![Tyres TPMS 3D](docs/screenshots/v2.1.2/tyres.png) | ![Lights and Wipers Top-Down 3D](docs/screenshots/v2.1.2/lights.png) | ![Trips 3D Side Profile](docs/screenshots/v2.1.2/trips.png) |

| Garage (Rear 3/4 3D) | Owner & HSRP Plate | SOS Safety | Settings |
| :---: | :---: | :---: | :---: |
| ![Garage Rear 3D](docs/screenshots/v2.1.2/garage.png) | ![Owner Details 3D](docs/screenshots/v2.1.2/owner.png) | ![SOS Safety Front 3D](docs/screenshots/v2.1.2/sos.png) | ![Settings](docs/screenshots/v2.1.2/settings.png) |

---

## Key Highlights

- **Real-Time 3D Mahindra XUV500 (OpenGL ES 3.0)**
  - Procedurally modelled Type 1 XUV500 silhouette with 7-slot tooth grille, dual projector headlamps & eyebrow DRLs, cheetah-whisker fog surrounds, vertical paw door handles, rear haunch, vertical pillar tail lamps, rear chrome strip, spoiler, and solid body-coloured steel roof (no sunroof).
  - **Owner-Matched Paint Colour:** Factory Mahindra paint swatch picker (`Pearl White`, `Volcano Black`, `Satin Silver`, `Dolphin Grey`, `Tuscan Red`, `Opulent Purple`, `Amazon Green`, `Arctic Blue`, `Sunset Orange`, `Lakeside Brown`) plus custom colours / `#RRGGBB` hex converted to linear PBR space.
  - **Live 3D HSRP Number Plates:** Curved front bumper & rear tailgate plates generated directly from **Garage → Owner and car** (left-to-right on both ends, lifting with the tailgate when opened).
  - **Production-Grade 3D Cabin Audio Stage:** Sculpted 3D-shaded woofer & tweeter drivers on **Media** and **Radio** — **SONY** front doors (ice-blue surround + dark metallic dust cap), **JBL** rear doors (orange-amber surround + orange dome dust cap), and **silk-dome dashboard tweeters** — with dynamic cone excursion and pulsing acoustic wave rings during playback.
- **Automatic Dual-Protocol BlueSense Connectivity**
  - Auto-detects and connects to **both** **Type 1 Visteon (`ED…EE` + CRC-16/XMODEM)** and **New Age (2015+ nibble-framed)** head units over Bluetooth Classic SPP (`00001101-0000-1000-8000-00805F9B34FB`) with zero manual protocol switching.
  - Secure-first RFCOMM order for `W4`/`W6`/`W8` trims speeds up Type 1 pairing; throttled ACKs keep high-frequency live speed streams from saturating the outgoing command queue.
- **Music Streaming Bridge**
  - Native `MediaSessionManager` / `NotificationListenerService` integration for **Spotify**, **YouTube Music**, **Apple Music**, **JioSaavn**, **Amazon Music**, **Gaana**, **Wynk Music**, **SoundCloud**, **Pocket Casts**, and **Audible**.
  - Live track metadata, album art, seek bar, play/pause/skip, auto-Bluetooth routing, and a dedicated **Phone volume** slider separate from **Car volume**.
- **Obsidian Glass Cockpit UI & Launch Animation**
  - ~1.5 s animated startup splash (`XUV 500 SENSE` / `MAHINDRA XUV500`) with 3D emblem reveal and sweeping ice-blue light bar.
  - Zero-scroll adaptive layouts across phone, small phone, landscape, and tablet — verified by automated `FitTest` checks.
  - **Dark**, **Light**, and **Follow phone** theme modes.
- **Offline Data Persistence**
  - Saves latest `km left`, economy, tyres, lamps, and service state immediately on disconnect (ignoring `0 km` ignition-off sentinels) and clearly labels offline range as **Last known km left**.

---

## Architecture & Flow Diagrams

### 1. System & Module Architecture

```mermaid
flowchart LR
    HU["XUV500 Head Unit\n(Type 1 Visteon / New Age)"] <--> BT["bluetooth\nRFCOMM SPP & Discovery"]
    BT <--> ENG["core\nVehicleEngine · Decoders · Commands"]
    ENG --> STATE["LiveVehicle State\n& CarMemory"]
    MEDIA["Streaming Apps\nSpotify · YT Music · Apple Music"] <--> BRIDGE["app/media\nStreamingBridge"]
    STATE --> UI["app\nJetpack Compose UI"]
    BRIDGE --> UI
    STATE --> CAR3D["car3d\nOpenGL ES 3.0 Renderer"]
    CAR3D --> UI
    STATE --> NOTIF["Notifications · Widget · SOS"]
    UI --> ACT["core/CarActions"]
    ACT --> ENG
```

### 2. Dual-Protocol Connection & Telemetry Sequence

```mermaid
sequenceDiagram
    participant App as Xuv 500 Sense
    participant BT as Bluetooth SPP Socket
    participant HU as XUV500 Head Unit

    App->>BT: Open RFCOMM SPP (secure-first for W4/W6/W8)
    BT-->>App: Socket connected
    alt Type 1 Visteon (ED…EE + CRC-16/XMODEM)
        App->>HU: Startup notify (11/05/01 [01])
        HU-->>App: Framed ED…EE telemetry (L02/01, L02/03, L03/01, L04/01, L04/02, L01/05)
        App->>HU: Poll requests (20/xx [01]) + Alert queries (02/01/02,05,01,04 [01])
        App->>HU: ACK telemetry (throttled on L02/03 speed stream)
        App->>HU: Audio / Volume write (11/04/01 or 11/04/02 [0..45])
    else New Age BlueSense (2015+ nibbles)
        App->>HU: Hello (ID 0) & Configuration (ID 46)
        HU-->>App: Poll (ID 1) + Status frames (ID 6, 10, 13, 19, 20, 22, 23)
        App->>HU: Poll reply + Page selector + Media / HVAC commands
    end
    Note over App,HU: On disconnect, CarMemory persists last valid readings immediately
```

### 3. App Navigation & Screen Flow

```mermaid
flowchart TD
    SPLASH["XuvLaunchSplash (~1.5s)"] --> WELCOME{"First launch?"}
    WELCOME -->|Yes| W["Welcome (Permissions)"] --> CON["Connect"]
    WELCOME -->|No| CAR["Car (Home)"]
    CON --> CAR

    CAR --> LIGHTS["Lights & Wipers"]
    CAR --> TYRES["Tyres (TPMS)"]
    CAR --> WARN["Warnings"]
    CAR --> DRIVE["Drive Mode"]
    CAR --> CABIN["Cabin"]

    CABIN --> CLI["Climate"]
    CABIN --> MED["Media (3D Sony/JBL/Tweeters)"]
    MED --> RADIO["Radio Tuner"]
    MED --> STREAM["Streaming Apps"]

    CAR --> TRIPS["Trips & EcoSense"]
    TRIPS --> REC["Record Trip"]
    TRIPS --> ECO["EcoSense Scores"]

    CAR --> GAR["Garage"]
    GAR --> FUEL["Fuel Log"]
    GAR --> REM["Reminders"]
    GAR --> PAP["Papers"]
    GAR --> OWN["Owner & Car\n(Paint · HSRP Plate · Variant)"]
    GAR --> FIND["Find My Car"]

    CAR --> SOS["SOS (108 / 112 / SMS)"]
    CAR --> SET["Settings\n(Variant · Streaming · Theme · Backup · Om Raj)"]
```

---

## Project Structure

```text
Xuv500Sense/
├── app/                         # Jetpack Compose UI, ViewModel, Navigation, SOS, Widget, Media Bridge
│   └── src/main/kotlin/org/opensense/app/
│       ├── media/               # StreamingBridge & MusicSessionService (10 music apps)
│       ├── storage/             # SettingsStore, GarageStore, DiagnosticReporter
│       ├── ui/                  # Car, Cabin, Drive, Radio, Streaming, Garage, Settings, 3D SpeakerOverlay
│       └── vehicle/             # VehicleHub, CarMemory, ConnectionHistory
├── core/                        # Pure Kotlin domain & protocol layer (no Android dependency)
│   └── src/main/kotlin/org/opensense/core/
│       ├── control/             # CarActions & CarControls
│       ├── model/               # LiveVehicle, VehicleProfile (W3–W11/G AT), Health, Alerts
│       ├── protocol/            # LegacyBlueSenseDecoder, LegacyBlueSenseParser, VehicleSession, VehicleCommands
│       └── session/             # VehicleEngine, HeadUnitLink, RetryPolicy
├── bluetooth/                   # Classic Bluetooth permissions, head-unit matching, RFCOMM SPP sockets
├── car3d/                       # OpenGL ES 3.0 3D engine (Renderer, CarView, Pose, Gl)
│   └── src/main/assets/car/     # car.mesh, car.frag/vert, plate.frag/vert, ground/studio/air shaders
├── tools/                       # Procedural 3D SUV mesh generator (car-shape.js)
├── docs/                        # Protocol specs, compatibility matrix, screenshots, GIF & MP4 demo
└── README.md
```

---

## Hardware Compatibility Matrix

Verified on a real **Type 1 Mahindra XUV500 W8** (`SM-A356E`, Android 17) and documented New Age **2018 W7** findings.

| Capability | Type 1 Visteon (`com.visteon` 0.46) | New Age (`com.contus.mahindra.xuv500` 3.5) |
| --- | --- | --- |
| **Wire Framing** | `ED…EE` + CRC-16/XMODEM | `0x50–0x5F` nibbles + additive sum |
| **Range (DTE) & Economy** | Verified live (`L02/01/7@21`) | Supported (`ID 10`) |
| **Live Vehicle Speed** | Verified stream (`L02/03/2@21`) | Supported (`ID 6`) |
| **Car Volume** | Live read & write `0–45` (`L04/02/2`, `11/04/02`) | Live read & write `0–30` (`ID 20`, `ID 21`) |
| **Source / Media Controls** | Play/pause toggle, next/prev, Radio/BT/USB/iPod/AUX/CD (`11/04/01`) | Play/pause, next/prev, mute, 6 sources, presets (`ID 17–26`) |
| **FM Station Readout** | Verified live (`L04/01/5@21`, e.g. `98.3 MHz`) | Supported (`p.size == 14`) |
| **Climate Status** | Verified live: fan, mode, econ, auto, AC, recirc, cabin °C, outside °C (`L03/01/8@21`) | Supported (`p.size == 21`) |
| **Climate Writes (`+`/`−`, fan, toggles)** | Status-only (no write command in `com.visteon` 0.46 firmware) | Supported (`ID 36`, `ID 38`) |
| **Rear AC Status** | Not broadcast in `L03/01/8@21` | Supported (`ID 36` selector `8`) |
| **TPMS** | Reads `p[7..11]` temps & `p[12..16]` psi (`L01/05/17@21`); marks `0 psi` / `-40 °C` as `No signal` | Supported (`p.size == 50`) |
| **Park / Auto Lamps & Wipers** | Supported (`L02/01/7@21`) | Supported (`p.size == 11`) |
| **Car Health (Beta)** | Not present in Type 1 firmware (hidden automatically) | Experimental (`ID 60` / `155`) |

> **Honesty & Safety Guarantee:** Missing sensor values (such as sleeping/dead TPMS batteries returning `0 psi` / `-40 °C`) are never fabricated, and unverified control frames are never transmitted to the vehicle.

---

## Tech Stack

- **Language:** Kotlin `2.3.21` (JVM 17 bytecode, built with JDK 21)
- **UI:** Jetpack Compose (BOM `2026.09.00`), Material 3, Obsidian Glass theme
- **3D Rendering:** OpenGL ES 3.0 (`TextureView`, GLSL shaders, procedural SDF mesh)
- **Concurrency:** Kotlin Coroutines & StateFlow
- **Build System:** Gradle `9.5.0` · Android Gradle Plugin `9.3.0`
- **Testing:** JUnit + Kotlin Test + Robolectric `4.18.1` + Compose UI Test (`FitTest`)

---

## Requirements

- **Device:** Android 8.0 (`minSdk 26`) through Android 17 (`targetSdk 37`)
- **Build environment:** JDK 21, Android SDK Platform `37.0`, Build Tools `36.0.0`+
- **Hardware:** Paired Classic Bluetooth Mahindra XUV500 head unit

---

## Build & Verify

### macOS / Linux

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"

bash ./gradlew :core:test :car3d:testDebugUnitTest :app:assembleDebug :app:testDebugUnitTest --tests '*FitTest*'
```

### Windows (PowerShell)

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

.\gradlew.bat :core:test :car3d:testDebugUnitTest :app:assembleDebug :app:testDebugUnitTest --tests '*FitTest*'
```

### Verified Test Suite (`v2.1.2`)

- `:core:test` — **116 tests, 0 failures, 0 errors** (CRC-16/XMODEM, framing/resync, real `SM-A356E` captures, command vectors, session lifecycle)
- `:car3d:testDebugUnitTest` — **8 tests, 0 failures, 0 errors**
- `:app:testDebugUnitTest --tests '*FitTest*'` — **7 tests, 0 failures, 0 errors** (phone, small phone, away, sideways, tablet, tablet sideways)

### Signed Release Builds

Provide signing credentials via environment variables or `~/.gradle/gradle.properties` (never commit keys):

```properties
XUV_KEYSTORE=/path/to/release.jks
XUV_KEYSTORE_PASSWORD=***
XUV_KEY_ALIAS=***
XUV_KEY_PASSWORD=***
```

---

## Privacy & Security

- **Local-first:** Garage records, fuel log, reminders, owner details, HSRP plate, paint colour, and last-seen readings stay in private on-device storage.
- **Zero ads, accounts, or analytics.**
- **Sanitized diagnostics:** Optional problem reports contain only frame shapes/compact hex (≤32 bytes), Android/app versions, and event codes — never VINs, MAC addresses, phone numbers, GPS coordinates, or Bluetooth names.
- See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md).

---

## Documentation

- [Legacy Type 1 Visteon Protocol](docs/protocol-legacy.md)
- [New Age BlueSense Protocol](docs/protocol-new.md)
- [Compatibility Matrix](docs/compatibility.md)
- [Architecture Overview](docs/architecture.md)
- [Live Integration Notes](docs/live-integration.md)
- [Testing Guide](docs/testing.md)
- [Contributing](CONTRIBUTING.md)
- [Privacy Policy](PRIVACY.md)
- [Security Policy](SECURITY.md)

---

## Author

- **Created & Maintained by:** **[Om Raj](https://www.linkedin.com/in/om-raj-vit/)**
- **License:** [MIT License](LICENSE)
