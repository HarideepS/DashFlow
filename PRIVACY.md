# DashFlow privacy

This describes the Silver Mist 1.1.1 candidate. The published 1.1.0 build has different weather and backup behavior, described below.

## What leaves the device

DashFlow does not require an account. The launcher has no advertising or analytics SDK. Its own online feature is weather. Apps you open, including navigation and projection apps, have their own privacy practices.

Open dashboard settings, then **System → Privacy & security**. Weather choices take effect immediately.

- **Saved city** is the default, including after an upgrade. DashFlow uses city coordinates for forecasts. For cities other than the built-in Hyderabad preset it sends the entered city to Open-Meteo for geocoding. Enter a city name only.
- **Nearby** is optional. When available, the last known device location is rounded to the nearest 0.1 degree before a forecast request. This still reveals an approximate area. If location is unavailable DashFlow uses the saved city. GPS speed alone never enables Nearby.
- **Off** stops new weather requests. Requests already sent cannot be recalled. Automatic dimming can still use the local clock.

Requests use HTTPS. [Open-Meteo](https://open-meteo.com/en/terms) receives the request and network IP address. DashFlow caches the forecast and sunrise and sunset times locally. It does not save device coordinates in its weather preferences in this version.

## Access and storage

GPS speed and motion gauges are processed locally while the dashboard is active. Cockpit connects to a paired Bluetooth adapter for read-only diagnostic queries. It does not send vehicle data to a DashFlow server. Notification access is broad. DashFlow uses media sessions to display track metadata and control playback. Compatible head units may also supply display text by media broadcast.

App shortcuts and the drawer query launcher apps. The floating mute button uses overlay access. Brightness controls can change system settings. On older Android versions Wi-Fi controls can change Wi-Fi state. Optional boot actions start the selected app and restore the mute overlay where supported.

DashFlow stores preferences such as vehicle name and plate, app selections, hidden apps, adapter name and address, city, theme and a private copy of custom vehicle artwork on the device. Hidden apps are a display preference, not a lock. Backup rules exclude app data from Android backup and device transfer. In-place package updates keep local data.

Use **Privacy & security** to review access, open Android settings to revoke it, or choose **Delete all DashFlow data** and confirm. This clears local settings and artwork. It cannot erase data handled by other apps, earlier backups or requests received by a provider.

## Earlier releases

Public 1.1.0 can send unrounded last known coordinates to Open-Meteo when the default city is selected and location permission is granted. Its location checklist only describes GPS speed. It permits Android backups. This upgrade removes legacy weather coordinates from local preferences while preserving the configured city. Previous copies outside the app are unaffected.

For privacy concerns follow [the private reporting instructions](SECURITY.md).
