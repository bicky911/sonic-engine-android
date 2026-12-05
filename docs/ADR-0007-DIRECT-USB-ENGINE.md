# ADR-0007 — Independent direct USB audio engine

- **Status:** Accepted for a bounded implementation POC; production use is not approved.
- **Date:** 2026-12-05
- **Scope:** Audio output architecture and the first independently implemented USB Audio Class transport.

## Context

Sonic's current runtime path is Media3 `DefaultAudioSink` backed by Android `AudioTrack`. A preferred USB device or a matching Android mixer profile does not give Sonic exclusive ownership of the DAC or establish that the PCM payload reaches the DAC unchanged.

The user reported that an independent direct-USB implementation plays cleanly on the same Galaxy S25 Ultra and USB audio hardware where the Sonic test build distorted. The independent player stopping when USB is unplugged is consistent with an exclusive USB route being closed; it is not evidence that Android speaker routing is broken. This is useful feasibility evidence, but it is not a test of Sonic's implementation and does not independently prove bit identity at the DAC.

The repository's `AGENTS.md` requires an original implementation and prohibits introducing other music-player projects as dependencies, templates, or product references. Therefore, Sonic will not vendor or depend on another player's application or audio module, even where that module has a separately permissive licence.

## Decision

Implement and maintain Sonic's own direct USB output backend, isolated from the Android-managed output backend.

1. **Android-managed backend remains separate.** Use Media3/Android audio output for phone speakers, Bluetooth, and ordinary Android-managed routes. Keep this path explicitly labelled platform-managed; do not describe it as direct USB or bit-perfect merely because USB is the selected route.
2. **Direct USB is a separate exclusive backend.** Obtain Android USB permission, open the selected device, inspect its actual descriptors, claim only the interfaces required for playback, negotiate a supported mode, and stream through a native isochronous transport. The implementation must not route the same stream through `AudioTrack` or silently fall back to Android output.
3. **Use upstream libusb as the candidate transport dependency, not another music player.** Prefer a maintained upstream release and the Android `UsbDeviceConnection` file-descriptor hand-off documented by libusb. Keep libusb as a separate shared library to respect its LGPL-2.1 terms. Include complete notices and the source/build materials required for any distributed build. Reconfirm the exact upstream release, Android compatibility, and licence obligations before packaging.
4. **Own the UAC implementation.** Sonic owns descriptor parsing, playback-mode negotiation, clock/rate control, packet scheduling, feedback handling, PCM packing, volume policy, diagnostics, and device lifecycle. These components must be independently designed and tested. Do not copy or vendor another player's driver module.
5. **No hidden conversion or fallback.** The first POC may support only explicitly enumerated PCM profiles. If a source format is unsupported, fail with a precise reason. Resampling, bit-depth conversion, DSP, or software volume must be explicit and must make the output ineligible for a bit-perfect claim.
6. **Disconnect is a hard route boundary.** On unplug or transport failure, stop the direct session, cancel outstanding transfers safely, release resources that remain valid, and report disconnection. Do not automatically continue the track through the phone speaker. The user may explicitly choose an Android-managed output after the direct session is closed.
7. **Bit-perfect language remains evidence-based.** Report direct USB ownership, negotiated format, and transport health separately. Distinguish eligibility from verification. A matching source/output rate or a successful stream is not by itself proof that every source sample reached the DAC unchanged.

## Implementation sequence

### POC 1 — Reference UAC1 playback

- Implement USB permission and connection ownership with deterministic cleanup.
- Parse the device's live raw descriptors; never hard-code a vendor/product ID or assume the reference DAC's interface numbers.
- Support the exact PCM formats, channel layouts, sample rates, and endpoint synchronization modes that the target device actually advertises.
- Implement bounded isochronous transfer queues, correct frames-per-packet scheduling, completion accounting, underrun/transfer-error counters, and stop/drain semantics.
- Add safe device-volume discovery and control. Never set an unbounded or unexpectedly high hardware volume on open.
- Verify hot-unplug, re-open, and hand-back to Android's USB audio driver.

### POC 2 — Broader device support

- Add UAC1 variants and UAC2 clock-source/selector negotiation and explicit feedback as separate, testable paths.
- Treat implicit feedback as unsupported until its topology and pacing are implemented and physically tested.
- Keep DSD, DoP, multichannel, and unusual format types unavailable until each complete path is independently implemented and validated.
- Add ABI support only when the build and hardware matrix can validate it; ARM64 is the initial target, not a universal compatibility claim.

## Required acceptance evidence

- Unit tests for malformed descriptors, alternate settings, rate/clock negotiation, endpoint packet bounds, packet scheduling, PCM packing, and lifecycle state transitions.
- Native tests for transfer cancellation, completion accounting, disconnect handling, and ring-buffer backpressure.
- A physical test on the target Galaxy S25 Ultra and the current USB device with sustained playback, multiple source rates/depths the DAC advertises, accurate runtime stats, repeated unplug/reconnect, and restoration of Android access.
- A second, materially different DAC and Android device before broad compatibility claims.
- A sample-path verification method independent of the UI's status labels before using **bit-perfect verified**.

A POC passing CI is not hardware validation. A successful physical playback test is not, by itself, full sample-identity verification.

## Consequences

- The player will have two intentionally different output engines and clear route selection.
- Direct USB playback may temporarily take the DAC away from Android and other apps. This is an explicit property of the mode, not a bug to hide.
- Native transport increases maintenance, compatibility, security, and licensing work. The POC must remain bounded and may be rejected if safe ownership, pacing, or hand-back cannot be demonstrated.
- Sonic retains an independent architecture and does not inherit another player's licence, implementation assumptions, or compatibility claims.

## Revisit conditions

Stop or redesign the direct backend if the target Android build does not reliably expose the USB file descriptor, if interface ownership cannot be safely restored, if transfer pacing cannot be validated, or if the implementation causes repeatable distortion, dropouts, or system instability.

## Media3 integration constraints

Source inspection of the Media3 sink used by this project found that its standard `DefaultAudioSink` path is not suitable as the direct-USB sample-preserving path:

- It applies a PCM startup volume ramp before writing output buffers.
- When float output is disabled, its integer PCM pipeline uses `ToInt16PcmAudioProcessor`, so high-resolution integer PCM can be reduced to 16-bit before reaching a custom `AudioOutputProvider`.
- Its sink-level volume is forwarded to `AudioOutput.setVolume()`. A direct backend must map this to device hardware volume when available, and must not silently apply sample gain if it intends to retain sample-preservation eligibility.

The existing `SamplePreservingPcmAudioSink` bypasses the standard sink's startup ramp and retains the configured PCM encoding at its output-provider boundary. It currently sits over an Android-managed output path and has not been validated with native USB transport. It is therefore a candidate adapter for a separate direct-USB mode, not a proven solution and not a replacement for the normal Android-managed path.

The first native boundary uses signed 32-bit left-justified interleaved PCM. `PcmToUsbInt32Packer` now provides a pure Kotlin, testable representation conversion for signed integer PCM (1–32 valid bits in 8/16/24/32-bit containers). It does not apply gain, resample, dither or clip, and rejects float, unsigned and planar PCM. This does not prove the decoder supplied the original file's full precision; the decoder output format must be recorded and compared with source metadata before any bit-perfect eligibility claim.
