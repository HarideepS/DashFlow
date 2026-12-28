# DashFlow — Lightweight OEM Car Launcher (Android 8.0+ & 1GB–2GB RAM Optimized)

## Contour 1.0.8 · Test build

This branch contains an Android 8.0+ preview of DashFlow. The **Latest APK** link in the original project guide below points to the stable release. To try Contour, build this branch with `./gradlew :app:assembleDebug` or download **DashFlow-APK** from the successful [Android build](https://github.com/HarideepS/DashFlow/actions/workflows/android-build.yml) for this change. GitHub requires sign-in for workflow artifacts. Extract the ZIP and install one APK, as both files contain the same build.

Contour installs as `com.automotive.swiftlauncher.contour` alongside the original launcher. It uses its own storage and permissions. CI builds use debug signing and may have a different signature from a previous test APK. You can explore it from the app drawer without making it the default Home app.

![Contour dashboard preview with a WagonR, sample speed, and active media controls](assets/contour-wagonr.png)

- **All Apps** — Hold an icon to hide it. Under **Hidden apps**, tap to launch or hold to restore. Search stays within the selected tab. Hiding only filters the drawer. It leaves pinned shortcuts and boot assignments intact.
- **Vehicle** — Tap the car or pencil to choose Swift, WagonR, Dzire, Bolero, a silhouette or your own photo. The three new WebP illustrations were AI-generated. Custom names are preserved.
- **Settings** — Hold Settings to open Vehicle, Appearance, Driving or System. The launcher uses one dashboard configuration. Cancel discards pending changes, including the photo and boot app.
- **Controls** — Unavailable or stale GPS speed displays as `--`. Brightness and mute labels reflect the current state. The dock stays in place as the media bar opens or closes.

[See the Hidden apps preview](assets/contour-hidden-apps.png) · [Report an issue](https://github.com/HarideepS/DashFlow/issues)

**Testing on a head unit?** While parked, try a cold start, a media session and your usual shortcuts. Please share your unit model, Android version, RAM, resolution and what got in your way. Hide personal details such as registration numbers and locations before sharing screenshots. Local tests use Robolectric on API 27. Run them with `./gradlew :app:testDebugUnitTest --no-configuration-cache`.

---

## Original DashFlow release guide

<div align="center">

[![Download Latest APK](https://img.shields.io/badge/Download-Latest%20APK-00C853?style=for-the-badge&logo=android&logoColor=white)](https://github.com/HarideepS/DashFlow/releases/latest/download/DashFlow-latest.apk)
[![Releases](https://img.shields.io/github/v/release/HarideepS/DashFlow?style=for-the-badge&label=Release&color=4D7DF0)](https://github.com/HarideepS/DashFlow/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg?style=for-the-badge)](LICENSE)
[![Android CI](https://github.com/HarideepS/DashFlow/actions/workflows/android-build.yml/badge.svg)](https://github.com/HarideepS/DashFlow/actions/workflows/android-build.yml)

<br/><br/>

<img src="assets/dashboard-preview.jpg" alt="DashFlow Cockpit Dashboard Preview" width="100%" />

<br/><br/>

**DashFlow** is a lightweight, zero-bloat, OEM-styled Android Car Launcher built specifically for low-resource aftermarket Android head units (1GB–2GB RAM running Android 8.0+) as well as your tablet/phone repurposed as a car display — **just download the APK, install, and customize for your car!**

</div>

---

## 📥 Download & Run (No Android Studio Needed)

### Step 1: Download the APK
* 👉 **[Click here to download `DashFlow-latest.apk`](https://github.com/HarideepS/DashFlow/releases/latest/download/DashFlow-latest.apk)**
* *(Or browse all versions & release notes on the **[GitHub Releases](https://github.com/HarideepS/DashFlow/releases)** page.)*

### Step 2: Install on Your Head Unit or Tablet/Phone
If you downloaded directly in the browser on your head unit/tablet/phone, just tap the `.apk` notification and select **Install**. Otherwise, transfer it from your phone or PC using any method below:

* **Option A — Wireless via LocalSend (Recommended):**
  1. Install **[LocalSend](https://localsend.org/)** on both your phone/PC and your Android head unit (or tablet/phone).
  2. Connect both devices to the same Wi-Fi network or mobile hotspot.
  3. Send the downloaded `.apk` via LocalSend, then tap to **Install**.
* **Option B — Via USB Flash Drive:**
  1. Copy the `.apk` onto a standard FAT32 USB flash drive.
  2. Plug it into one of your head unit's USB ports, open **File Manager** / **ApkInstaller**, and tap **Install**.
* **Option C — Via ADB (USB or Wi-Fi):**
  ```bash
  adb install -r DashFlow-latest.apk
  ```

### Step 3: Set as Default Home Screen
1. On your head unit or tablet/phone, open **Settings**.
2. Go to **Apps & notifications** -> **Default apps** -> **Home app**.
3. Select **DashFlow**.
4. Press the Home button — your custom OEM cockpit is now live!

> **Android 13+ Sideload Tip ("App was denied access / Restricted setting"):**  
> On Android 13, 14, and 15 phones/tablets, sideloaded APKs block **Display over other apps** (Floating Mute Pill) and **Notification access** (Media Bar) by default. To unlock them in 5 seconds:  
> Open **Settings → Apps → See all apps → DashFlow → tap `⋮` (top-right) → Allow restricted settings**, then re-enable the permission. *(Android 8.1–12 head units do not have this restriction.)*

---

## 🧠 Architecture & Zero-Bloat Engineering

Most aftermarket head-unit launchers trigger Android's **Low Memory Killer (LMK)** during heavy navigation or CarPlay/Android Auto streaming because they embed WebViews, heavy animation loops, or bloated SDKs. DashFlow takes a strict constraint-first approach:

* **Pure Native Views (`ConstraintLayout` + ViewBinding + Vector Drawables)**: No Jetpack Compose runtime, no Flutter engine, no WebViews, and zero analytics or Google Play Services SDKs.
* **Memory-Safe Custom Media**: User-uploaded car photos are downsampled via `inJustDecodeBounds` / `inSampleSize` before decoding, keeping footprint lean even on 1GB RAM hardware.
* **Verify Memory Footprint Yourself**: Connect your head unit or tablet/phone via ADB and inspect resident PSS memory:
  ```bash
  adb shell dumpsys meminfo com.automotive.swiftlauncher
  ```

---

## 🚗 Key Features & Dashboard Customization

### 1. 🚘 Universal Vehicle Dashboard Customizer
Tap the car image or the vehicle badge at any time (or long-press the **Settings** card) to launch the in-cockpit Customizer:
* **Custom Vehicle Model & License Plate**: Personalize your ride's model name and optional registration plate badge directly on the dashboard.
* **Built-in Silhouette Presets**: Switch instantly between **Hatchback**, **Sport Sedan**, **Urban SUV**, **Sports GT**, and **Cyber EV**.
* **Upload Any Custom Car Photo / PNG**: Pick any photo of your own car from device storage/gallery with automatic memory-safe downsampling.
* **Accent Colors & Custom DPI Scaling**: Choose custom cockpit accent colors (`Blue`, `Cyan`, `Green`, `Red`, `Amber`), tune **Whole-Launcher DPI Scale (`70%–130%`)** in 5% increments so every screen/DPI looks crisp, and adjust independent car visual scaling (`85%` / `100%` / `115%`).

### 2. 🏎️ Raw GPS Speedometer (Zero Play Services)
* Uses native Android `LocationManager` (`GPS_PROVIDER`) with zero Google Play Services dependencies so it works smoothly on de-bloated head units.
* Displays a live digital speed pill in **KM/H** or **MPH** (tap the speed pill anytime to switch units).

### 3. 🎵 Headless Media Controller (`MediaSessionManager`)
* Reads active playback sessions from Spotify, YouTube Music, Poweramp, etc. via a lightweight `NotificationListenerService`.
* Automatically appears above the quick controls bar only while media is active, providing blind-touch-friendly **Previous**, **Play/Pause**, and **Next** buttons plus hardware media-key support (`KEYCODE_MEDIA_*`).

### 4. ⛅ Offline-First Weather & Sunrise/Sunset Auto-Dimming
* **Live Weather Pill**: Resolves any configured city name automatically via Open-Meteo's free Geocoding + Forecast APIs (no API key required), caches the last reading in `SharedPreferences`, and falls back silently when driving offline.
* **Zero-Sensor Auto-Dimming**: Optional sunrise/sunset brightness adjustment using cached solar timestamps from Open-Meteo, ideal for budget head units that lack an ambient light sensor.

### 5. 🎯 Customizable Driving Tiles & Universal Controls
1. **3 Customizable Square Driving Tiles** *(Defaults: Android Auto, Apple CarPlay, YouTube)*:
   * **Long-press any square tile** to customize its **assigned app**, **display name** (e.g., *Maps*, *Spotify*, *Waze*, *CarPlay*), and **icon style** (automatically uses the installed app's real icon or optional AA / CarPlay / YouTube presets).
2. **Universal Fixed Controls**: **Settings**, **All Apps**, **Clock & Day**, **Weather**, and the **4-button Quick Controls Dock** (`Wi-Fi`, `Bluetooth`, `Brightness`, `Volume`) remain consistent across every setup.
* **Persistent Floating Mute Pill**: Once enabled with overlay permission granted, a small draggable Mute/Unmute pill stays visible over Android Auto, CarPlay, and YouTube so you can silence audio anytime without leaving navigation.
* **Cold-Boot Auto-Launch**: Optional `BOOT_COMPLETED` / `QUICKBOOT_POWERON` receiver lets you automatically launch your preferred CarPlay/AA or navigation app right after ignition.

---

<details>
<summary>🛠️ Building from Source (For Developers Only)</summary>

### Prerequisites
* **JDK 17+** and **Android SDK** (compileSdk 34) — Android Studio IDE is optional.

### Build via Terminal (No Android Studio Required)
```bash
git clone https://github.com/HarideepS/DashFlow.git
cd DashFlow
./gradlew assembleDebug   # or .\gradlew assembleDebug on Windows
```
The compiled APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.

### Build via Android Studio
1. Open Android Studio and select **Open** on the cloned folder.
2. Let Gradle sync, then click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.

</details>

---

## 🤝 Contributing & License

* Contributions are welcome! Read [CONTRIBUTING.md](CONTRIBUTING.md) for architecture guidelines and good first issues.
* Licensed under the **[MIT License](LICENSE)**.
* Initial prototype & iterative development powered by Google Antigravity.
