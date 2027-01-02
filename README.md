# DashFlow 1.1.1 · Silver Mist

DashFlow is an open-source launcher for **Android 8.0+ head units**. Customize your home screen, keep music controls next to your navigation app, or open Cockpit for live gauges.

[![Download DashFlow 1.1.1 APK](https://img.shields.io/badge/Download_DashFlow_1.1.1-APK-00C853?style=for-the-badge&logo=android&logoColor=white)](https://github.com/HarideepS/DashFlow/releases/latest/download/DashFlow-latest.apk)

[Direct APK download](https://github.com/HarideepS/DashFlow/releases/download/contour-1.1.1/DashFlow-1.1.1.apk) · [SHA-256 checksums](https://github.com/HarideepS/DashFlow/releases/download/contour-1.1.1/SHA256SUMS.txt) · [Release notes](https://github.com/HarideepS/DashFlow/releases/tag/contour-1.1.1) · [Privacy](PRIVACY.md) · [Security](SECURITY.md)

**Already using Contour 1.0.8 or 1.1.0?** Open the APK and choose **Update** to keep your settings. Leave the existing app installed. If Android rejects the update, check the [package and signature](SECURITY.md) before continuing. Silver Mist previews, the map prototype and versions through 1.0.7 have separate app storage.

**First time here?** Download the APK without a GitHub account and try it on your Android phone in landscape. The app appears as **DashFlow Contour**. You can transfer the same APK to your head unit using LocalSend or USB. [Installation steps](#install-dashflow)

## New in 1.1.1

### Pick a dashboard layout

Tap the car or hold **Settings**. Under **Appearance**, choose **Dark** or **Silver Mist**, select a layout and tap **Save & apply**. Shortcut assignments carry across layouts. Hold an app tile to choose the app, label and icon style. Settings and All Apps stay available in every layout.

| Classic · 3 shortcuts and 2 smaller controls | Balanced · 6 tiles |
| :---: | :---: |
| [![Classic in Silver Mist](assets/screenshots/classic.png)](assets/screenshots/classic.png) | [![Balanced in Dark](assets/screenshots/balanced.png)](assets/screenshots/balanced.png) |
| **Extended · 8 tiles** | **Compact · 9 tiles** |
| [![Extended in Silver Mist with tiles on the left](assets/screenshots/extended.png)](assets/screenshots/extended.png) | [![Compact in Dark](assets/screenshots/compact.png)](assets/screenshots/compact.png) |

- **Driving → Steering wheel position** mirrors the home screen. Choose left-hand drive for shortcuts on the left or right-hand drive for shortcuts on the right. Android controls split-screen placement.
- **More shortcuts** give Radio, Music, Maps and Phone a place on the dashboard. Assign installed apps to the slots you use. The grids center icons and labels together and adapt to the available space.
- **Media controls** show album art when the player supplies it, with track details and previous, play/pause and next buttons. A playback icon fills in when artwork is unavailable.
- **Vehicle artwork** includes a revised Swift image for both themes. Custom image imports accept files up to 32 MiB.

### Privacy and security

Open **System → Privacy & security** inside dashboard settings. Weather changes take effect immediately. GPS speed works independently of the weather setting.

| Choose what to share for weather | Review access and manage local data |
| :---: | :---: |
| [![Saved city, Nearby and Off](assets/screenshots/privacy-weather.png)](assets/screenshots/privacy-weather.png) | [![Permissions and local data controls](assets/screenshots/privacy-access.png)](assets/screenshots/privacy-access.png) |

- **Saved city** is the default after installation or upgrade. Set your city under **Driving**. DashFlow uses the city name or city coordinates for Open-Meteo forecasts. The upgrade removes old cached GPS coordinates and keeps your city setting.
- **Nearby** shares the last known location rounded to 0.1° with Open-Meteo only when selected. It falls back to the saved city when location is unavailable. **Off** stops new weather requests.
- **Manage access** opens Android settings for each permission. **Delete all DashFlow data** requires confirmation and clears settings, cached data and the app’s copy of your vehicle photo.
- **App and Bluetooth access** is narrower. The drawer queries apps you can launch. Cockpit connects to paired adapters without requesting Bluetooth scanning access.
- **Data protection** includes HTTPS-only weather requests, backup and device-transfer exclusions, and tighter restrictions on boot and system broadcasts. In-place updates keep your local settings.
- **Release verification** uses the existing Contour signing identity with debugging disabled. The versioned APK and latest APK have identical contents. The build workflow runs with read-only repository access, and signing happens separately. [Check the signature](SECURITY.md)

## Watch DashFlow in action

The DashFlow 1.1.1 trailer shows Silver Mist, customizable layouts, split-screen navigation and the Cockpit simulator.

https://github.com/user-attachments/assets/bfdf4fc8-d99f-4212-b571-cc8bb429b7cb

## Navigation, Cockpit and setup

| | |
|:---:|:---:|
| [![Home and quick controls](assets/screenshots/home.png)](assets/screenshots/home.png)<br>**Home and quick controls** | [![Navigation app chooser shortcut](assets/screenshots/navigation.png)](assets/screenshots/navigation.png)<br>**Navigation app chooser shortcut** |
| [![Google Maps with media controls (50/50)](assets/screenshots/split-even.png)](assets/screenshots/split-even.png)<br>**Google Maps with media controls (50/50)** | [![More room for Maps (30/70)](assets/screenshots/split-wide.png)](assets/screenshots/split-wide.png)<br>**More room for Maps (30/70)** |
| [![Zero-Plug Cockpit with GPS and G-load](assets/screenshots/zero-plug.png)](assets/screenshots/zero-plug.png)<br>**Zero-Plug Cockpit with GPS and G-load** | [![OBD-II Cockpit with simulated data](assets/screenshots/obd-simulator.png)](assets/screenshots/obd-simulator.png)<br>**OBD-II Cockpit with simulated data** |

These screenshots show the original Contour interface. Street names in the Maps previews are blurred for privacy. Available split sizes depend on your device.

<details>
<summary><strong>More screenshots of customization, apps, OBD-II setup and permissions</strong></summary>

| | |
|:---:|:---:|
| [![Vehicle presets and custom photos](assets/screenshots/vehicle.png)](assets/screenshots/vehicle.png)<br>**Vehicle presets and custom photos** | [![Display size and accent colors](assets/screenshots/appearance.png)](assets/screenshots/appearance.png)<br>**Display size and accent colors** |
| [![GPS speed and driving options](assets/screenshots/driving.png)](assets/screenshots/driving.png)<br>**GPS speed and driving options** | [![Mute overlay and startup app](assets/screenshots/system.png)](assets/screenshots/system.png)<br>**Mute overlay and startup app** |
| [![All apps](assets/screenshots/apps.png)](assets/screenshots/apps.png)<br>**All apps** | [![Hidden apps](assets/screenshots/hidden.png)](assets/screenshots/hidden.png)<br>**Hidden apps** |
| [![Bluetooth OBD-II setup](assets/screenshots/obd-setup.png)](assets/screenshots/obd-setup.png)<br>**Bluetooth OBD-II setup** | [![Permissions and feature access](assets/screenshots/permissions.png)](assets/screenshots/permissions.png)<br>**Permissions and feature access** |

</details>

## Split-screen navigation

1. Swipe left across the app tiles or tap the second dot. Tap **Choose navigation app** and pick an installed app such as Maps, Waze or Radarbot. DashFlow asks each time.
2. On supported Android 12L+ devices, DashFlow requests a side-by-side launch. You can also use **Recents → Split screen**. Android decides the available sizes and positions.
3. Drag the divider to adjust the split. On supported devices, **double-tap the divider** to swap sides. A one-time tip can appear if navigation opens on the opposite side from the home-screen layout.
4. Tap **Home** on the DashFlow side to request full screen on Android 14+. If the split stays open, drag the divider across the navigation app. End active guidance in that app.

The dashboard keeps speed, playback and quick controls available in split screen. Narrow windows hide the date, weather and track text as space runs out. The floating mute button steps aside during the split.

**Offline driving** uses maps saved in the selected app on the same device. Download an area covering the drive before leaving Wi-Fi. Offline routing and alerts depend on the app, plan and coverage.

## Virtual Cockpit

Tap the gauge icon beside the clock. Tap the center display to switch between trip information and the compass. **Exit Cockpit** restores your vehicle view.

- **Zero-Plug** uses GPS and motion sensors for speed and G-load. Available readings depend on the sensors in your device.
- **OBD-II** uses a compatible Bluetooth Classic ELM327 adapter. Pair it in Android, tap the Cockpit status control, select OBD-II and choose the paired adapter. Grant Bluetooth access when prompted.
- **Telemetry** includes ECU speed, live and peak RPM, coolant temperature, voltage, throttle, engine load, intake temperature, engine run time and estimated fuel economy where supported. The gear label requires a fresh reported gear. Missing or stale readings show dashes.
- **Diagnostics** show the check-engine indicator and stored fault codes. Reading codes leaves them intact.
- **Simulator** lets you preview the gauges with synthetic data before connecting an adapter. Physical adapter compatibility and performance on low-memory units still need field testing.

## Everyday controls

![Contour dashboard with a WagonR and active media controls](assets/contour-wagonr.png)

- **Vehicle** lets you set a name, optional plate and custom photo. Presets include Swift, WagonR, Dzire, Bolero, Sport Sedan, Urban SUV, Sports GT and Cyber EV. DashFlow downsamples imported photos for the display.
- **Appearance** includes accent colors, launcher scale from 70% to 130% and separate vehicle sizing.
- **Clock and speed** let you switch between 12- and 24-hour time or km/h and mph by tapping the corresponding display.
- **Quick controls** cover Wi-Fi, Bluetooth, brightness and volume. Enable the draggable mute button under **System** to control audio over other apps. Optional auto-dimming uses cached sunrise and sunset times with a clock fallback.
- **All Apps** lets you hold an icon to hide it. In **Hidden apps**, tap to launch or hold to restore. Search stays within the selected tab. Hidden apps remain accessible through shortcuts and boot assignments. [Preview the drawer](assets/contour-hidden-apps.png)
- **Startup** can open a selected app after boot on compatible units. Android Auto and Apple CarPlay shortcuts need compatible software on the head unit.

### Permissions and media

Tap the amber **!** count or open **System → Permissions and feature access** to review enabled features that need access. Select a row to grant access in Android. Playback controls also support hardware media keys and compatible Bluetooth AVRCP broadcasts.

| Access | Purpose |
| --- | --- |
| Precise location | Local GPS speed while the dashboard is visible |
| Approximate location | Optional Nearby weather when selected |
| Notification access | Android grants broad access. DashFlow uses media sessions for artwork, track details and playback controls. |
| Bluetooth connection | Connect to a paired ELM327 adapter for Cockpit |
| Modify system settings | Change device brightness |
| Display over other apps | Show the optional draggable mute button |

## Install DashFlow

1. Download [DashFlow-1.1.1.apk](https://github.com/HarideepS/DashFlow/releases/download/contour-1.1.1/DashFlow-1.1.1.apk) on the Android device, or copy it from another device using a USB drive or [LocalSend](https://localsend.org/) on the same network.
2. Open the APK in the file manager. If prompted, allow installation from that source. Choose **Install** or **Update**.
3. Open **DashFlow Contour** from the app drawer. To use it as Home, go to Android **Settings → Apps → Default apps → Home app** and select **DashFlow Contour**. Menu names vary by device.

For an ADB update, run `adb install -r DashFlow-1.1.1.apk`.

## Testing and feedback

We verified upgrades from Contour 1.0.8 and 1.1.0 on an Android 8.1 emulator with saved vehicle settings. Device support for split screen, physical OBD adapters and boot behavior varies. Memory use on 1–2 GB units also depends on the apps running alongside DashFlow. To inspect memory use, run `adb shell dumpsys meminfo com.automotive.swiftlauncher.contour`.

[Report an issue](https://github.com/HarideepS/DashFlow/issues) with your device model, Android version, RAM, resolution and steps to reproduce. Remove personal details from screenshots. For security concerns, follow the [private reporting instructions](SECURITY.md).

<details>
<summary>Build from source</summary>

Use JDK 17 and Android SDK 34. On Windows, substitute `gradlew.bat` for `./gradlew`.

```bash
git clone https://github.com/HarideepS/DashFlow.git
cd DashFlow
./gradlew testDebugUnitTest assembleDebug
```

The debug APK appears at `app/build/outputs/apk/debug/app-debug.apk`. It installs separately as the Silver Mist preview. See [release verification](SECURITY.md) for the signed build process.

</details>

## Contributing and license

See [CONTRIBUTING.md](CONTRIBUTING.md) for the project structure and ways to help. DashFlow is [MIT licensed](LICENSE) and built with OpenAI Codex and Google Antigravity.
