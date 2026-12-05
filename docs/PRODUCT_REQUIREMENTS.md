# Product Requirements

**Status:** Hardware-independent product baseline; implementation and cross-device validation are ongoing.

## 1. Product definition

Build an original, local-first Android music player for a broad range of Android phones, tablets and USB audio devices. UAPP is a functional benchmark only; implementation, visual identity and assets remain independent.

The objective is to preserve source audio samples whenever the device, OS, decoder and selected output backend permit it. Sonic must expose the best validated output path available without falsely promising every phone/DAC combination supports bit-perfect playback.

Basic local playback must work without a custom DAC, paid service, account, API key, cloud connection or network access.

## 2. Hardware independence and support policy

- The S25 Ultra and supplied UAC1 DAC are reference fixtures, not the product's hardware specification.
- Never hard-code VID/PID, interface number, alternate setting, endpoint address, sample-rate ceiling, packet interval or channel count as a product-wide assumption.
- Discover capabilities from Android APIs, raw descriptors, class-specific control requests and measured backend behavior. Record the evidence source.
- Compatibility is feature-specific: a phone may support basic playback and Android-managed USB but not direct USB or HAL-reported bit-perfect mode.
- Maintain a matrix by Android version/OEM, backend, DAC identity/class revision, formats, clocking, controls, sustained playback and recovery result.
- A new UAC revision is an architecture/parser extension point, not a promise of immediate support.

## 3. Target and constraints

- **Basic playback minimum:** Android 8.0 (API 26), subject to a tested-device matrix.
- **Preferred mixer attributes:** API 34+ where the OEM Audio HAL exposes profiles. BIT_PERFECT is optional and queried at runtime.
- **Native direct USB:** optional and limited to tested Android OEM/build + USB host + DAC combinations. API 26 does not imply native USB compatibility.
- **Primary platform:** Android phones/tablets across manufacturers; tablet and foldable layouts are included in UX planning.
- **Output categories:** built-in speakers, wired routes, Bluetooth, Android-recognized USB and conditional native USB.
- Introduce NDK/C++ only for demonstrated transport/processing needs; validate each ABI through CI and physical devices.
- Core local playback remains offline, without accounts/API credentials.
- Avoid paid runtime services and required subscriptions for core playback.
- Review licenses, maintenance, vulnerabilities and distribution obligations for all decoders, DSP and native dependencies.

## 4. Core user outcomes

1. Import and play local music from internal storage, removable storage and selected document providers.
2. Browse/manage a library without uploading files or metadata.
3. Understand source, decoder, processing, backend and negotiated output.
4. Play through common Android routes when advanced USB support is unavailable.
5. Select advanced USB only when the device/backend combination is discovered and validated.
6. Preserve decoded source PCM samples whenever the complete selected path permits it.
7. Understand when DSP, software volume, conversion, resampling or shared Android mixing changes samples.
8. Control playback with screen off and system media controls.
9. Use advanced controls without hiding whether they alter the sample stream.

## 5. Functional scope

### P0 — universal local playback foundation
- Android app shell and background playback service.
- Storage Access Framework access with persisted user-granted permissions.
- Local library model and playback queue.
- MediaSession, audio focus, notifications, foreground playback and lifecycle recovery.
- Android-managed output backend.
- Baseline decoder support and explicit unsupported-format errors.
- Source, decoder, processing and output state models.
- USB discovery and descriptor inspection through Sonic Probe.
- Capability model based on observed descriptors and verified behavior.

### P1 — complete local music player
- Tracks, albums, artists, album artists, genres, composers, playlists, favourites and recently played.
- Folder browser and optional MediaStore indexing.
- Metadata, artwork, search, sorting, duplicate handling and rescan.
- Queue editing, playlists, repeat, shuffle, resume, CUE handling and gapless playback.
- Lossless/lossy coverage from maintained, legally distributable decoders.
- Sleep timer and available lyrics.
- Tablet/foldable layouts and accessibility support.

### P2 — output transparency and capability negotiation
- Output-backend contract and planner independent of UI/decoder.
- Capability provenance: Android API, USB descriptor, control-transfer response, runtime observation or physical test.
- Source/decoder/processing/negotiated-output reporting.
- API 34+ mixer attribute query/request/read-back/cleanup where available.
- Route changes and backend failures reported accurately.
- No silent backend fallback that retains bit-perfect state.

### P3 — bit-perfect eligibility and evidence
- Preserve integer PCM sample values where decoder/backend permit.
- Explicit bypass for EQ, ReplayGain, balance, crossfeed, resampling and software volume.
- Recalculate eligibility on every format, volume, DSP or route change.
- Distinguish format matching, HAL-reported behavior, transport verification and DAC-side digital verification.
- Build PCM vectors, known-pattern tests, reference decoder comparisons and USB transport instrumentation.
- No bit-perfect label based solely on file type, displayed rate/bit depth, successful playback or subjective listening.

### P4 — modular USB audio support
- Versioned UAC parser/protocol layer separate from USB transfer engine.
- UAC1 native proof-of-concept against supplied reference device; no vendor assumptions in product code.
- UAC2 clock-domain/source/selector and feedback handling after fixture-driven implementation.
- UAC3/UAC4 support only after specification/errata and real device topologies are reviewed.
- Synchronous, adaptive and asynchronous clocking; explicit/implicit feedback and differing intervals are separate validated modes.
- Device controls, hardware volume/mute, safe restoration, hot-unplug, interface hand-back and system-audio coexistence.
- Direct USB remains optional; Android-managed output remains available.

### P5 — audio processing and advanced formats
- Graphic/parametric EQ, balance, preamp/headroom, crossfeed, ReplayGain and configurable sample-rate conversion.
- Optional convolution/headphone correction using licensed or user-provided profiles.
- Explicit DSP bypass and signal-path state.
- Native DSD, DoP and DSD-to-PCM as separate features; each requires complete decoder/transport/device validation.
- Additional formats after decoder/license and end-to-end path review.

### P6 — additional connectivity
- Network file access/server protocols after privacy/security review.
- UPnP/DLNA after protocol/interoperability testing.
- Android Auto, widgets and platform integrations as separately scoped features.
- External services only with legitimate APIs, authorization and agreements.

## 6. Output modes and reporting

Keep these states distinct:

1. **Android shared output:** standard Android path; not bit-perfect by default.
2. **Android HAL bit-perfect reported:** API exposes and accepts BIT_PERFECT mixer behavior; framework evidence, not independent DAC verification.
3. **Direct USB / processed:** native USB active, but processing/conversion changes PCM samples.
4. **Direct USB / bit-perfect eligible:** exact sample representation preserved in software; DSP/conversion bypassed and transport preconditions met.
5. **USB transport verified:** independent evidence validates exact frames/bytes and packet delivery for a tested configuration. Does not prove DAC internals.
6. **DAC-side digital verification:** only with suitable independent digital capture/loopback or instrumented device.
7. **Unavailable / failed / unknown:** explain why; do not silently relabel another path as equivalent.

Expose source/container/codec/rate/valid bits/channels, decoder output, active DSP/gain/software volume, hardware-control state, backend/route, negotiated format, clock/transport, conversion status and verification scope.

A matching format label is never proof that every sample reached the DAC unchanged.

## 7. UX principles

- Welcoming library and Now Playing workflow for non-technical users.
- Advanced output controls/diagnostics are discoverable without forcing jargon on everyone.
- Explain why a route/mode is unavailable and what changed after fallback.
- Show detailed signal path for users who want it.
- Original visual language, layouts, icons, typography and assets.
- Responsive layouts, accessibility labels, large-text support, dark/light themes and localization.
- Expensive DACs or a particular OEM/phone are not prerequisites for basic playback.

## 8. Non-functional requirements

- No glitches, deadlocks, memory leaks or unbounded buffers under supported playback.
- Robust USB detach/attach, focus loss, calls, route changes, process recreation and power changes.
- Bounded memory, CPU, thermal and battery use.
- Offline operation for core local playback.
- No undisclosed collection/transmission of user data.
- Useful diagnostics without private media or serial identifiers.
- Automated parser/planner/PCM/decoder/lifecycle tests; physical-device tests mandatory for transport claims.
- At least two Android OEMs and multiple DAC implementations before broad direct-USB claims.
- Publish per-feature known limitations; never extrapolate one reference test to all Android hardware.

## 9. Out of scope unless separately approved

- Copying UAPP source, branding, graphics or proprietary implementation.
- Circumventing DRM or extracting protected streaming audio.
- Guaranteeing all phones or DACs can operate bit-perfect.
- Claiming a UAC revision, codec, sample rate, bit depth or DSD mode without end-to-end evidence.
- Requiring cloud accounts or paid APIs for basic local playback.

## 10. Definition of done

A feature is done only when acceptance criteria are met, relevant tests pass, failure paths/limitations are documented, UI reflects actual engine state, compatibility is measured where applicable and unsupported claims are removed.
