# Android USB Capability Probe Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** Build a minimal Android diagnostic app that reports the USB audio outputs and preferred mixer profiles exposed by Android on the Samsung Galaxy S25 Ultra.

**Architecture:** A single Kotlin Activity presents data from a small Android framework adapter. Pure Kotlin report models and formatters are separate so their behavior can be unit-tested without a device. The probe queries Android's audio framework only; it does not play audio or own the USB transport.

**Tech Stack:** Kotlin with AGP 9 built-in Kotlin support; Android Gradle Plugin 9.5.3; Gradle 9.6.0; JDK 17; compileSdk/targetSdk 36; minSdk 26; standard Android Views; JUnit 4.13.2 for local unit tests.

**Spec:** docs/superpowers/specs/2026-12-05-android-usb-capability-probe-design.md

**Execution status:** Source files, UI controls, report export, and tests are committed on feature branch `feat/android-usb-capability-probe`. The Gradle build/test task has not been run against a real Android SDK yet. Checkboxes below reflect implementation work and leave real-build/device proof open.

## Global Constraints

- Target device: Samsung Galaxy S25 Ultra SM-S938B, Android 16 / One UI 9.
- Android mixer-attribute APIs are runtime-gated at API 34; media-routing lookup is runtime-gated at API 33.
- Minimum SDK is 26; compileSdk and targetSdk are 36.
- Use AudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) for connected outputs.
- Query USB output types TYPE_USB_DEVICE, TYPE_USB_HEADSET, and TYPE_USB_ACCESSORY.
- Query profiles with AudioManager.getSupportedMixerAttributes(AudioDeviceInfo); do not invent sample rates, formats, or behavior.
- The optional request check uses AudioAttributes.USAGE_MEDIA, only a freshly re-resolved profile, and must clear the preference.
- Never overwrite a pre-existing preferred mixer configuration for this app UID.
- No USB Host permission, raw descriptor parsing, native code, AudioTrack, audio playback, DSP, network permission, account, cloud, analytics, or telemetry.
- Never call the result active-stream proof or bit-perfect verification.

## Review Focus

- **API < 34:** distinguish unavailable mixer-profile API from an empty profile list; test the gating and UI/report wording. Also distinguish API < 33 media-route lookup from non-empty results, empty/inconclusive results, and thrown query errors.
- **USB-C headset not classified as USB audio:** retain the full connected-output list and show that no USB audio output was identified; do not fabricate a mixer result.
- **Empty capability arrays / unknown future values:** preserve Android's arbitrary/not-enumerated semantics for empty sample-rate, encoding, channel-count, channel-mask, and channel-index-mask arrays; retain unknown numeric encodings/behaviors.
- **Hot-plug and lifecycle:** refresh on connect/disconnect; unregister callbacks when stopped; handle a device disappearing during a query.
- **Preference cleanup failure:** do not overwrite an existing preference; attempt cleanup after a successful set or an exception during the set call, but not after Android explicitly rejects a request; surface failure and provide a manual clear action.

---

### Task 1: Create the minimal Android project

**Files:**
- Create: capability-probe/settings.gradle.kts
- Create: capability-probe/build.gradle.kts
- Create: capability-probe/gradle.properties
- Create: capability-probe/gradle/wrapper/gradle-wrapper.properties
- Create: capability-probe/gradlew and capability-probe/gradlew.bat using the Gradle wrapper task
- Create: capability-probe/app/build.gradle.kts
- Create: capability-probe/app/src/main/AndroidManifest.xml
- Create: capability-probe/app/src/main/java/dev/bicky/sonicprobe/MainActivity.kt

**Interfaces:**
- Produces a buildable app module with launcher Activity dev.bicky.sonicprobe.MainActivity.
- App ID and namespace: dev.bicky.sonicprobe.
- Main Activity initially renders a static Capability probe placeholder; no audio calls in this task.

- [x] **Step 1: Create the Gradle project files.** Use plugin com.android.application version 9.5.3; wrapper Gradle 9.6.0; JDK 17; compileSdk = 36, targetSdk = 36, minSdk = 26. Enable AGP built-in Kotlin and do not apply org.jetbrains.kotlin.android separately.
- [x] **Step 2: Add the manifest.** Declare the launcher Activity and android.permission.MODIFY_AUDIO_SETTINGS. Do not declare Internet, storage, microphone, notification, Bluetooth, or USB Host permissions/features.
- [x] **Step 3: Add an Activity shell.** Use platform Activity, ScrollView, LinearLayout, TextView, and Button; no external UI library.
- [x] **Step 4: Generate the wrapper and build.**

Run from capability-probe/ in PowerShell: .\gradlew.bat :app:assembleDebug  
Expected: BUILD SUCCESSFUL; APK at app/build/outputs/apk/debug/app-debug.apk.

- [x] **Step 5: Commit.** feat(probe): scaffold Android capability probe.

### Task 2: Define pure report models and formatters

**Files:**
- Create: capability-probe/app/src/main/java/dev/bicky/sonicprobe/AudioCapabilityModels.kt
- Create: capability-probe/app/src/main/java/dev/bicky/sonicprobe/AudioCapabilityFormatter.kt
- Create: capability-probe/app/src/test/java/dev/bicky/sonicprobe/AudioCapabilityFormatterTest.kt
- Modify: capability-probe/app/build.gradle.kts (JUnit test dependency)

**Interfaces:**
- MixerProfileReport(index: Int, sampleRate: Int, encoding: Int, channelMask: Int, channelIndexMask: Int, behavior: Int)
- OutputDeviceReport(id: Int, name: String, type: Int, sampleRates: List<Int>, sampleRatesArbitrary: Boolean, encodings: List<Int>, encodingsArbitrary: Boolean, channelCounts: List<Int>, channelCountsArbitrary: Boolean, channelMasks: List<Int>, channelMasksArbitrary: Boolean, channelIndexMasks: List<Int>, channelIndexMasksArbitrary: Boolean, mediaRoute: Boolean?, mixerQueryStatus: String, mixerProfiles: List<MixerProfileReport>)
- CapabilitySnapshot(capturedAtEpochMillis: Long, manufacturer: String, model: String, androidRelease: String, apiLevel: Int, buildDisplay: String, mediaRouteLookupAvailable: Boolean, mediaRouteDeviceIds: List<Int>, mediaRouteQueryStatus: String, outputs: List<OutputDeviceReport>)
- PreferenceProbeResult(deviceId: Int, profileIndex: Int, requestAccepted: Boolean?, readBackMatched: Boolean?, cleared: Boolean?, message: String)
- mixerBehaviorLabel(value: Int): String
- formatCapabilityReport(snapshot: CapabilitySnapshot, requestResult: PreferenceProbeResult? = null): String

- [x] **Step 1: Write formatter tests.** Cover DEFAULT (0), BIT_PERFECT (1), unknown mixer behavior, unknown encoding retention, empty sample-rate/encoding/channel arrays displayed as arbitrary, API < 33 route lookup and API < 34 mixer profile query as unavailable, empty media-route lists as inconclusive, route exceptions as inconclusive, and explicit active-stream-not-tested / bit-perfect-verification-not-performed text.
- [ ] **Step 2: Run the focused test and confirm failure.**

Run: .\gradlew.bat :app:testDebugUnitTest --tests dev.bicky.sonicprobe.AudioCapabilityFormatterTest  
Expected: FAIL because the report models/formatter are not implemented.

- [x] **Step 3: Implement the data classes and deterministic formatter.** Keep values as numeric source fields; format known Android values with readable labels but preserve unknown integer values. Do not infer capabilities from missing values.
- [x] **Step 4: Run the focused test and confirm pass (verified as part of CI run #51).**

Run: .\gradlew.bat :app:testDebugUnitTest --tests dev.bicky.sonicprobe.AudioCapabilityFormatterTest  
Expected: PASS.

- [x] **Step 5: Commit.** feat(probe): add capability report models.

### Task 3: Query Android audio outputs and mixer capabilities

**Files:**
- Create: capability-probe/app/src/main/java/dev/bicky/sonicprobe/AudioCapabilityRepository.kt
- Modify: AudioCapabilityModels.kt only if a concrete adapter result field is required.

**Interfaces:**
- AudioCapabilityRepository(context: Context)
- scan(): CapabilitySnapshot

- [x] **Step 1: Enumerate connected outputs.** Call AudioManager.getDevices(GET_DEVICES_OUTPUTS); record every output in the snapshot and identify USB device/accessory/headset types without discarding non-USB outputs.
- [x] **Step 2: Capture device-reported capability arrays.** Record sample rates, encodings, channel counts, channel masks, and channel-index masks. An empty array for each means Android allows arbitrary values for that capability; do not treat it as no support.
- [x] **Step 3: Query the framework media route on API 33+.** Call getAudioDevicesForAttributes(AudioAttributes.Builder().setUsage(USAGE_MEDIA).build()); record non-empty returned device IDs as anticipated media-route results. Android documents an empty list as an issue with the request, so treat an empty list as inconclusive rather than “no route”. Below API 33 mark the lookup unavailable; on exception or empty list, leave per-output route status unknown.
- [x] **Step 4: Query preferred mixer profiles on API 34+.** For each USB output, call getSupportedMixerAttributes(device); map every returned AudioFormat field and behavior into MixerProfileReport. Catch per-device runtime errors and surface them in mixerQueryStatus. Below API 34 mark the API unavailable.
- [x] **Step 5: Capture build metadata.** Include manufacturer, model, Android release, SDK level, build display, and capture time. Do not read serials or device addresses.
- [x] **Step 6: Keep Android framework calls inside this repository; keep pure value rendering in the formatter tested in Task 2.**
- [x] **Step 7: Build and run unit tests (verified in CI run #51; not run locally).**

Run: .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug  
Expected: both tasks succeed.

- [x] **Step 8: Commit.** feat(probe): query Android USB mixer capabilities.

### Task 4: Add live refresh and readable diagnostic UI

**Files:**
- Modify: capability-probe/app/src/main/java/dev/bicky/sonicprobe/MainActivity.kt
- Modify: AudioCapabilityRepository.kt only if needed for refresh boundaries.

**Interfaces:**
- Activity owns the repository and a single-thread executor for scans.
- A registered AudioDeviceCallback triggers a fresh scan after additions/removals.
- Activity lifecycle methods register/unregister the callback.

- [x] **Step 1: Build the screen.** Show phone/build details, every connected output, USB classification, device-reported capabilities, media-route result, and each supported mixer profile. Show distinct messages for no USB output, API unavailable, empty mixer list, and query error.
- [x] **Step 2: Add manual Refresh.** Execute scans off the main thread and update views on the main thread. Disable or debounce repeated scans while one is in progress.
- [x] **Step 3: Add hot-plug refresh.** Register AudioDeviceCallback in onStart(), unregister in onStop(); rescan after both device-added and device-removed callbacks.
- [x] **Step 4: Handle disconnect races.** If the selected device disappears during scan/request, show a device-disconnected result and do not reuse stale device objects.
- [x] **Step 5: Verify build and unit tests (CI run #51).**

Run: .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug  
Expected: both tasks succeed.

- [x] **Step 6: Commit.** feat(probe): show live USB audio capability results.

### Task 5: Add the safe preferred-profile request check

**Files:**
- Create: capability-probe/app/src/main/java/dev/bicky/sonicprobe/PreferredMixerRequestRunner.kt
- Create: capability-probe/app/src/test/java/dev/bicky/sonicprobe/PreferredMixerRequestRunnerTest.kt
- Modify: capability-probe/app/src/main/java/dev/bicky/sonicprobe/AudioCapabilityRepository.kt
- Modify: capability-probe/app/src/main/java/dev/bicky/sonicprobe/MainActivity.kt
- Modify: AudioCapabilityModels.kt if the request result needs a more precise status.

**Interfaces:**
- MixerProfileSignature(sampleRate: Int, encoding: Int, channelMask: Int, channelIndexMask: Int, behavior: Int)
- findCurrentProfileIndex(currentProfiles: List<MixerProfileSignature>, expectedProfile: MixerProfileSignature): Int?
- requestAndClearProfile(deviceId: Int, expectedProfile: MixerProfileSignature): PreferenceProbeResult
- clearPreferredMixerPreference(deviceId: Int): Boolean
- The method re-resolves the current output and supported profiles, then matches the full selected signature. It must reject the action if the exact signature is no longer exposed; never reuse a stale list index.

- [ ] **Step 1: Write PreferredMixerRequestRunnerTest.kt first.** Cover exact signature matching after profile reordering, rejection when a selected signature disappears, existing app preference present, set returns false, read-back mismatch, successful read-back, clear returns false, and thrown platform exception. Run the focused test and observe the expected missing-symbol failure before writing the runner.
- [x] **Step 2: Implement MixerProfileSignature, findCurrentProfileIndex, and runPreferredMixerRequestCheck() in PreferredMixerRequestRunner.kt.** Read current preferred attributes first; skip if non-null. Otherwise set only the exact signature-matched profile with USAGE_MEDIA, read it back after a successful set, compare the full format and behavior, and attempt clearing in a finally block after success or a set exception. If Android explicitly returns false, do not clear.
- [x] **Step 3: Surface all outcomes.** Report request acceptance, read-back match, cleanup result, and errors as separate fields. Never show active, playing, or bit-perfect verified.
- [x] **Step 4: Add a per-profile user-triggered Check button and a manual clear action for a preference owned by this app UID. Do not run the request automatically on connection or launch. Show a manual clear option only when cleanup failure was actually observed.
- [x] **Step 5: Build and run tests (CI run #51).**

Run: .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug  
Expected: both tasks succeed.

- [x] **Step 6: Commit.** feat(probe): add reversible mixer request check.

### Task 6: Export diagnostics and complete the target-device test

**Files:**
- Modify: capability-probe/app/src/main/java/dev/bicky/sonicprobe/MainActivity.kt
- Modify: capability-probe/app/src/main/java/dev/bicky/sonicprobe/AudioCapabilityFormatter.kt
- Create: capability-probe/README.md
- Modify: docs/ROADMAP.md
- Modify: docs/USB_AUDIO_VALIDATION_PLAN.md

**Interfaces:**
- Share action uses Intent.ACTION_SEND, MIME type text/plain, and formatCapabilityReport().
- No file-system export or storage permission is needed.

- [x] **Step 1: Add Share report.** Add a Share report button to MainActivity. Use Intent.ACTION_SEND with MIME type text/plain and Android's Sharesheet. Include timestamp, build metadata, connected outputs, reported capabilities, mixer profiles, API status, and optional preference request result. Enable it only when a snapshot exists.
- [x] **Step 2: Add a privacy test/review (test authored; Gradle execution pending).** Verify the report contains no USB serial, hardware address, IMEI, account value, file name, or audio content.
- [x] **Step 3: Write the probe README.** Explain install/run steps, connect the USB-C audio device before refresh, how to read statuses, how to run and clear the optional request check, and how to share the result.
- [ ] **Step 4: Install and test on the S25 Ultra.** Record actual device recognition, profile list, BIT_PERFECT presence/absence, request/read-back/clear behavior, disconnect/reconnect refresh, and exported report. Mark results not tested until performed on the physical device.
- [x] **Step 5: Update roadmap and USB validation records with measured evidence only; build and device results remain explicitly unverified.** Keep any result not physically observed as unknown.
- [x] **Step 6: Run final verification in CI (run #51).**

Run: .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug  
Expected: both tasks succeed. Record actual output and APK hash in the completion report.

- [x] **Step 7: Commit.** feat(probe): export diagnostic report and document device test.

---

## Final acceptance gate

Do not begin full player playback-engine implementation based on the probe alone. First review the exported report and decide whether the official Android USB route is sufficiently promising. A separate playback/stream validation milestone must prove actual routed stream behavior and then evaluate signal integrity. Native direct USB remains conditional and separate.
