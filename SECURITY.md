# DashFlow security

Please use [GitHub private vulnerability reporting](https://github.com/HarideepS/DashFlow/security/advisories/new) when available. If GitHub does not offer the form, open a public issue titled **Private security contact requested** without technical details or personal information. Wait for a private channel before sharing details.

Include the version, download source, Android version, affected feature, observed impact and a minimal reproduction using test data. Remove addresses, vehicle identifiers, coordinates and notification content. Never send credentials or signing keys.

## Installing and updating

Use the [official releases](https://github.com/HarideepS/DashFlow/releases). Check the SHA-256 checksum supplied for the APK and the signing identity below. A checksum alone does not authenticate a download. Stop if Android rejects the update. Do not uninstall to bypass an error.

The Contour package is `com.automotive.swiftlauncher.contour`. Its 1.1.0 and 1.1.1 signing certificate SHA-256 fingerprint is `dee8dcbab37903225da9a42a6b302e6537093e617b522579d1b6ba6a15a4ff3c`. The certificate retains its historical Android Debug name for compatibility. The public APK must have debugging disabled. Preview builds use a separate package and cannot update Contour.

## Maintainer checklist

1. Review changes, including workflow and dependency updates. Use a trusted checkout and JDK 17. Run `gradlew.bat testDebugUnitTest assembleDebug assembleRelease`. CI never publishes a debug APK or receives signing secrets.
2. On the trusted Windows signing host, run `./tools/Sign-Contour.ps1 -PreviousCode 11` with the previous public version code. The script uses Android build tools 34.0.0 and the local password-protected PKCS12 store with a Windows DPAPI-protected password. It verifies the package, version, debugging flag, signer and signature before creating versioned and latest APKs plus SHA256SUMS.txt under `app/build/verified`.
3. Check the files from this run. Test an in-place upgrade over the public APK with sample preferences. Confirm settings, consent defaults, media, navigation and paired-adapter controls. Never publish unsigned files, candidate scratch files, or APKs from debug output.
4. Publish only after review. Use a new version and attach the two verified APKs and SHA256SUMS.txt. Keep earlier release assets intact.
5. Protect the original key as well as the signing copy. Keep an independently recoverable encrypted backup offline. DPAPI files alone require the original Windows user profile. Never commit, upload or share keys. If key access is lost or compromise is suspected, halt releases and assess update compatibility before changing signers.
