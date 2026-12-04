# Product Requirements

**Status:** Draft baseline, pending validation.

## 1. Product definition
Create an original, local-first Android audio player whose functional ambition and playback workflows are benchmarked against UAPP. Establish trustworthy direct USB behavior before claiming high-resolution or bit-perfect playback.

The final consumer name and visual identity are intentionally undecided. The repository name is an engineering identifier only.

## 2. Target and constraints
- Initial device: Samsung Galaxy S25 Ultra (SM-S938B), Android 16 / One UI 9.
- Initial audio hardware: user's USB-C wired audio device; exact descriptors and chipset unknown.
- Primary platform: Android; initial ABI should include arm64-v8a.
- Local playback must work offline without account/API credentials.
- Development host: Windows 11, Intel Core i5-10500, 16 GB RAM, no discrete GPU.
- Avoid paid runtime services and required subscriptions for core functionality.
- Third-party services, codecs, DSP engines, and commercial formats require license/API feasibility review.

## 3. Core user outcomes
1. Browse and play local music from internal storage and user-selected folders.
2. Understand exactly how a track is decoded and delivered to the output device.
3. Use direct USB audio where OS, device, and transport genuinely support it.
4. Preserve original digital samples when a verified bit-perfect mode is available and all processing is bypassed.
5. Understand when DSP, conversion, resampling, or Android's shared audio path changes the signal.
6. Control playback with screen off and through media controls.
7. Configure sound processing without misrepresenting the signal path.

## 4. Functional scope

### P0 — feasibility and trustworthy playback foundation
- Android app shell and playback service.
- USB device discovery and descriptor inspection.
- Capability model based on observed descriptors and verified behavior.
- USB transport proof-of-concept and explicit support matrix.
- MediaStore and Storage Access Framework local file access.
- Decoder/output format negotiation.
- Playback, pause, seek, queue, and track transitions.
- MediaSession, audio focus, notification controls, foreground playback, disconnect recovery.
- Signal-path diagnostics and honest capability labels.

### P1 — complete local music player
- Library: tracks, albums, artists, album artists, genres, composers, playlists, favourites, recently played.
- Folder browser with persisted user-granted access.
- Metadata, artwork, search, sorting, and rescan.
- Queue management, playlists, CUE handling, gapless playback, repeat, shuffle, and resume.
- Supported lossless and lossy formats based on legally distributable decoder libraries.
- Separate source, decoder, processing, and output format reporting.
- Sleep timer and available lyrics.

### P2 — audio controls and processing
- 10-band and 31-band graphic EQ, subject to validation.
- Parametric EQ.
- Balance, preamp/headroom, crossfeed, ReplayGain, and configurable sample-rate conversion.
- Optional convolution or headphone correction using appropriately licensed or user-provided profiles.
- Hardware/software volume where supported.
- Explicit DSP bypass and signal-path state.
- Recalculate bit-perfect eligibility whenever processing or volume changes.

### P3 — advanced formats and connectivity
- Native DSD, DoP, or DSD-to-PCM only where the complete path supports it.
- Additional formats after decoder/license review.
- Network file access and server protocols after security/reliability review.
- UPnP/DLNA features after protocol and interoperability testing.
- Android Auto and widgets.
- External services only with legitimate APIs, authorization, and agreements.

## 5. Output modes
1. **Direct USB / bit-perfect eligible:** direct transport active, samples preserved, DSP and conversion bypassed, volume behavior understood, and preconditions evidenced. Say "verified bit-perfect" only with appropriate verification.
2. **Direct USB / processed:** direct USB active but DSP, volume processing, or conversion modifies samples.
3. **Android audio output:** standard Android audio framework/shared path; do not label bit-perfect without independent verification.
4. **Unavailable / failed:** explain failure; do not silently switch modes.

## 6. Signal-path transparency
Expose separately:
- Source file/container, codec, sample rate, bit depth, channels, encoding where known.
- Decoder output format.
- Active DSP and gain/volume processing.
- Selected output backend.
- Negotiated output sample format/rate/channels.
- USB device identity and capabilities where available.
- Resampling/conversion status.
- Verification level and evidence.

A displayed format match alone is not proof that every sample reached the DAC unchanged.

## 7. UX principles
- Dense, information-rich interface with compact navigation and persistent mini-player.
- Library, folder, queue, search, volume/audio-control, and settings destinations.
- Detailed Now Playing with artwork, metadata, transport, queue access, and signal-path status.
- Fast access to audio controls without hiding important state.
- Original visual language, layouts, icons, typography, and assets.
- Responsive layout, accessibility labels, large-text support, and dark/light themes.

## 8. Non-functional requirements
- No glitches, deadlocks, or resource leaks under supported playback.
- Robust USB disconnect/reconnect, focus loss, calls, route changes, and process recreation.
- Bounded memory and battery use.
- No network requirement for local playback.
- No undisclosed collection or transmission of user data.
- Reproducible diagnostics without private media.
- Automated logic/integration tests; physical USB tests mandatory for transport claims.

## 9. Out of scope unless separately approved
- Copying UAPP source, branding, graphics, or proprietary implementation.
- Circumventing DRM or extracting protected streaming audio.
- Claiming codec, service, USB mode, sample rate, or DSD support without evidence.
- Requiring cloud account or paid API for basic local playback.

## 10. Definition of done
A feature is done only when acceptance criteria are met, relevant tests pass, device tests are recorded where required, failure paths and limitations are documented, UI reflects actual engine state, and unsupported claims are removed.