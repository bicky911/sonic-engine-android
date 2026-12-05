# Sonic Player

An original, local-first Android music player. USB Audio Player PRO (UAPP) is the functional benchmark only; this project has independent code, interface, architecture, and identity.

**Status:** The first player foundation has been implemented on `feat/player-foundation`. A clean CI build and physical playback validation are pending. The USB capability probe remains a separate diagnostic app.

## Product direction

Build a useful music player for ordinary Android users first, then add advanced audio capabilities without making the app depend on one phone, one DAC, paid services, or cloud accounts.

The initial compatibility target is Android 8.0 (API 26) and newer. The player uses Android's selected output route, so phone speakers, wired headsets, Bluetooth devices, and USB DACs can be used through the system audio path. More advanced USB output modes are developed as an optional backend, not a requirement for basic playback.

The final public name and visual identity can still change. "Sonic Player" is the working app label.

## Current player foundation

The Android project is under `capability-probe/`:

- `:player` — the user-facing music player.
- `:app` — Sonic Probe, a separate USB/audio capability diagnostic.

The first player build includes:

- Local multi-file import using Android's system document picker.
- Persisted access to user-selected audio files; no broad storage permission.
- A local file list stored on-device.
- Play, pause, previous, next, seek, and a queue made from the selected library.
- Background playback through a Media3 `MediaSessionService`, including system media controls.
- Media3 ExoPlayer using Android's available platform decoders; separately bundled software codec extensions are deferred.
- Android-managed output routing.

## Audio integrity rules

- No network, account, subscription, API key, analytics, or cloud requirement for local playback.
- No false bit-perfect labels. Matching displayed rates or accepted settings is not sample verification.
- No silent output-mode changes or hidden processing claims.
- Direct USB, bit-perfect verification, DSD, DSP, and other advanced features are introduced only with implementation and test evidence.
- Unsupported formats and device capabilities must be reported honestly.
- Core playback and UI remain independent of the future native USB transport.

## Engineering priorities

1. Make local playback reliable across a broad range of Android devices.
2. Improve library management, metadata, artwork, playlists, folder browsing, and playback recovery.
3. Build a testable output-planning and signal-path reporting layer.
4. Develop direct USB transport as an optional backend and validate it across multiple UAC devices and Android vendors.
5. Add DSP and advanced formats only after decoder licensing and output-path feasibility reviews.
6. Harden accessibility, localization, privacy, performance, and release packaging.

## Documentation

- Product requirements: [docs/PRODUCT_REQUIREMENTS.md](docs/PRODUCT_REQUIREMENTS.md)
- Technical architecture: [docs/TECHNICAL_ARCHITECTURE.md](docs/TECHNICAL_ARCHITECTURE.md)
- Player foundation: [docs/PLAYER_FOUNDATION.md](docs/PLAYER_FOUNDATION.md)
- Android USB audio research: [docs/ANDROID_USB_AUDIO_RESEARCH.md](docs/ANDROID_USB_AUDIO_RESEARCH.md)
- Roadmap: [docs/ROADMAP.md](docs/ROADMAP.md)
- Decisions: [docs/DECISIONS.md](docs/DECISIONS.md)
- Native USB foundation: [docs/ADR-0008-LIBUSB-DEPENDENCY.md](docs/ADR-0008-LIBUSB-DEPENDENCY.md)
- Probe app and build instructions: [capability-probe/README.md](capability-probe/README.md)
- Agent instructions: [AGENTS.md](AGENTS.md)

## Current limitations

This is an early foundation, not a release candidate. It does not yet include automatic MediaStore indexing, folder-tree browsing, full tag/cover-art extraction, editable playlists, gapless playback validation, DSP, ReplayGain, DSD, a custom direct-USB engine, or independent bit-perfect verification. Format support depends on the included decoder and the Android platform's available decoders. Hardware routing and long-session behavior still require physical-device testing.

## CI toolchain note

The CI workflow compiles against the stable Android 16 / API 36 SDK. Compose dependencies are pinned to the published stable 2026.06.00 BOM (Compose 1.11) and Activity Compose 1.13.0 for API 36 builds; Compose 1.12 requires API 37. The app retains a minimum Android version of API 26; runtime compatibility on newer Android versions, including API 37, still needs physical-device testing.
