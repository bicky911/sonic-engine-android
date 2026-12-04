# Architecture Decision Log

Record consequential decisions with context, options, evidence, decision, consequences, and revisit conditions.

## ADR-0001 — Independent implementation
- **Status:** Accepted
- **Decision:** Build a new Android application in this repository. UAPP is the sole functional benchmark. Do not fork or copy proprietary code, branding, or assets.
- **Reason:** The product must have an authentic, independent implementation and identity.
- **Consequences:** Architecture, UX, code, assets, and brand are original. Functional parity is earned feature by feature.

## ADR-0002 — Audio correctness before UI polish
- **Status:** Accepted
- **Decision:** Validate direct USB transport feasibility on the target phone before extensive interface implementation.
- **Reason:** Direct USB output is a foundational technical risk. A polished UI cannot compensate for a nonexistent or unreliable transport.
- **Consequences:** Early milestones prioritize discovery, descriptor inspection, transfer feasibility, and sustained hardware validation.

## ADR-0003 — Kotlin application with native audio boundary
- **Status:** Proposed
- **Decision:** Use Kotlin for Android app/platform integration and evaluate native C++ for performance-critical audio/USB components behind a narrow interface.
- **Reason:** Android lifecycle and UI are naturally handled in Kotlin; low-level transport and DSP may require native code.
- **Evidence required:** Transport API feasibility study and minimal build/test spike.
- **Revisit when:** Android APIs or a maintained implementation provide a simpler, sufficiently capable route.

## ADR-0004 — Explicit output modes and fidelity states
- **Status:** Accepted
- **Decision:** Separate direct USB routing, processed direct USB, Android audio output, bit-perfect eligibility, and bit-perfect verification.
- **Reason:** These are distinct technical claims and must not be collapsed into one toggle or badge.
- **Consequences:** UI and logs expose actual route and processing state; unsupported states remain unavailable or unknown.