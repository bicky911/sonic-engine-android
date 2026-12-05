# Android USB Audio Research Notes

**Research date:** 2026-12-05  
**Target:** Samsung Galaxy S25 Ultra SM-S938B, Android 17 / API 37 (per the user's latest device report)  
**Status:** Android framework capability results have been collected on the target phone. A read-only USB descriptor inspection path is being implemented in Sonic Probe; that new USB Host flow has not yet been exercised on the phone. No playback or bit-perfect sample validation has been performed.

## Executive result

There are two distinct routes worth evaluating:

1. **Android's official USB audio path with preferred mixer attributes.** This was exercised at the framework-configuration level on the S25 Ultra. The connected USB audio output exposed only `DEFAULT` mixer behaviors; no `BIT_PERFECT` profile was returned in the supplied report.
2. **A native direct-USB path.** Android's public `UsbRequest` API does not expose isochronous transfers. A native libusb hand-off using an Android-granted file descriptor is documented, so further feasibility research is possible, but it is not proof that an ordinary app can sustain isochronous audio streaming on this Samsung firmware.

The immediate next step is to identify the actual DAC/headphone hardware by inspecting its USB descriptors. The inexpensive connected device is a baseline, not a substitute for testing the separate DAC the user plans to buy.

## Findings

### 1. Public Android USB Host API

Android's USB Host API exposes device enumeration, permission, opening a device, interfaces/endpoints, and raw USB descriptors. `UsbDeviceConnection.getRawDescriptors()` is a public API (API 13+) that returns raw USB descriptors that are not represented by higher-level API objects.

Access flow:
1. Enumerate the connected device through `UsbManager.deviceList`.
2. Ask the user for temporary device access using `UsbManager.requestPermission()` when `hasPermission()` is false.
3. Open the device with `UsbManager.openDevice()`.
4. Read `UsbDeviceConnection.getRawDescriptors()`.
5. Close the connection.

Android documents USB permission as temporary until the device is disconnected. The read-only descriptor operation does not require claiming an interface or submitting an endpoint transfer. Sonic Probe's descriptor reader deliberately does neither.

The Android `UsbRequest` reference describes bulk and interrupt transfers; it does not provide isochronous endpoint transfers. USB Audio streaming typically relies on isochronous endpoints, so `UsbRequest` alone is not a sufficient custom USB Audio streaming engine.

Sources:
- https://developer.android.com/develop/connectivity/usb/host
- https://developer.android.com/reference/android/hardware/usb/UsbManager
- https://developer.android.com/reference/android/hardware/usb/UsbDeviceConnection
- https://developer.android.com/reference/android/hardware/usb/UsbRequest

### 2. USB Audio Class descriptors

A first-pass descriptor scan can identify:
- USB device VID/PID and USB version;
- configuration descriptors;
- interface class/subclass/protocol;
- AudioControl and AudioStreaming interfaces;
- each interface alternate setting;
- standard endpoints and their direction, transfer type, synchronization type, usage type, packet size, and interval;
- selected class-specific interface descriptor subtype/version fields.

For an AudioStreaming interface, an isochronous OUT endpoint is a *candidate* playback data endpoint. It is not evidence that an application can select the corresponding alternate setting, negotiate the device clock, maintain feedback, or deliver a stable stream.

The present descriptor parser does not issue USB Audio Class control transfers. It therefore does not query UAC clock-source ranges or dynamic sample-rate controls. Endpoint packet size alone must not be interpreted as a complete sample-rate list.

Sources:
- https://www.usb.org/document-library/audio-devices-rev-20-and-adopters-agreement
- https://www.usb.org/document-library/audio-devices-rev-10
- https://developer.android.com/reference/android/hardware/usb/UsbDeviceConnection

### 3. Actual S25 Ultra framework report (2026-12-04)

The user ran the original Sonic Probe on the S25 Ultra with an inexpensive generic USB headphone/audio dongle attached. The report identifies the Android audio output as `TYPE_USB_HEADSET` (type 22) and the media-route query returned that USB output.

Framework-reported output capabilities:
- Sample rates: 44,100 Hz and 48,000 Hz.
- Encodings: PCM 16-bit, PCM float, and packed PCM 24-bit.
- Channel count: 2.
- Android returned eight preferred-mixer profile entries. They represent four unique rate/encoding combinations because each appears with both a stereo channel mask and a two-channel index mask:
  - 44.1 kHz PCM 16-bit — `DEFAULT`
  - 48 kHz PCM 16-bit — `DEFAULT`
  - 44.1 kHz packed PCM 24-bit — `DEFAULT`
  - 48 kHz packed PCM 24-bit — `DEFAULT`
- No `BIT_PERFECT` mixer profile was exposed by the API in this report.
- The app's request for 48 kHz PCM 16-bit stereo was accepted, read back as matching, and successfully cleared.

Interpretation:
- This is evidence that the S25 Ultra firmware exposed the listed framework mixer configurations for this connected USB output at the time of the test.
- The absence of a `BIT_PERFECT` profile means the official preferred-mixer API did not expose that behavior for this device/firmware/accessory combination in this test. It is not proof that every possible native/direct route is impossible.
- The general output encoding list includes PCM float, but no float profile appeared in the preferred-mixer list. Do not conclude that all Android paths are incapable of float from that one difference.
- The report did not list 96 kHz or 192 kHz. It does not establish the DAC silicon's maximum rate.
- Request acceptance/read-back/clear is a configuration test only. There was no active playback stream and no independent sample-identity verification.

Hardware identity remains unknown. The Android product label was generic (`USB-Audio - USB Audio`); no VID/PID or raw USB Audio Class descriptors have yet been captured. The Android audio-device ID and firmware fingerprint are intentionally not repeated here because they are transient and unnecessary for this engineering decision.

### 4. Official preferred mixer attributes

Android 14 / API 34 added:
- `AudioManager.getSupportedMixerAttributes(AudioDeviceInfo)`
- `AudioManager.setPreferredMixerAttributes(AudioAttributes, AudioDeviceInfo, AudioMixerAttributes)`
- `AudioManager.getPreferredMixerAttributes(...)`
- `AudioManager.clearPreferredMixerAttributes(...)`

Relevant constraints:
- Only USB devices are currently allowed for setting preferred mixer attributes.
- Supported configurations must be queried; do not assume a particular rate, encoding, channel layout, or mixer behavior.
- The documented usage for this feature is `AudioAttributes.USAGE_MEDIA`; use the same audio attributes and matching `AudioFormat` for playback.
- `setPreferredMixerAttributes` requires `MODIFY_AUDIO_SETTINGS` and reports whether the request was accepted.
- The `BIT_PERFECT` behavior is optional. A vendor's AIDL Audio HAL must implement and expose the `AUDIO_OUTPUT_FLAG_BIT_PERFECT` output flag for the USB dynamic mix port.
- When this behavior is implemented and selected, the HAL path is intended not to modify the stream through framework mixing, volume scaling, sample-rate conversion, audio effects or DSP mixing.

Google recommends preferred mixer attributes instead of directly taking over USB devices, warning that direct access can create security issues, interfere with media playback from other apps, and affect alarms, notifications, and ringtones.

**Important:** A successful API call or a returned `BIT_PERFECT` configuration is not independent proof that every sample reaching the physical DAC is identical to the source. Keep separate states for API support, request acceptance, actual stream route/configuration, and independently verified sample identity.

Sources:
- https://developer.android.com/reference/android/media/AudioManager
- https://developer.android.com/reference/android/media/AudioMixerAttributes
- https://source.android.com/docs/core/audio/preferred-mixer-attr
- https://developer.android.com/media/platform/improve-audio-playback

### 5. Native direct USB candidate

The libusb Android documentation describes an unrooted Android hand-off:
1. Discover the device and obtain runtime permission with Android's `UsbManager`.
2. Open it with `UsbManager.openDevice()`.
3. Get `UsbDeviceConnection.getFileDescriptor()`.
4. Pass that descriptor to native code through JNI/JNA.
5. Use `libusb_wrap_sys_device()`, with normal libusb device discovery disabled for this Android use case.

The documentation warns that this approach has no guarantee of continuing to work on future Android versions. The example demonstrates device access and descriptor inspection; it is **not proof of sustained isochronous audio streaming on Android 17 / API 37 or this Samsung firmware**.

libusb's general asynchronous API supports isochronous transfers and per-packet completion status. That library-level capability does not settle Android-specific file-descriptor, kernel-driver, SELinux, scheduling, power, or device-compatibility questions.

Sources:
- https://github.com/libusb/libusb/blob/master/android/README
- https://github.com/libusb/libusb/blob/master/android/examples/unrooted_android.c
- https://libusb.sourceforge.io/api-1.0/group__libusb__asyncio.html

## Recommended engineering order

1. Complete the read-only USB descriptor inspection in Sonic Probe.
2. Capture and identify the inexpensive baseline USB headphone's VID/PID, UAC revision, AudioControl/AudioStreaming interfaces, alternate settings, and endpoint topology.
3. Repeat the same report with the new DAC after it arrives. Treat its advertised rates as vendor claims until supported by descriptors, class controls, and playback tests.
4. Compare the USB identity/topology with Android's framework mixer profile report.
5. If the official route remains limited and device evidence warrants it, run a bounded native feasibility spike using the Android-granted file descriptor.
6. For any native spike, verify isochronous OUT submissions, per-packet completion status, sustained transfer, device disconnect/reconnect, clock/feedback behavior, and impact on other system audio.
7. Do not build the full production audio engine until the chosen output path has passed a real-device feasibility test.

## Current conclusion

- **Go:** continue with read-only USB descriptor identification.
- **Measured limitation:** the current S25 Ultra report exposed only `DEFAULT` preferred-mixer profiles for the tested cheap USB audio device; no `BIT_PERFECT` profile was returned.
- **Conditional research:** native direct USB remains technically plausible but unproven; do not assume libusb solves Android isochronous streaming.
- **No claim:** there is still no demonstrated active stream, direct USB playback, or bit-perfect sample identity on this phone.
