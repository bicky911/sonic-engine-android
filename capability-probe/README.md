# Sonic Probe

Sonic Probe is a small Android diagnostic app for measuring the USB audio capabilities exposed by Android on your phone. It is an engineering tool for the main music-player project, not the player itself.

## Target and requirements

- Target phone: Samsung Galaxy S25 Ultra (SM-S938B), Android 16 / One UI 9.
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
2. Open Sonic Probe and tap **Refresh audio devices**.
3. Review the connected output list and any mixer profiles Android exposes.
4. If profiles are present, a separate **Check profile** button is shown for each. It does not start playback. It checks the preferred-mixer API request, reads the preference back, and attempts to clear it.
5. Use **Share diagnostic report** to send the plain-text report back for analysis. You do not need to grant storage or network permission.

If Android reports a cleanup failure, the screen exposes a **Try manual clear** action. Use it, then refresh and share the updated report. The request check is temporary but does change this app's preferred mixer setting until it is cleared; do not dismiss the app before the check has completed.

## Reading the results

- The API 33+ media-route query reports devices Android anticipates for `USAGE_MEDIA`. It is not a live route measurement for this app. An empty list is inconclusive because Android documents it as an issue with the request; a thrown query is also inconclusive.

- **USB audio output: yes** means Android classified that output as a USB device/headset/accessory.
- **API unavailable** means the current Android API level does not provide that query. It does not prove that the DAC lacks the feature.
- **No mixer profiles returned** means the framework API returned an empty profile list for that output. This is not a raw USB descriptor report and does not prove the hardware supports no formats.
- **DEFAULT** and **BIT_PERFECT** are the mixer behaviors Android exposed for a returned profile.
- **Request accepted / read-back matched / preference cleared** are separate results. The preference belongs to this app UID and applies when this app later plays media to that device. The probe does not start playback.

## Important limits

The probe does not play audio, generate a test tone, instantiate AudioTrack, take control of the USB interface, inspect raw USB descriptors, or compare samples at the DAC.

A returned `BIT_PERFECT` profile is not proof that the phone used it for playback. A successful request and read-back are not proof that every sample reached the DAC unchanged. The report always marks active-stream testing and bit-perfect sample verification as not performed.

## Privacy

The app requests no Internet, storage, microphone, or USB Host permission. The report includes only general build information, Android-reported output names/types, temporary Android audio-device IDs, capability values, and request-check results. It does not read USB serial numbers, hardware addresses, IMEI, media filenames, or audio content. Review the report before sharing it publicly.


## Verified CI build

GitHub Actions run #51 completed successfully on 2026-12-05. The unit tests and debug APK assembly passed using Android SDK Platform 36, Build Tools 36.0.0, JDK 17, AGP 9.5.3 and Gradle 9.6.0.

The uploaded artifact is available from [GitHub Actions run #51](https://github.com/bicky911/sonic-engine-android/actions/runs/47446887459). It contains `app-debug.apk`.

- Artifact ZIP SHA-256: `74ea1e04e5a72c8d124ce45c220cacfda89f46b87becef996a4e538f47a837dc`
- APK SHA-256: `516ea389bb7f1c90321e4b9ffd63a5554746714e55f4cfda9d658a312588a857`

CI success validates compilation and unit tests only. The app has not yet been tested on the physical S25 Ultra.
