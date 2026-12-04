# USB Audio Feasibility and Validation Plan

**Status:** Not tested. This document defines evidence required; it does not report successful USB playback.

## 1. Target setup
- Phone: Samsung Galaxy S25 Ultra, SM-S938B.
- OS: Android 16 / One UI 9; confirm exact build at test time.
- Audio device: user's USB-C wired audio device; chipset/descriptors unknown.
- Host: Windows 11 25H2, Intel Core i5-10500, 16 GB RAM, Intel UHD 630.
- Connection: direct USB-C; record adapters, hubs, cable, and power arrangement.

## 2. Phase A — identify hardware
Capture VID/PID, strings where exposed, device class, configurations, AudioControl/AudioStreaming interfaces, alternate settings, terminal/clock entities, endpoint addresses/types, packet sizes, intervals, synchronization/usage type, supported rates/channels/subslot/bit resolution, app visibility, and permission behavior.

Do not publish serial numbers or unique identifiers in public logs.

## 3. Phase B — prove transport
Research current Android SDK/NDK and platform constraints. Establish whether an ordinary app can submit the isochronous transfers required by the target device.

Required proof:
- Device/interface claim succeeds.
- Correct alternate setting can be selected.
- Isochronous OUT transfer can be scheduled through a supported mechanism.
- Transfer completion/error status is observable.
- Sustained transfer does not underrun, overrun, or drift.
- Disconnect and permission revocation terminate cleanly.

Descriptor parsing or enumeration alone is not proof of audio transport.

## 4. Phase C — format and sample validation
Test only formats actually supported by descriptors and transport. Candidate fixtures, if supported: PCM 16/44.1, PCM 24/48, 24/96, 24/192; lossy MP3/AAC to validate honest source reporting; DSD only after separate feasibility decision.

For every run record fixture hash/properties, decoder output, DSP state, backend, negotiated USB format, duration/errors, independent verification method, and result.

## 5. Verification hierarchy
1. Software route evidence confirms backend and negotiated format only.
2. Transport integrity evidence validates continuity/error handling.
3. Digital output capture, where suitable, compares captured samples against expected output while accounting for capture limitations.
4. External hardware verification uses an appropriate analyzer or validated capture device.

A DAC display showing sample rate is not proof of sample identity. Listening tests cannot establish bit-perfect output.

## 6. Negative tests
Unsupported rate/bit depth/channels; permission denied; USB disconnect; screen off/idle; suspend/resume; focus loss/regain; buffer starvation; malformed media; DSP enabled while bit-perfect requested; software volume change; backend unavailable.

The app must fail clearly or disclose fallback. It must never silently label a changed path bit-perfect.

## 7. Go/no-go gate
**Go:** target Android build and hardware expose a technically viable, maintainable, legally usable direct USB transfer path, and sustained playback proof is reproducible.

**Conditional go:** direct USB works only on a subset of devices/formats; document capability-based support.

**No-go for custom direct USB on target:** required transfer mechanism is unavailable and no viable supported implementation exists. Do not polish a UI around a fictional driver. Reassess scope and distinguish Android audio from direct USB.

## 8. Test report template
| Field | Result |
|---|---|
| Date / build | Not tested |
| Phone / Android build | Not tested |
| USB VID/PID | Unknown |
| UAC revision | Unknown |
| Transport mechanism | Unknown |
| Format tested | Not tested |
| Negotiated output | Not tested |
| Duration / errors | Not tested |
| Verification method | None |
| Result | Not tested |
| Logs / evidence | None |