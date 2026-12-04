# Android USB Capability Probe — Design

**Date:** 2026-12-05  
**Status:** Proposed implementation design. Technical choices are delegated to the assistant under the user's standing instruction to proceed with sensible defaults.  
**Target:** Samsung Galaxy S25 Ultra (SM-S938B), Android 16 / One UI 9.

## Intent

Build a small Android diagnostic app that answers one narrow question before the music player is built: what USB audio output devices and preferred mixer configurations does this phone expose through Android's public audio framework?

This is an engineering instrument, not the music player and not a USB driver. Its report will provide measured evidence from the actual phone and connected USB-C audio device.

## Goals

- Enumerate currently connected Android audio outputs and identify USB audio output types.
- Show output capabilities reported by AudioDeviceInfo: sample rates, encodings, and channel counts.
- On API 34+, query AudioManager.getSupportedMixerAttributes() for each USB audio output.
- Show every returned mixer's encoding, sample rate, channel mask/index mask, and behavior (DEFAULT or BIT_PERFECT).
- On API 33+, separately show the output device(s) Android reports for AudioAttributes.USAGE_MEDIA.
- Offer an explicit, reversible API request check for a user-selected profile: set it, read it back, and clear it. Report each result separately.
- Refresh on connect/disconnect, provide manual refresh, and share a plain-text diagnostic report.
- Record phone/build information needed to identify the test environment without collecting personal identifiers.

## Non-goals

- No music playback, test tone, AudioTrack, decoder, DSP, or sample comparison.
- No raw USB descriptor parser, UsbManager permission flow, USB interface claiming, native code, libusb, or isochronous transfers.
- No library, playlist, player UI, streaming service, account, network access, telemetry, or cloud upload.
- No claim that Android-reported capabilities equal the DAC's complete USB descriptor capabilities.
- No claim that a supported/accepted mixer profile is active during playback or proves bit-perfect output.

## Approaches considered

1. **Android framework capability probe — chosen.** Use AudioManager and AudioDeviceInfo. This directly tests the official Android route prioritized by the architecture, is low-risk, and does not take control of the USB interface.
2. **Raw USB / native descriptor probe first — deferred.** This could expose lower-level descriptors, but adds USB permission and native transport complexity before we know whether the supported platform path is sufficient. It remains a separate, conditional investigation.
3. **Build the complete player first — rejected for this milestone.** That would build around unknown Samsung HAL behavior and could waste work if the expected output path is not exposed.

## Runtime behavior and evidence labels

The app must distinguish:

- **Connected output:** returned by AudioManager.getDevices(GET_DEVICES_OUTPUTS).
- **USB audio output:** one of TYPE_USB_DEVICE, TYPE_USB_HEADSET, or TYPE_USB_ACCESSORY.
- **Device-reported capabilities:** values from AudioDeviceInfo; these are Android framework reports, not a raw descriptor dump.
- **Mixer profiles exposed:** entries returned by getSupportedMixerAttributes() on API 34+.
- **Media routing result:** the device(s) returned by getAudioDevicesForAttributes(USAGE_MEDIA) on API 33+. This is a framework routing query for that usage, not proof that this app has an active stream.
- **Media route query status:** distinguish API unavailable, a non-empty route result, an empty result, and an exception. Android documents an empty list as an issue with the request, so an empty result is inconclusive, not proof that no route exists. If the query is empty or throws, per-output route status is unknown rather than no.
- **Request accepted:** boolean result from setPreferredMixerAttributes().
- **Request read-back:** whether getPreferredMixerAttributes() returns the selected configuration.
- **Preference cleared:** result from clearPreferredMixerAttributes() after the optional request check.
- **Active stream / verified bit-perfect:** always not tested by this probe. It creates no audio stream and does not inspect samples at the DAC.

API-level handling:
- Below API 33, report media-routing lookup as unavailable.
- Below API 34, report preferred-mixer querying/request as unavailable. Do not mislabel this as unsupported by the DAC.
- An empty mixer-profile list means Android did not expose configurable profiles for that output through this API. It is not a raw USB descriptor verdict.
- Empty AudioDeviceInfo sample-rate, encoding, channel-count, channel-mask, and channel-index-mask arrays are reported as supporting arbitrary values according to Android's API contract.
- Unknown encoding or mixer-behavior constants must be retained as numeric values and displayed as unknown, never dropped or mapped to a known format.

## Optional preference request check

The user must explicitly tap the check for a specific profile. The check uses AudioAttributes.USAGE_MEDIA and only a profile just returned by Android for that currently connected USB device.

1. Re-resolve the device and its supported profiles; match the selected full format/behavior signature, not a stale UI index. If no exact match remains, reject the check.
2. Read the existing preferred attributes for this app UID. If a preference already exists, skip the test rather than overwrite it.
3. Call setPreferredMixerAttributes().
4. If accepted, read back with getPreferredMixerAttributes() and compare format plus mixer behavior.
5. Clear the preference in a finally path after a successful set or an exception during the set call, and report whether clearing succeeded. Do not clear anything when Android explicitly rejects the request.
6. If clearing fails, show a visible unresolved-state warning and keep a manual clear action available for this app's preference.

This check changes only the calling app UID's media preference, not a system-wide DAC setting. Even when request, read-back, and clearing all succeed, the result proves only API/configuration behavior. No AudioTrack is created, so no stream activation or bit-perfect sample identity is tested.

MODIFY_AUDIO_SETTINGS is declared in the manifest; Android documents it as a normal permission. No runtime permission prompt is expected. Do not request USB Host permission for this framework-only probe.

## Implementation choices

- Kotlin, one standard Android Activity, and simple platform views. Keep the probe dependency-light; no Compose, native module, or AndroidX library is required for this diagnostic app.
- Android Gradle Plugin 9.5.3, Gradle 9.6.0, JDK 17, compile/target SDK 36, minimum SDK 26.
- Use AGP 9 built-in Kotlin support; do not also apply the legacy org.jetbrains.kotlin.android plugin.
- Pure Kotlin data models and formatting helpers stay separate from Android framework calls.
- Run system queries off the main thread; render results on the main thread.
- Register AudioDeviceCallback while the Activity is started and unregister it when stopped.
- Share diagnostics through Android's Sharesheet as plain text. No storage permission or file export is needed.

## Privacy

Include manufacturer, model, Android release/API level, and build display. Include the transient Android audio-device ID only to correlate entries within one report. Do not read, store, or export USB serials, device addresses, IMEI, account data, filenames, or audio content. The app has no Internet permission, telemetry, or cloud dependency.

## Acceptance criteria

1. Builds a debug APK with the documented Gradle wrapper and SDK.
2. Lists currently connected output devices and clearly identifies USB output types.
3. Correctly distinguishes API-unavailable, no USB output, USB output with no mixer profiles, and USB output with returned profiles.
4. Shows all returned profile formats and behavior values, including unknown values.
5. Refreshes when an output is connected or disconnected and unregisters listeners with the Activity lifecycle.
6. Optional request check is user-triggered, uses only a currently returned profile, reads back the result, clears it, and exposes cleanup failure.
7. Plain-text report contains environment, output, mixer, route, and request-check evidence without personal identifiers.
8. UI and report explicitly state that active-stream and bit-perfect sample verification were not performed.
9. Unit tests cover pure mapping/formatting and negative cases. The target-phone manual test is recorded separately; no hardware result is claimed until run on the S25 Ultra.

## References

- Android AudioManager: https://developer.android.com/reference/android/media/AudioManager
- Android AudioDeviceInfo: https://developer.android.com/reference/android/media/AudioDeviceInfo
- Android AudioMixerAttributes: https://developer.android.com/reference/android/media/AudioMixerAttributes
- Android MODIFY_AUDIO_SETTINGS: https://developer.android.com/reference/android/Manifest.permission#MODIFY_AUDIO_SETTINGS
- AOSP preferred mixer attributes on USB: https://source.android.com/docs/core/audio/preferred-mixer-attr
- Android Gradle Plugin 9.5 release notes: https://developer.android.com/build/releases/agp-9-5-0-release-notes
- Android built-in Kotlin migration: https://developer.android.com/build/migrate-to-built-in-kotlin
