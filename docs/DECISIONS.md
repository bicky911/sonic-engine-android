# Architecture Decision Log

Record consequential choices with context, options, evidence, decision, consequences and revisit conditions.

## ADR-0001 — Independent implementation
- **Status:** Accepted
- **Decision:** Build a new Android application. UAPP is a functional benchmark only. Do not fork/copy proprietary code, branding or assets.
- **Reason:** The product must have an authentic, independent implementation and identity.
- **Consequences:** Architecture, UX, code, assets and brand are original. Functional parity is earned feature by feature.

## ADR-0002 — Audio correctness before UI polish
- **Status:** Accepted
- **Decision:** Validate output-path feasibility on target hardware before extensive interface implementation.
- **Reason:** A polished UI cannot compensate for a nonexistent or unreliable audio backend.
- **Consequences:** Early milestones prioritize capability discovery, descriptor inspection, output negotiation and sustained hardware validation.

## ADR-0003 — Kotlin application with a conditional native boundary
- **Status:** Proposed
- **Decision:** Use Kotlin for Android integration. Add native C/C++ only behind a narrow boundary when a verified requirement cannot be met adequately through supported Android APIs.
- **Reason:** Android lifecycle, USB permission and official audio APIs belong in the platform layer; direct isochronous transport may require NDK code.
- **Evidence required:** Target-device capability probe and a minimal native transport spike.
- **Revisit when:** Android APIs or a maintained implementation provide a simpler, sufficiently capable route.

## ADR-0004 — Explicit output modes and fidelity states
- **Status:** Accepted
- **Decision:** Separate Android shared output, preferred mixer behavior, native direct USB, format matching, bit-perfect eligibility, transport verification and DAC-side digital verification.
- **Reason:** These are distinct technical claims and must not be collapsed into one toggle or badge.
- **Consequences:** UI/logs expose actual route and processing state; unsupported/unknown states remain explicit.

## ADR-0005 — Test Android preferred mixer attributes before custom USB takeover
- **Status:** Accepted as investigation order; target support unverified
- **Decision:** Query Android preferred mixer attributes for connected USB devices before taking over USB interfaces. Native direct USB is a separate conditional path, not the default.
- **Evidence:** Android API 34 added preferred mixer attribute APIs. `BIT_PERFECT` behavior is optional and depends on the vendor Audio HAL.
- **Consequences:** Query capabilities at runtime, request only returned profiles, observe/clear app-owned preferences and never equate API acceptance with independent DAC sample verification.
- **Revisit when:** Device/firmware capabilities change or the official route is inadequate.

## ADR-0006 — Native direct USB POC justified by reference-device evidence
- **Status:** Conditional / bounded POC approved; production implementation not approved
- **Decision:** Build a narrow native UAC1 synchronous isochronous playback POC against the supplied S25 Ultra + VID 0x3654 / PID 0x5678 DAC profile. Keep Android-managed playback as the broad-compatibility route and fallback.
- **Evidence:** Android's public UsbRequest API lists bulk and interrupt transfers, not isochronous transfers. libusb documents Android permission/open-file-descriptor hand-off but warns continued compatibility is not guaranteed. User-supplied third-party logs report sustained libusb streaming on this exact phone/DAC, but do not validate Sonic's transport or sample identity.
- **Consequences:** First test only the reference UAC1 profile; implement exact scheduling, transfer completion accounting, control handling, recovery and system-audio hand-back. Resolve the third-party “bit-perfect” versus “dithered” discrepancy.
- **Revisit when:** Sonic's POC passes on the reference combination and then on another Android OEM and materially different DAC.

## ADR-0007 — Hardware-independent, capability-driven audio architecture
- **Status:** Accepted
- **Context:** The project began with one inexpensive USB headphone and one Samsung reference phone. Treating those limits as product targets would block other users and DACs. Android OEMs, Audio HALs, USB host stacks and DAC implementations differ, so universal bit-perfect guarantees would be inaccurate.
- **Decision:** Design around a typed PCM contract, backend lifecycle contract, capability/evidence model and separate output planner. Android shared output remains the baseline; Android preferred mixer attributes and native direct USB are optional backends. UAC parsing is versioned and separate from transfer scheduling. Do not hard-code one DAC's endpoints, interface numbers, rates, channels, packet interval or maximum format. Keep future standards extensible and review each revision independently.
- **Evidence:** User-reported FLAC/USB-DAC playback passes through Android-managed routing. One supplied fixture establishes one UAC1 synchronous PCM16/24 profile. Android preferred mixer behavior is optional by HAL; libusb Android hand-off has documented caveats. USB-IF published Audio Device Class Release 4.0 on 2026-12-01.
- **Consequences:** Update architecture, requirements, compatibility contract and roadmap before further hardware-specific code. Do not claim UAC2/3/4 or high-rate PCM until parser, backend and physical tests exist. Broad direct-USB claims require multiple OEMs and DACs. Bit-perfect reporting is scoped to evidence and never inferred from a matching format label.
- **Revisit when:** New Android output APIs, UAC revisions, real devices or verified transport results materially change backend options.
