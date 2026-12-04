# Android USB Audio Research Notes

**Research date:** 2026-12-05  
**Target:** Samsung Galaxy S25 Ultra SM-S938B, Android 16 / One UI 9  
**Status:** Documentation research only. No code, device descriptors, Samsung HAL capability results, or physical playback tests have been produced.

## Executive result

There are two distinct routes worth evaluating:

1. **Android's official USB audio path with preferred mixer attributes.** This should be tested first. Android 14 (API 34) introduced public APIs that let an app query supported USB mixer configurations and request a preferred configuration. The optional `BIT_PERFECT` mixer behavior can bypass framework mixing, software volume scaling, sample-rate conversion, and effects when the device vendor's Audio HAL implements it.
2. **A native direct-USB path.** Android's public `UsbRequest` API does not expose isochronous transfers. However, libusb documents an unrooted Android hand-off in which the app obtains USB permission with `UsbManager`, opens the device, passes `UsbDeviceConnection.getFileDescriptor()` to native code, and wraps that descriptor with `libusb_wrap_sys_device()`. This makes native investigation plausible, but does not prove that isochronous streaming works on every Android build or on this Samsung device.

Google recommends preferred mixer attributes rather than directly taking over USB devices, warning that direct access can create security issues, interfere with media playback from other apps, and affect alarms, notifications, and ringtones. Therefore, native direct USB is a conditional research path, not the default design.

## Findings

### 1. Public Android USB Host API

The Android `UsbRequest` reference states that requests can be used for **bulk and interrupt** endpoints. It does not list isochronous transfer support. USB Audio streaming normally uses isochronous endpoints, so this API alone is not a sufficient custom USB Audio streaming engine.

Sources:
- https://developer.android.com/reference/android/hardware/usb/UsbRequest
- https://developer.android.com/develop/connectivity/usb/host

### 2. Official preferred mixer attributes

Android 14 / API 34 added:
- `AudioManager.getSupportedMixerAttributes(AudioDeviceInfo)`
- `AudioManager.setPreferredMixerAttributes(AudioAttributes, AudioDeviceInfo, AudioMixerAttributes)`
- `AudioManager.getPreferredMixerAttributes(...)`
- `AudioManager.clearPreferredMixerAttributes(...)`

Relevant constraints:
- Only USB devices are currently allowed for setting preferred mixer attributes.
- The supported configurations must be queried; do not assume a particular rate, encoding, channel layout, or mixer behavior.
- The current documented usage is `AudioAttributes.USAGE_MEDIA`; use the same audio attributes and matching `AudioFormat` for playback.
- `setPreferredMixerAttributes` requires `MODIFY_AUDIO_SETTINGS` and reports whether the request was accepted.
- The `BIT_PERFECT` behavior is optional, and is supported only when the vendor's AIDL Audio HAL implements it and exposes the `AUDIO_OUTPUT_FLAG_BIT_PERFECT` output flag for the USB dynamic mix port.
- When implemented and selected, the HAL must not modify the stream through volume scaling, sample-rate conversion, audio effects, or DSP mixing; volume is expected to be handled by the hardware.

**Important:** A successful API call or a returned `BIT_PERFECT` configuration is strong route/configuration evidence, but not an independent proof that every sample reaching the physical DAC is identical to the source. Preserve separate states for API support, request acceptance, route/configuration observation, and independently verified bit-perfect output.

Sources:
- https://developer.android.com/reference/android/media/AudioManager
- https://source.android.com/docs/core/audio/preferred-mixer-attr
- https://developer.android.com/media/platform/improve-audio-playback

### 3. Native direct USB candidate

The libusb Android documentation describes this permission and descriptor hand-off:
1. Discover the device and obtain runtime permission using Android's `UsbManager`.
2. Open it with `UsbManager.openDevice()`.
3. Get `UsbDeviceConnection.getFileDescriptor()`.
4. Pass the descriptor through JNI/JNA to native code.
5. Use `libusb_wrap_sys_device()`, with libusb device discovery disabled for this Android use case.

The same documentation explicitly warns that the approach has no guarantee of continuing to work on future Android versions. Its example demonstrates device access and descriptor inspection; it is **not proof of stable isochronous audio streaming on Android 16 or One UI 9**.

libusb's general asynchronous API does implement isochronous transfers and exposes per-packet completion status. That capability at the library level does not settle the Android-specific file-descriptor, kernel-driver, SELinux, timing, and device-compatibility questions.

Sources:
- https://github.com/libusb/libusb/blob/master/android/README
- https://github.com/libusb/libusb/blob/master/android/examples/unrooted_android.c
- https://libusb.sourceforge.io/api-1.0/group__libusb__asyncio.html

### 4. Samsung target remains unverified

The S25 Ultra is running Android 16 / One UI 9, but Android version alone does not prove that Samsung's USB Audio HAL exposes the optional bit-perfect behavior. Nor does it prove that native isochronous transfers are available to an ordinary app on this exact firmware.

The connected USB-C audio device is also unidentified. Its VID/PID, UAC revision, endpoint topology, clocking, and supported formats must be inspected before any device-specific claim.

## Recommended engineering order

1. Build a small capability probe, not a polished player.
2. On the S25 Ultra with the actual USB-C audio device connected, enumerate output devices and query `getSupportedMixerAttributes()`.
3. Record every returned `AudioFormat` and mixer behavior, especially whether `BIT_PERFECT` appears.
4. In the diagnostic probe, make the request only after explicit user action; record the return value, read-back, and cleanup result. The probe does not play a stream or observe an active stream route.
5. Test ordinary Android USB playback and preferred-mixer playback separately. Do not infer bit-perfect output from a DAC's sample-rate display.
6. Only if the official route is inadequate, run a bounded native feasibility spike using the Android-granted file descriptor. Confirm interface claim, isochronous OUT submissions, per-packet completion status, sustained transfer, disconnect handling, and impact on other system audio.
7. Do not import or copy another application's implementation. Any native dependency requires an independent maintenance, security, and license review.

## Current conclusion

**No-go for claiming a working custom direct-USB audio engine today.**  
**Go for an Android preferred-mixer capability probe.**  
**Conditional research only for native direct USB.**

No bit-perfect capability is confirmed for the S25 Ultra or the user's connected device.

## 5. Implementation details confirmed for the capability probe

The first diagnostic app will use the Android framework only:

- AudioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) enumerates connected output devices. The probe will preserve the complete output list and identify USB audio types (TYPE_USB_DEVICE, TYPE_USB_HEADSET, TYPE_USB_ACCESSORY).
- AudioDeviceInfo.getSampleRates(), getEncodings(), getChannelCounts(), getChannelMasks(), and getChannelIndexMasks() describe framework-reported capabilities. Android documents an empty array as arbitrary/not enumerated for each of these fields; it must not be presented as supports none.
- AudioManager.getAudioDevicesForAttributes(USAGE_MEDIA) (API 33+) reports devices Android anticipates for the media usage. An empty list is documented as an issue with the request, so it is inconclusive; it does not establish that no route exists. The result is not proof that this app has an active playback stream.
- AudioManager.getSupportedMixerAttributes(device) (API 34+) returns the configurations an app can request for that device. Non-USB devices may return an empty list.
- AudioMixerAttributes.getFormat() and getMixerBehavior() provide sample format/rate/channel layout and DEFAULT/BIT_PERFECT behavior.
- setPreferredMixerAttributes() and clearPreferredMixerAttributes() require MODIFY_AUDIO_SETTINGS, documented as a normal permission. The optional probe check will be user-triggered, skip if a preference already exists for this app, read back an accepted request, and attempt cleanup in a finally path.

This first probe will not instantiate AudioTrack or play a test signal. Therefore it cannot report the app's active stream route, sample continuity, or bit-perfect sample identity. Those require a later playback and independent validation milestone.

Current official references:
- https://developer.android.com/reference/android/media/AudioManager
- https://developer.android.com/reference/android/media/AudioDeviceInfo
- https://developer.android.com/reference/android/media/AudioMixerAttributes
- https://developer.android.com/reference/android/Manifest.permission#MODIFY_AUDIO_SETTINGS
- https://source.android.com/docs/core/audio/preferred-mixer-attr
