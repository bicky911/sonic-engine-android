# Independent Android USB Audio Player

An original Android music player using USB Audio Player PRO (UAPP) as a functional benchmark, not as a source of code, branding, or assets.

**Status:** Android USB capability-probe implementation in progress. No music-player playback implementation or verified audio path is claimed yet.

## Product intent
Build a serious, local-first Android audio player with a high-quality USB audio path, transparent signal-path reporting, an original interface, and broad functionality comparable in ambition to UAPP.

The final consumer name and visual identity are undecided. This repository name is an engineering identifier only.

## Non-negotiable principles
- Independent implementation; no forks and no copied proprietary code, artwork, icons, or branding.
- No false bit-perfect claims. A mode label is not proof.
- No silent output-mode changes, resampling, format conversion, or DSP activation.
- Local playback must not require an account, cloud service, subscription, or API key.
- Optional integrations must respect provider APIs, terms, and licensing.
- Unsupported capabilities must be reported honestly.
- Audio correctness takes priority over cosmetic polish.

## Development order
1. Requirements, architecture, and technical decisions.
2. Android USB mixer capability probe on the target phone.
3. Conditional native direct-USB feasibility only if the official route is insufficient.
4. Local playback, library, metadata, queue, and media-session lifecycle.
5. Signal-path reporting, output negotiation, and DSP.
6. Full interface and advanced capabilities.
7. Compatibility, reliability, accessibility, and release hardening.

## Initial target
Samsung Galaxy S25 Ultra (SM-S938B), Android 16 / One UI 9. The connected USB-C audio device's chipset and descriptors are unknown; no maximum sample rate, UAC revision, or DSD capability is assumed. Samsung's support for the optional Android bit-perfect USB mixer behavior is also unverified.

## Documentation
- Product requirements: docs/PRODUCT_REQUIREMENTS.md
- Technical architecture: docs/TECHNICAL_ARCHITECTURE.md
- Android USB audio research: docs/ANDROID_USB_AUDIO_RESEARCH.md
- Capability probe design: docs/superpowers/specs/2026-12-05-android-usb-capability-probe-design.md
- Capability probe implementation plan: docs/superpowers/plans/2026-12-05-android-usb-capability-probe.md
- Probe app and build instructions: capability-probe/README.md
- USB validation: docs/USB_AUDIO_VALIDATION_PLAN.md
- Roadmap: docs/ROADMAP.md
- Decisions: docs/DECISIONS.md
- Agent instructions: AGENTS.md
- Iterative execution: RALPH_LOOP.md

## Current truth
This feature branch contains the first Sonic Probe Android diagnostic app under capability-probe/. It queries Android's output devices and mixer profiles, with request/read-back/cleanup controls and a shareable report. GitHub Actions run #51 passed Gradle unit tests and debug APK assembly on Android SDK 36 / JDK 17. The probe has not yet been run on the physical S25 Ultra. There is no music-player audio engine, verified direct USB transport, verified Samsung bit-perfect mode, or bit-perfect validation result.