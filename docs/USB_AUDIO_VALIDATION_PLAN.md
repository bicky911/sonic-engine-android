# USB Audio Feasibility and Validation Plan

**Status:** Not tested on the target phone or user's audio device. This document defines required evidence; it does not report successful playback.

## 1. Target setup
- Phone: Samsung Galaxy S25 Ultra, SM-S938B.
- OS: Android 16 / One UI 9; record exact firmware/build at test time.
- Audio device: user's USB-C wired audio device; chipset/descriptors unknown.
- Host: Windows 11 25H2, Intel Core i5-10500, 16 GB RAM, Intel UHD 630.
- Connection: direct USB-C; record adapters, hubs, cable, and power arrangement.

## 2. Track A — official Android USB audio path (test first)

Android 14 / API 34 introduced preferred mixer-attribute APIs. The S25 Ultra runs Android 16, but the Samsung Audio HAL's supported configurations are unknown.

A minimal capability probe must:
1. Enumerate connected USB output devices through Android audio APIs.
2. Query `AudioManager.getSupportedMixerAttributes(device)`.
3. Log each supported format: encoding, sample rate, channel mask, and mixer behavior.
4. Determine whether any returned configuration uses `AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT`.
5. The Sonic Probe shows the returned mixer profiles and offers a user-triggered request check. It uses `AudioAttributes.USAGE_MEDIA`, refuses to overwrite an existing preferred setting for this app UID, reads back a successful request, and attempts to clear the temporary preference.
6. On API 33+, query `getAudioDevicesForAttributes(USAGE_MEDIA)` and record the result as anticipated framework routing information, not an active stream route.
7. Treat an empty `getAudioDevicesForAttributes()` list as inconclusive: Android documents it as a request issue, not a confirmed absence of a route. A thrown query is also inconclusive.
8. This capability probe does not instantiate `AudioTrack` or play media, so it cannot identify an active stream route, observe preferred-mixer callbacks during playback, or validate sample continuity. Those belong to a later playback/transport test.

The API requires `MODIFY_AUDIO_SETTINGS`. A successful return means the request was accepted; Android documents that the preference is applied when playback from the same UID is routed to that device. The probe itself has no active stream, so it does not prove that a stream used the preference or that samples reached the physical DAC unchanged. The bit-perfect behavior is optional and vendor-dependent.

### Track A outcomes
- **Supported:** The phone exposes a matching `BIT_PERFECT` configuration and accepts it. Continue to independent output validation.
- **Partial:** Configurable formats exist but only `DEFAULT` behavior is available. Use the platform route honestly; do not call it bit-perfect.
- **Unavailable or inconclusive:** Android returns no mixer profiles, does not expose the USB output, or rejects the request. Record the exact device/build/error; no raw USB descriptor or DAC capability conclusion is implied.

## 3. Track B — native direct USB (conditional)

The public Android `UsbRequest` API supports bulk and interrupt, not isochronous endpoints. libusb documents a possible unrooted Android path that passes the file descriptor from `UsbDeviceConnection` into native code. Its Android documentation warns that this is not guaranteed to keep working on future Android versions. Descriptor inspection via this path is not proof of working isochronous audio.

Proceed only if the official route is inadequate and the native experiment is justified. Required proof:
- User grants Android USB permission; device opens in the app sandbox without root.
- Correct interface can be claimed and alternate setting selected.
- Native layer can submit isochronous OUT transfers on this exact firmware.
- Completion status is inspected per isochronous packet, not just per overall transfer.
- Clocking/feedback works for the actual endpoint synchronization type.
- Sustained playback does not underrun, overrun, drift, or lose packet data.
- Permission revocation, disconnect, app pause/resume, and device reconnect terminate/recover cleanly.
- System audio, alarms, notifications, and other apps are not left broken or permanently deprived of the device.

Do not copy another app/library's audio implementation. Any dependency requires its own maintenance, security, ABI and license review.

## 4. Phase C — identify hardware and descriptors
Capture VID/PID, strings where exposed, device class, configurations, AudioControl/AudioStreaming interfaces, alternate settings, terminal/clock entities, endpoint addresses/types, packet sizes, intervals, synchronization/usage type, supported rates/channels/subslot/bit resolution, app visibility, and permission behavior.

Do not publish serial numbers or unique identifiers in public logs.

## 5. Phase D — format and sample validation
Test only formats actually supported by descriptors and/or the phone's returned mixer attributes. Candidate fixtures, if supported: PCM 16/44.1, PCM 24/48, 24/96, 24/192; lossy MP3/AAC to validate honest source reporting; DSD only after a separate feasibility decision.

For every run record fixture hash/properties, decoder output, DSP state, backend, requested and negotiated format, duration/errors, independent verification method, and result.

## 6. Verification hierarchy
1. Software route evidence confirms backend and configuration only.
2. Transfer integrity evidence validates continuity/error handling.
3. Digital output capture, where suitable, compares captured samples against expected output while accounting for capture limitations.
4. External hardware verification uses an appropriate analyzer or validated capture device.

A DAC display showing sample rate is not proof of sample identity. Listening tests cannot establish bit-perfect output. A preferred-mixer API success is not independent verification.

## 7. Negative tests
Unsupported rate/bit depth/channels; no bit-perfect HAL support; permission denied; USB disconnect; screen off/idle; suspend/resume; focus loss/regain; buffer starvation; malformed media; DSP enabled while bit-perfect requested; software volume change; backend unavailable; and direct-USB claim conflict (if Track B is tested).

The app must fail clearly or disclose fallback. It must never silently label a changed path bit-perfect.

## 8. Go/no-go gate
- **Go for platform bit-perfect mode:** the target device/HAL exposes and accepts `BIT_PERFECT`, and independent validation supports the claim.
- **Go for ordinary platform USB playback:** the system USB audio route is stable for required formats, with accurate limitations reported.
- **Conditional go for native direct USB:** the exact target firmware and device pass the complete native transfer, coexistence, and recovery tests without root.
- **No-go for native direct USB on target:** required transfers cannot be submitted reliably or system-audio conflicts cannot be controlled. Do not polish a UI around a fictional driver.

## 9. Test report template
| Field | Result |
|---|---|
| Date / firmware build | Not tested |
| Phone / Android build | Not tested |
| USB VID/PID | Unknown |
| UAC revision | Unknown |
| Android mixer attributes returned | Not tested |
| BIT_PERFECT exposed by HAL | Unknown |
| Preferred-mixer request accepted | Not tested |
| Preferred format / actual route | Not tested |
| Native transport attempted | No |
| Format tested | Not tested |
| Duration / errors | Not tested |
| Verification method | None |
| Result | Not tested |
| Logs / evidence | None |