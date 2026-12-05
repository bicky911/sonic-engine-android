# Architecture Decision Log

Record consequential choices with context, options, evidence, decision, consequences, and revisit conditions.

## ADR-0001 — Independent implementation
- **Status:** Accepted
- **Decision:** Build a new Android application in this repository. UAPP is the sole functional benchmark. Do not fork or copy proprietary code, branding, or assets.
- **Reason:** The product must have an authentic, independent implementation and identity.
- **Consequences:** Architecture, UX, code, assets, and brand are original. Functional parity is earned feature by feature.

## ADR-0002 — Audio correctness before UI polish
- **Status:** Accepted
- **Decision:** Validate output-path feasibility on the target phone and hardware before extensive interface implementation.
- **Reason:** The output path is a foundational technical risk. A polished UI cannot compensate for a nonexistent or unreliable audio backend.
- **Consequences:** Early milestones prioritize capability discovery, descriptor inspection, output negotiation, and sustained hardware validation.

## ADR-0003 — Kotlin application with a conditional native boundary
- **Status:** Proposed
- **Decision:** Use Kotlin for Android app/platform integration. Add native C++ only if a verified requirement cannot be met adequately through supported Android APIs.
- **Reason:** Android lifecycle, USB permission, and official audio APIs belong in the platform layer; a direct native transport may require NDK code.
- **Evidence required:** Target-device capability probe and, only if necessary, a minimal native transport spike.
- **Revisit when:** Android APIs or a maintained implementation provide a simpler, sufficiently capable route.

## ADR-0004 — Explicit output modes and fidelity states
- **Status:** Accepted
- **Decision:** Separate Android USB audio, optional preferred mixer behavior, native direct USB, format matching, bit-perfect eligibility, and bit-perfect verification.
- **Reason:** These are distinct technical claims and must not be collapsed into one toggle or badge.
- **Consequences:** UI and logs expose actual route and processing state; unsupported states remain unavailable or unknown.

## ADR-0005 — Test Android preferred mixer attributes before custom USB takeover
- **Status:** Accepted as investigation order; target support unverified
- **Decision:** The first output capability probe will query Android's preferred mixer attributes for the connected USB device. Native direct USB is a separate conditional path, not the default.
- **Evidence:** Android 14/API 34 added public preferred mixer attribute APIs. The `BIT_PERFECT` behavior is optional and depends on vendor Audio HAL support. Google recommends this framework route over direct USB access because direct access can cause security and system-audio coexistence problems.
- **Consequences:** The S25 Ultra must be queried at runtime; Android 16 alone does not prove Samsung enabled bit-perfect mode. Never show bit-perfect as available unless the HAL reports the behavior.
- **Revisit when:** The target phone's actual capabilities are recorded, or the official route is demonstrably inadequate for a required feature.

## ADR-0006 — Native direct USB POC justified by reference-device evidence
- **Status:** Conditional / bounded POC approved; production implementation not yet approved
- **Decision:** Build a narrow native UAC1 synchronous isochronous playback POC against the supplied S25 Ultra + VID 0x3654 / PID 0x5678 DAC profile. Keep Android-managed playback as the universal default and fallback. Do not generalize this one-device result to all Android products.
- **Evidence:** Android's public `UsbRequest` API lists bulk and interrupt transfers, not isochronous transfers. libusb documents the Android-granted file-descriptor hand-off but warns it is not guaranteed across Android versions. The user supplied third-party logs from the exact target phone/DAC reporting successful interface claims, 1,000 packets/second streaming, multi-minute sessions with zero underruns/USB errors, and normal hot-unplug reporting. The descriptor identifies UAC1 Type I stereo PCM16/PCM24 playback at 44.1/48 kHz through synchronous isochronous OUT endpoint 0x03. This is useful reference evidence, not a test of Sonic's implementation.
- **Consequences:** Implement only the reference UAC1 mode first: interface 1 alt settings 1/2, advertised rate control, exact packet sizing/pacing, per-packet completion accounting, hardware-volume state handling, unplug/reconnect recovery, and Android driver/system-audio hand-back. Resolve the third-party "bit-perfect" versus "dithered" log discrepancy; do not inherit its bit-perfect claim. Direct USB may interfere with other apps' audio, alarms, notifications, and ringtones.
- **Revisit when:** Sonic's own native POC passes on this S25 Ultra/DAC, then passes on a second Android device and a different DAC before any broad compatibility claim.

## ADR-0007 — Independent direct USB audio engine
- **Status:** Accepted for a bounded implementation POC; production use is not approved.
- **Decision:** Build Sonic's own direct USB backend, separate from the Android-managed Media3/AudioTrack backend. Use upstream libusb only as a low-level candidate dependency; do not vendor another music player's application or audio module.
- **Reason:** Sonic's Android-managed route does not provide exclusive USB ownership. The user has reported clean playback from an independent direct-USB implementation on the same phone and USB hardware where Sonic distorted. This establishes feasibility, not Sonic correctness or end-to-end bit identity.
- **Consequences:** Direct mode owns the selected USB interfaces, negotiates only descriptor-advertised PCM modes, streams through an independent native isochronous path, and stops on disconnect without silent speaker fallback. Android-managed routing remains available as a separate explicit mode. UAC1 is the first bounded POC; UAC2/feedback variants and other formats require separate validation. Bit-perfect eligibility and verification remain distinct claims.
- **Evidence and constraints:** `AGENTS.md` requires an original implementation and disallows other music-player projects as dependencies. Android documents exclusive `claimInterface` ownership; libusb documents the Android file-descriptor approach but notes platform limitations. The implementation plan and acceptance gates are in [ADR-0007](ADR-0007-DIRECT-USB-ENGINE.md).
- **Revisit when:** The POC is tested on the target phone and device, a second DAC and Android device, and a reliable sample-path verification method is available.

## ADR-0008 — Pin upstream libusb as a native transport dependency
- **Status:** Accepted for build integration only; runtime USB transport remains unimplemented.
- **Decision:** Pin official upstream libusb v1.0.30 at `87a55632db62c9bdc58cd31d3ccfa673f1bb017f`, build only its documented Android/Linux sources as a separate `libusb-1.0.so`, and target arm64-v8a first.
- **Reason:** The independent direct-USB backend needs native isochronous-transfer support. libusb documents an Android UsbManager permission/file-descriptor integration path, but explicitly does not guarantee future Android compatibility.
- **Consequences:** CI checks out the pinned submodule, installs the pinned NDK/CMake, and packages libusb as a separate shared library. Source, COPYING and LGPL notices are retained. This milestone does not implement USB permission, device access, UAC, isochronous transfers, or playback.
- **Revisit when:** The target S25 Ultra proves the Android file-descriptor hand-off and a separate native POC demonstrates stable interface claiming, transfers and cleanup.
