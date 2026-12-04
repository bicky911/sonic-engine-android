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

## ADR-0006 — Native direct USB is a research-only fallback until proven
- **Status:** Conditional / not approved for product implementation
- **Decision:** Investigate native isochronous transfers only if required after the official route is tested. Do not assume a native USB file-descriptor hand-off guarantees working audio streaming.
- **Evidence:** Android's public `UsbRequest` API lists bulk and interrupt transfers, not isochronous transfers. libusb documents an unrooted Android file-descriptor hand-off, but states the approach is not guaranteed across future Android versions. Native isochronous transfer operation, timing, device coexistence, and recovery remain untested on this S25 Ultra.
- **Consequences:** A bounded target-device POC is mandatory before choosing or implementing this backend. Direct USB may interfere with other apps' audio, alarms, notifications, and ringtones.
- **Revisit when:** A reproducible POC proves reliable isochronous output and acceptable system-audio coexistence on the target build.