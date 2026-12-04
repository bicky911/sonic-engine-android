# Sonic Probe

A small diagnostic app for measuring the USB audio capabilities exposed by Android on the target phone.

## Target and requirements

- Samsung Galaxy S25 Ultra (SM-S938B), Android 16 / One UI 9.
- JDK 17.
- Android SDK Platform 36 and Build Tools 36.0.0.
- Gradle 9.6.0.
- Android Gradle Plugin 9.5.3.

Open this directory as an Android Studio project or run the Gradle wrapper from this directory:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Scope

The probe uses Android's public audio framework APIs. It does not play audio, take control of the USB interface, inspect raw USB descriptors, or verify sample identity at the DAC. An Android-reported `BIT_PERFECT` mixer profile is capability evidence only, not proof of bit-perfect playback.
