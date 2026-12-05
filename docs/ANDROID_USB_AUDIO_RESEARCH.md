# Android USB Audio Research Notes

**Research date:** 2026-12-05  
**Target:** Samsung Galaxy S25 Ultra SM-S938B, Android 17 / API 37 (per the user's latest device report)  
**Status:** Framework capability results and a UAC1 DAC descriptor profile have been collected on the target phone. A third-party app reports sustained native/libusb playback on this exact phone/DAC combination. Sonic's own USB permission flow, transport, and sample-identity verification remain untested.

## Executive result

There are two distinct routes worth evaluating:

1. **Android's official USB audio path with preferred mixer attributes.** This was exercised at the framework-configuration level on the S25 Ultra. The connected USB audio output exposed only `DEFAULT` mixer behaviors; no `BIT_PERFECT` profile was returned in the supplied report.
2. **A native direct-USB path.** Android's public `UsbRequest` API does not expose isochronous transfers. A third-party app has now reported sustained libusb isochronous playback on this S25 Ultra with a known UAC1 DAC. That is concrete reference-device evidence that the native route can work here, although Sonic's own implementation and sample accuracy remain unverified.

The immediate next step is to reproduce the reference DAC's UAC1 streaming mode in Sonic's own engine, including rate control, 1 ms packet scheduling, disconnect recovery, and safe hand-back to Android.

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

The Sonic Probe parser now reads UAC1 AudioStreaming General descriptors, Type I PCM format descriptors with discrete sample rates, and Feature Unit master controls. It still does not issue USB Audio Class control transfers. Runtime sample-rate setting, device volume/mute control requests, and sustained endpoint transfers remain separate operations. Endpoint packet size alone must not be interpreted as a complete sample-rate list.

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

1. Run the new UAC1 descriptor parser fixture in CI and verify the result matches the supplied 0x3654:0x5678 descriptor dump.
2. Implement a bounded native POC for UAC1 synchronous isochronous OUT, covering interface 1 alt settings 1/2, 44.1/48 kHz sampling-frequency control, and 16/24-bit stereo PCM.
3. Use SOF-synchronous packet pacing: 48 samples per 1 ms at 48 kHz; at 44.1 kHz, distribute 44/45-sample packets with an exact long-term average. Confirm exact requirements against UAC1 before implementation.
4. Verify per-packet completion status, sustained output, underrun/error counters, and safe hot-unplug/reconnect behavior.
5. Test DAC volume/mute control and safe restoration of prior device state.
6. Reproduce the same behavior in Sonic on the S25 Ultra and this DAC; then test a second Android device and at least one different UAC implementation.
7. Trace dithering and processing so format-matched output is not labelled bit-perfect unless sample identity is adequately established.

## Current conclusion

- **Go:** continue with read-only USB descriptor identification.
- **Measured limitation:** the current S25 Ultra report exposed only `DEFAULT` preferred-mixer profiles for the tested cheap USB audio device; no `BIT_PERFECT` profile was returned.
- **Reference-device evidence:** a third-party app reports direct/libusb isochronous playback on the S25 Ultra with the identified UAC1 DAC; Sonic's own implementation remains unverified.
- **Go:** build a bounded native UAC1 transport POC against this descriptor profile.
- **No bit-perfect claim:** the third-party `app.log` labels matching-format sessions bit-perfect while `usbaudio.log` also says dithered. No independent sample-identity measurement was supplied.


### 6. Real UAC1 DAC and direct-USB playback report (2026-12-05)

The user supplied a raw descriptor dump plus `usbaudio.log` and `app.log` from TrueSample Player 1.1.0, running on the Galaxy S25 Ultra (SM-S938B, Android 17 / API 37). This is a different, identified USB audio device from the earlier generic baseline dongle.

**Device identity and class topology**

- USB VID:PID: `0x3654:0x5678` (the report prints the same values without the `0x` prefix).
- Device descriptor `bcdUSB = 0x0110` (USB 1.10); device revision `0x0110`.
- AudioControl descriptor `bcdADC = 0x0100` (USB Audio Class 1.0 / UAC1).
- One configuration, four interface numbers, 276 bytes of configuration descriptors.
- Audio function association spans interfaces 0–2: interface 0 is AudioControl; interfaces 1 and 2 are AudioStreaming. Interface 3 is HID.
- AudioControl Header reports two streaming interfaces (1 and 2).

**Playback formats advertised by UAC1 Type I descriptors**

| Interface / alternate | Channels | Subframe | Effective resolution | Discrete rates | OUT endpoint | Maximum packet |
|---|---:|---:|---:|---|---|---:|
| 1 / alt 1 | 2 | 3 bytes | 24-bit | 44,100 and 48,000 Hz | 0x03 | 288 bytes |
| 1 / alt 2 | 2 | 2 bytes | 16-bit | 44,100 and 48,000 Hz | 0x03 | 192 bytes |

Both playback endpoints have standard endpoint `bmAttributes = 0x0D`: isochronous transfer type, synchronous synchronization type, and data usage. Both use `bInterval = 1`. Their class-specific endpoint descriptor sets the sampling-frequency-control bit. There is no separate feedback endpoint in these playback alternate settings. Do not describe this as an asynchronous-feedback DAC; the descriptor identifies synchronous isochronous OUT endpoints.

Interface 2 alt 1 is a distinct capture path: stereo Type I PCM, 16-bit in 2-byte subframes, 48,000 Hz, isochronous IN endpoint 0x83 with a 192-byte maximum packet. It is not a third playback mode. Interface 3 exposes HID interrupt IN endpoint 0x82, 8-byte packet, interval 1; its HID report descriptor has not yet been decoded, so the report must not be labelled as a confirmed volume-button interface.

**Audio controls**

- Playback Feature Unit 2 (source terminal 1) has master control bits `0x03`: UAC1 mute and volume controls. Its two channel-control entries are zero, so the descriptor advertises master rather than per-channel controls.
- Feature Unit 5 (source terminal 4) advertises the same master controls on the capture path.
- The playback log reads and restores DAC master-volume values. Reported values vary between `-69.0 dB`, `-1.0 dB`, and `+3.0 dB` during the test sessions. The player must keep hardware volume changes explicit, read back accepted values, and restore prior state on release/failure where possible.

**Evidence of direct USB streaming on this exact phone/device combination**

The third-party app log reports successful libusb claims of interfaces 0 and 1, UAC1 playback stream setup, and repeated streaming at 1,000 packets/second. It reports sessions including:

- 44.1 kHz / 16-bit source to the 44.1 kHz / 16-bit alternate setting;
- 44.1 kHz / 16-bit source to 48 kHz / 24-bit with resampling and conversion;
- 44.1 kHz / 32-bit source to 44.1 kHz / 24-bit with bit-depth conversion;
- 44.1 kHz / 32-bit source to 48 kHz / 24-bit with resampling and bit-depth conversion.

The app reports frame totals such as 14,382,921, 7,767,333, and 8,755,232 frames with zero underruns and zero USB errors in those session summaries. It also reports device disconnects as `LIBUSB_ERROR_NO_DEVICE`, followed by later reopen/claim/stream sessions. This materially changes the feasibility assessment: **a third-party implementation has demonstrated sustained native/libusb isochronous streaming on this reported S25 Ultra + DAC + Android build combination.** It is no longer merely a theoretical native feasibility candidate for this one combination.

This remains third-party test evidence, not a test of Sonic Player's own transport. It does not establish compatibility with every Android OEM, DAC, cable, hub, or firmware. Sonic must reproduce the behavior independently, including disconnect recovery and system-audio hand-back.

**Bit-perfect label discrepancy — unresolved**

The third-party `app.log` labels several 44.1 kHz / 16-bit source to 44.1 kHz / 16-bit output sessions as `bit-perfect`. The corresponding `usbaudio.log` streaming lines also say `dithered`, including those same-format sessions. If dither was actually applied to the PCM samples, the output is not bit-identical to the decoded source. The log may be reporting an enabled dither stage rather than dither actually applied, but the supplied evidence does not resolve that.

Therefore, record these as **format-matched direct USB sessions reported as bit-perfect by the third-party app, with unresolved dither metadata**. Do not treat them as independent bit-perfect verification. The report includes no USB loopback capture, digital sample comparison, or other independent sample-identity measurement. EQ is reported OFF with zero active bands, which is necessary for an unprocessed path but is not sufficient proof by itself.

**Disconnect and resource-lifecycle observations**

- `LIBUSB_ERROR_NO_DEVICE` appears during endpoint resubmission and interface release after device removal; this is a real hot-unplug path our engine must handle without crash, stale queue resubmission, or false underrun reporting.
- Some close sequences show a successful interface-1 release followed by `LIBUSB_ERROR_NOT_FOUND` on another release attempt. This may be duplicate-release bookkeeping and deserves review in our own transport lifecycle; the third-party log alone does not identify its root cause.
- The app restores the DAC volume and reattaches Android's driver on normal hand-back. These operations need failure-safe cleanup, but no assumption should be made that every OEM permits the same hand-back behavior.

**Effect on the project decision**

- Upgrade direct USB from a speculative research item to an implementation track with a proven reference hardware profile.
- Keep Android-managed playback as the universal fallback; direct USB must remain optional and device/route scoped.
- Build a UAC1 descriptor model that parses AudioStreaming General, Type I PCM formats/rates, endpoint sync/usage, Feature Units, and terminal links. The Sonic Probe parser now has a regression fixture for this raw DAC descriptor.
- Implement a bounded native engine first for UAC1 synchronous isochronous OUT, 16/24-bit stereo, 44.1/48 kHz, sampling-frequency control, and safe device-volume state handling. Do not generalize to UAC2 or asynchronous feedback until other device fixtures require it.
- Resolve the dither/bit-perfect claim by tracing the actual PCM path and, if possible, comparing captured output samples before presenting a bit-perfect status.

Specification references:
- https://www.usb.org/sites/default/files/audio10.pdf (UAC1 AudioStreaming endpoint and class-specific descriptors)
- https://www.usb.org/sites/default/files/frmts10.pdf (Type I format descriptors and discrete sample rates)
