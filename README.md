# DashFlow 1.1.0 · Contour

DashFlow is an open-source launcher for Android 8.0+ head units. Keep music and quick controls beside your navigation app, or open Cockpit for live gauges. One APK includes both views.

[![Download Latest APK](https://img.shields.io/badge/Download_Latest_APK-00C853?style=for-the-badge&logo=android&logoColor=white)](https://github.com/HarideepS/DashFlow/releases/latest/download/DashFlow-latest.apk)

https://github.com/user-attachments/assets/0e4b9725-0ec9-4caf-9f2b-23ef41c88623

[Privacy](PRIVACY.md) | [Security and verification](SECURITY.md) | [License](LICENSE) · [Release notes](https://github.com/HarideepS/DashFlow/releases/latest) · [Report an issue](https://github.com/HarideepS/DashFlow/issues)

[Download the 1.1.0 APK](https://github.com/HarideepS/DashFlow/releases/download/contour-1.1.0/DashFlow-1.1.0.apk) directly without a GitHub account. Open **DashFlow Contour** from the app drawer to try it before setting it as Home.

**Updating from Contour 1.0.8?** Install over the existing app to keep your settings. DashFlow 1.0.7 and earlier and the separate map preview use different package IDs and keep their own settings.

## Silver Mist preview

In the 1.1.1 candidate, **System → Privacy & security** offers saved-city weather, optional rounded location or weather off, Android access controls and confirmed local data deletion. GPS speed works independently. Existing Contour settings are retained on in-place upgrades. The separate preview keeps its own storage.

## Screenshots

| | |
|:---:|:---:|
| [![Home and quick controls](assets/screenshots/home.png)](assets/screenshots/home.png)<br>**Home and quick controls** | [![Navigation app chooser shortcut](assets/screenshots/navigation.png)](assets/screenshots/navigation.png)<br>**Navigation app chooser shortcut** |
| [![Google Maps with media controls (50/50)](assets/screenshots/split-even.png)](assets/screenshots/split-even.png)<br>**Google Maps with media controls (50/50)** | [![More room for Maps (30/70)](assets/screenshots/split-wide.png)](assets/screenshots/split-wide.png)<br>**More room for Maps (30/70)** |
| [![Zero-Plug Cockpit with GPS and G-load](assets/screenshots/zero-plug.png)](assets/screenshots/zero-plug.png)<br>**Zero-Plug Cockpit with GPS and G-load** | [![OBD-II Cockpit with simulated data](assets/screenshots/obd-simulator.png)](assets/screenshots/obd-simulator.png)<br>**OBD-II Cockpit with simulated data** |

The Maps previews were edited to hide location details. Available split sizes depend on your device.

<details>
<summary><strong>More screenshots of customization, apps, OBD-II setup and permissions</strong></summary>

| | |
|:---:|:---:|
| [![Vehicle presets and custom photos](assets/screenshots/vehicle.png)](assets/screenshots/vehicle.png)<br>**Vehicle presets and custom photos** | [![Display size and accent colors](assets/screenshots/appearance.png)](assets/screenshots/appearance.png)<br>**Display size and accent colors** |
| [![GPS speed and driving options](assets/screenshots/driving.png)](assets/screenshots/driving.png)<br>**GPS speed and driving options** | [![Mute overlay and startup app](assets/screenshots/system.png)](assets/screenshots/system.png)<br>**Mute overlay and startup app** |
| [![All apps](assets/screenshots/apps.png)](assets/screenshots/apps.png)<br>**All apps** | [![Hidden apps](assets/screenshots/hidden.png)](assets/screenshots/hidden.png)<br>**Hidden apps** |
| [![Bluetooth OBD-II setup](assets/screenshots/obd-setup.png)](assets/screenshots/obd-setup.png)<br>**Bluetooth OBD-II setup** | [![Permissions and feature access](assets/screenshots/permissions.png)](assets/screenshots/permissions.png)<br>**Permissions and feature access** |

</details>

## New in 1.1.0

### Split-screen navigation

1. Swipe left across the app tiles or tap the second dot. Tap **Choose navigation app** and pick an installed app such as Google Maps, Waze or Radarbot. DashFlow asks every time.
2. On supported Android 12L+ devices, DashFlow requests a side-by-side launch. If needed, use **Recents → Split screen** and select the other app. Android controls the divider and available ratios.
3. Drag the divider to give navigation more room. DashFlow keeps speed, playback and quick controls on its side. Narrow windows hide the date, weather and track text as space runs out. The floating mute button steps aside during the split.
4. Tap **Home** on the DashFlow side. On Android 14+ this requests full screen. If the split stays open, drag the divider across the navigation app. End active guidance in that app.

**Offline driving** uses maps saved in the selected app on the same device. In Google Maps, download an area covering the whole drive before leaving Wi-Fi. The Pixel preview was tested with airplane mode on and Wi-Fi off. Offline routing and alerts depend on the selected app, its plan and coverage.

### Virtual Cockpit

Tap the gauge icon beside the clock. Tap the center display to switch between trip information and the compass. **Exit Cockpit** restores your vehicle view.

- **Zero-Plug** uses GPS and motion sensors for speed and G-load. Available readings depend on the sensors in your device.
- **OBD-II** uses a compatible Bluetooth Classic ELM327 adapter. Pair it in Android, tap the Cockpit status control, select OBD-II and choose the paired adapter. Grant Bluetooth access when prompted.
- **Telemetry** includes ECU speed, live and peak RPM, coolant temperature, voltage, throttle, engine load, intake temperature, engine run time and estimated fuel economy where supported. The gear label requires a fresh reported gear. Missing or stale readings show dashes.
- **Diagnostics** show the check-engine indicator and stored fault codes. Reading codes leaves them intact.
- **Simulator** lets you preview the gauges with synthetic data before connecting an adapter. Physical adapter compatibility and performance on low-memory units still need field testing.

### Permissions and media

Tap the amber **!** badge beside the page dots to see how many enabled features need access. Tap an ungranted row and approve it in Android. The checklist refreshes when you return. You can reopen it under **Permissions and feature access** in launcher settings.

| Access | What DashFlow uses it for |
| --- | --- |
| Precise location | GPS speed while visible. In 1.1.0 the default weather city can also send last known coordinates to Open-Meteo. See [privacy](PRIVACY.md). |
| Notification access | Track details and playback controls |
| Modify system settings | Device brightness |
| Display over other apps | Floating mute button |

Bluetooth audio metadata can also appear when the head unit broadcasts compatible AVRCP updates. OBD-II Bluetooth access is requested separately during adapter setup.

## Everyday controls

![Contour dashboard with a WagonR and active media controls](assets/contour-wagonr.png)

- **Shortcuts** — Hold any of the three main tiles to assign an app. Android Auto and Apple CarPlay shortcuts require compatible software on your unit.
- **All Apps** — Hold an icon to hide it. Under **Hidden apps**, tap to launch or hold to restore. Search stays within the selected tab. Pinned shortcuts and boot assignments still work. [Preview the drawer](assets/contour-hidden-apps.png)
- **Dashboard** — Tap the car or pencil to personalize it. Hold Settings to open Vehicle, Appearance, Driving or System. Cancel discards pending changes.
- **Feedback** — Please include your device model, Android version, RAM, resolution and the steps to reproduce the issue. Remove personal details from screenshots. [Report an issue](https://github.com/HarideepS/DashFlow/issues)

## Install DashFlow

### Install on your head unit, tablet or phone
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

### Set as default home screen
1. On your head unit or tablet/phone, open **Settings**.
2. Go to **Apps & notifications** -> **Default apps** -> **Home app**.
3. Select **DashFlow Contour**.
4. Press the Home button — your custom OEM cockpit is now live!

## Performance and testing

DashFlow uses native Android views and delegates navigation to installed apps. It is designed for 1–2 GB head units. Actual memory use depends on the device and the apps running beside it.

* **Memory-Safe Custom Media**: User-uploaded car photos are downsampled via `inJustDecodeBounds` / `inSampleSize` before decoding, keeping footprint lean even on 1GB RAM hardware.
* **Verify Memory Footprint Yourself**: Connect your head unit or tablet/phone via ADB and inspect resident PSS memory:
  ```bash
  adb shell dumpsys meminfo com.automotive.swiftlauncher.contour
  ```

---

## 🚗 Key Features & Dashboard Customization

### 1. 🚘 Universal Vehicle Dashboard Customizer
Tap the car image or the vehicle badge at any time (or long-press the **Settings** card) to launch the in-cockpit Customizer:
* **Custom Vehicle Model & License Plate**: Personalize your ride's model name and optional registration plate badge directly on the dashboard.
* **Built-in Vehicle Presets**: Switch instantly between **Swift**, **WagonR**, **Dzire**, **Bolero**, **Sport Sedan**, **Urban SUV**, **Sports GT**, and **Cyber EV**.
* **Upload Any Custom Car Photo / PNG**: Pick any photo of your own car from device storage/gallery with automatic memory-safe downsampling.
* **Accent Colors & Custom DPI Scaling**: Choose custom cockpit accent colors (`Blue`, `Cyan`, `Green`, `Red`, `Amber`), tune **Whole-Launcher DPI Scale (`70%–130%`)** in 5% increments so every screen/DPI looks crisp, and adjust independent car visual scaling (`85%` / `100%` / `115%`).

### 2. 🏎️ Raw GPS Speedometer (Zero Play Services)
* Uses native Android `LocationManager` (`GPS_PROVIDER`) with zero Google Play Services dependencies so it works smoothly on de-bloated head units.
* Displays a live digital speed pill in **KM/H** or **MPH** (tap the speed pill anytime to switch units).

### 3. 🎵 Headless Media Controller (`MediaSessionManager`)
* Reads active playback sessions from Spotify, YouTube Music, Poweramp, etc. via a lightweight `NotificationListenerService`.
* Automatically appears above the quick controls bar while media is active and throughout split screen, providing blind-touch-friendly **Previous**, **Play/Pause**, and **Next** buttons plus hardware media-key support (`KEYCODE_MEDIA_*`).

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
./gradlew testDebugUnitTest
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
* Built with OpenAI Codex and Google Antigravity.
