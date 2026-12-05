# Sonic Probe

Sonic Probe is a small Android diagnostic app for measuring the USB audio capabilities exposed by Android and inspecting the USB descriptors of connected devices. It is an engineering tool for the independent music-player project, not the player itself.

## Target and requirements

- Target phone: Samsung Galaxy S25 Ultra (SM-S938B).
- Latest supplied phone report: Android 17 / API 37.
- JDK 17.
- Android SDK Platform 36 and Build Tools 36.0.0.
- Gradle 9.6.0 (the checked-in wrapper downloads the exact distribution).
- Android Gradle Plugin 9.5.3.

## Build

Open the `capability-probe` directory in Android Studio as the project root, or run this from PowerShell while inside `capability-probe`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to:

`app/build/outputs/apk/debug/app-debug.apk`

Install the debug APK on the S25 Ultra using Android Studio's Run action or:

```powershell
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

## How to collect the report

1. Connect the USB-C audio device directly to the phone.
2. Open Sonic Probe and tap **Refresh devices**.
3. Review **Android audio outputs** and any mixer profiles Android exposes.
4. In **USB Host devices**, find the connected device by its reported manufacturer/product label and VID:PID. Tap **Inspect USB descriptors** for that device.
5. Accept Android's USB permission prompt. Permission is requested only after you explicitly tap Inspect. It lasts only until the device is disconnected.
6. Sonic Probe opens the device, copies the raw descriptor bytes, closes the connection, parses them, and updates the report.
7. Tap **Share diagnostic report** to send the plain-text report back for analysis.

If mixer profiles are present, a separate **Check profile** button is shown for each. It does not start playback. It checks the preferred-mixer API request, reads the preference back, and attempts to clear it.

If Android reports a mixer preference cleanup failure, the screen exposes a **Try manual clear** action. The request check temporarily changes this app's preferred mixer setting; do not dismiss the app before cleanup has completed.

## Reading the results

- **USB audio output: yes** means Android classified that audio output as a USB device/headset/accessory.
- **USB Host devices** is a separate enumeration. A device may be visible to USB Host even when Android has not classified it as a USB audio output.
- **VID:PID** is the USB vendor ID and product ID. These identify a product family/model line, not an individual physical unit.
- **AudioControl** and **AudioStreaming** are USB Audio Class interface roles.
- Alternate settings are shown separately. An AudioStreaming alternate setting with an isochronous OUT endpoint is only a **candidate playback data endpoint**; this does not prove Android or a future app can stream through it.
- **ISOCHRONOUS**, synchronization mode and endpoint usage are decoded from endpoint descriptors. They are descriptor data, not runtime transport results.
- The descriptor scan does not query USB Audio Class clock ranges, sample-rate controls, or runtime feedback. Do not infer supported sample rates from endpoint packet size alone.
- The API 33+ media-route query reports devices Android anticipates for `USAGE_MEDIA`. It is not a live route measurement for this app. An empty list is inconclusive.
- **No mixer profiles returned** means the framework API returned an empty profile list for that output. It does not prove the hardware supports no formats.
- **DEFAULT** and **BIT_PERFECT** are mixer behaviors Android exposed for a returned profile.
- **Request accepted / read-back matched / preference cleared** are separate results. The preference belongs to this app UID and applies when this app later plays media to that device. The probe does not start playback.

## Important limits

The probe does not play audio, generate a test tone, instantiate AudioTrack, claim a USB interface, change a configuration or alternate setting, issue a USB Audio Class control request, send endpoint transfers, or compare samples at the DAC.

The raw descriptor scan is read-only after Android grants temporary USB access. A returned `BIT_PERFECT` profile is not proof that the phone used it for playback. A successful preference request and read-back are not proof that every sample reached the DAC unchanged. The report always marks active-stream testing and bit-perfect sample verification as not performed.

## Privacy

The app requests no Internet, storage, microphone, or media-library permission. USB access uses Android's per-device temporary permission prompt, not a broad manifest permission. The app reads VID/PID and Android-provided manufacturer/product labels. It does **not** call the USB serial-number accessor and does not include USB serial numbers, hardware addresses, IMEI, media filenames, or audio content in the report. The Android audio section may include transient Android audio-device IDs; review the report before sharing it publicly.

## CI and validation

GitHub Actions run #96 completed successfully on 2026-12-05 against the current PR head. It passed the complete unit-test task and debug APK assembly, including the USB permission PendingIntent flag tests. Earlier runs #51, #67 and #72 validated earlier milestones.

The run #96 APK artifact contains `app-debug.apk`.
- Artifact ZIP SHA-256: `b2054a224217d32b40dd338858d844e8416880c5d8bb98250c7e3bbd3b3f4f51`
- APK SHA-256: `4bd3e09e9560b13b16ab2f8d7139d8ee94be1d64848ca28f42b16285d10d3af8`

CI success validates compilation and unit tests only. The USB Host permission prompt and descriptor read still need a physical S25 Ultra test.
