# Product Requirements

**Status:** Working product baseline; implementation and compatibility validation are ongoing.

## 1. Product definition

Create an original, local-first Android music player whose functional ambition and playback workflows are benchmarked against UAPP. Basic playback must work without a custom DAC, paid service, cloud account, or network connection. Advanced output paths must be optional and evidence-gated.

The final consumer name and visual identity can evolve independently of the technical repository name.

## 2. Target and constraints

- Initial Android compatibility target: Android 8.0 (API 26) and newer, subject to a published tested-device matrix.
- Primary platform: Android phones and tablets across OEMs; the Samsung Galaxy S25 Ultra is an early reference device, not the exclusive target.
- Output categories: built-in speakers, wired audio, Bluetooth, and Android-recognized USB audio through the active Android route; direct USB will be an optional advanced backend only after validation.
- Initial native ABI, if native transport becomes necessary: arm64-v8a. Add other ABIs only after build and device validation.
- Local playback must work offline without account/API credentials.
- Development host: Windows 11, Intel Core i5-10500, 16 GB RAM, no discrete GPU.
- Avoid paid runtime services and required subscriptions for core functionality.
- Third-party services, codecs, DSP engines, and commercial formats require license/API feasibility review.

## 3. Core user outcomes

1. Import and play local music from internal storage, external storage, and user-selected document providers.
2. Browse and manage a personal music library without uploading files or metadata.
3. Understand how a track is decoded and delivered to the selected output.
4. Use Android-managed audio output across device speakers, wired headsets, Bluetooth, and recognized USB audio devices.
5. Use direct USB audio where OS, device, and transport genuinely support it.
6. Preserve original digital samples when a verified bit-perfect mode is available and all processing is bypassed.
7. Understand when DSP, conversion, resampling, or Android's shared audio path changes the signal.
8. Control playback with screen off and through system media controls.
9. Configure sound processing without misrepresenting the signal path.

## 4. Functional scope

### P0 — universal local playback foundation

- Android app shell and background playback service.
- Storage Access Framework file and folder access with persisted user-granted permissions.
- Local library model and playback queue.
- MediaSession, audio focus, notification controls, foreground playback, disconnect recovery.
- Android audio compatibility backend.
- Baseline decoder support and explicit unsupported-format errors.
- USB device discovery and descriptor inspection through the separate Sonic Probe diagnostic.
- Capability model based on observed descriptors and verified behavior.

### P1 — complete local music player

- Library: tracks, albums, artists, album artists, genres, composers, playlists, favourites, recently played.
- Folder browser with persisted user-granted access and optional MediaStore indexing.
- Metadata, artwork, search, sorting, duplicate handling, and rescan.
- Queue management, editable playlists, CUE handling, gapless playback, repeat, shuffle, and resume.
- Supported lossless and lossy formats based on legally distributable decoder libraries.
- Separate source, decoder, processing, and output format reporting.
- Sleep timer and available lyrics.

### P2 — output transparency and USB audio

- Output planner separating Android framework output from any native direct USB route.
- Exact output rate/encoding/channel reporting only when observed from supported APIs.
- Direct USB transport proof-of-concept and explicit device/Android support matrix.
- Clock, format, endpoint and transfer handling where the UAC device exposes sufficient descriptors.
- No exclusive interface takeover until system-audio coexistence and recovery are verified.

### P3 — audio controls and processing

- 10-band and 31-band graphic EQ, subject to validation.
- Parametric EQ.
- Balance, preamp/headroom, crossfeed, ReplayGain, and configurable sample-rate conversion.
- Optional convolution or headphone correction using appropriately licensed or user-provided profiles.
- Hardware/software volume where supported.
- Explicit DSP bypass and signal-path state.
- Recalculate bit-perfect eligibility whenever processing or volume changes.

### P4 — advanced formats and connectivity

- Native DSD, DoP, or DSD-to-PCM only where the complete path supports it.
- Additional formats after decoder/license review.
- Network file access and server protocols after security/reliability review.
- UPnP/DLNA features after protocol and interoperability testing.
- Android Auto and widgets.
- External services only with legitimate APIs, authorization, and agreements.

## 5. Output modes

1. **Android audio output:** standard Android audio framework/shared path. This is the baseline and must not be called bit-perfect without independent verification.
2. **Direct USB / processed:** direct USB active but DSP, volume processing, or conversion modifies samples.
3. **Direct USB / bit-perfect eligible:** direct transport active, samples preserved, DSP and conversion bypassed, volume behavior understood, and preconditions evidenced. Say "verified bit-perfect" only with appropriate independent verification.
4. **Unavailable / failed:** explain failure; do not silently switch modes.

## 6. Signal-path transparency

Expose separately:
- Source file/container, codec, sample rate, bit depth, channels, encoding where known.
- Decoder output format.
- Active DSP and gain/volume processing.
- Selected output backend and Android route.
- Negotiated output sample format/rate/channels.
- USB device identity and capabilities where available.
- Resampling/conversion status.
- Verification level and evidence.

A displayed format match alone is not proof that every sample reached the DAC unchanged.

## 7. UX principles

- A clear, welcoming library and Now Playing workflow for non-technical users.
- Fast access to queue, folders, search, audio controls, and settings without hiding important state.
- Detailed signal-path information for users who want it, without forcing technical jargon on everyone.
- Original visual language, layouts, icons, typography, and assets.
- Responsive layouts, accessibility labels, large-text support, and dark/light themes.
- Device/OEM-aware behavior without hard-coded assumptions about one phone.

## 8. Non-functional requirements

- No glitches, deadlocks, or resource leaks under supported playback.
- Robust USB disconnect/reconnect, focus loss, calls, route changes, and process recreation.
- Bounded memory and battery use across the supported Android range.
- No network requirement for local playback.
- No undisclosed collection or transmission of user data.
- Reproducible diagnostics without private media.
- Automated logic/integration tests; physical device tests mandatory for transport claims.
- Test on more than one Android OEM before release claims of broad compatibility.

## 9. Out of scope unless separately approved

- Copying UAPP source, branding, graphics, or proprietary implementation.
- Circumventing DRM or extracting protected streaming audio.
- Claiming codec, service, USB mode, sample rate, or DSD support without evidence.
- Requiring cloud account or paid API for basic local playback.

## 10. Definition of done

A feature is done only when acceptance criteria are met, relevant tests pass, failure paths and limitations are documented, UI reflects actual engine state, compatibility is measured where applicable, and unsupported claims are removed.
