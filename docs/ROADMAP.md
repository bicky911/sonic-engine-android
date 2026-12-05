# Delivery Roadmap

This roadmap is staged by technical risk. Later phases are not promised until earlier acceptance gates pass.

## Phase 0 — product definition and research
- [x] Establish independent product intent and repository rules.
- [x] Draft functional requirements and feature tiers.
- [x] Draft modular audio architecture.
- [x] Define USB feasibility and verification plan.
- [x] Research public Android USB Host API transfer limits.
- [x] Research official Android USB preferred mixer attributes and optional bit-perfect HAL support.
- [x] Research documented unrooted native USB file-descriptor hand-off and its caveats.
- [x] Define the Android USB capability probe scope and implementation plan.
- [x] Verify Android framework mixer capabilities on the S25 Ultra with the connected baseline USB headphone; result: only DEFAULT profiles were returned, no BIT_PERFECT profile.
- [x] Implement a read-only USB descriptor parser and report formatter with malformed/truncated input tests.
- [x] Implement USB Host enumeration, per-device temporary permission request, and open/read/close descriptor access in Sonic Probe.
- [ ] Run the new USB permission and descriptor scan on the physical S25 Ultra with the baseline headphone.
- [ ] Repeat descriptor and framework comparison with the new DAC when available.
- [ ] Record target device/firmware and accessory evidence after physical validation.

**Exit:** target hardware identified, Android platform capabilities measured, critical unknowns explicit.

## Phase 1 — output capability proof-of-concept

**Implementation design and task plan:** docs/superpowers/specs/2026-12-05-android-usb-capability-probe-design.md and docs/superpowers/plans/2026-12-05-android-usb-capability-probe.md.
- [x] Create the minimal Android project, Gradle wrapper, and CI workflow.
- [x] Implement Android output enumeration, USB classification, and capability reporting.
- [x] Implement API 34+ mixer-profile query and display.
- [x] Implement explicit preferred-profile request/read-back/cleanup controls (hardware behavior still unverified).
- [x] Implement live screen, hot-plug refresh, and manual refresh controls (device behavior untested).
- [x] Implement Share report using Android Sharesheet.
- [x] Determine whether the framework exposes `BIT_PERFECT` for the baseline headphone in the supplied report; none was returned.
- [ ] Run active sample/transport validation; record the limits of available verification.
- [ ] Only if necessary, run a separately bounded native isochronous transport experiment.
- [ ] Record evidence and platform/native go-no-go decisions.
- [x] Run the framework-probe build and unit tests in GitHub Actions (run #51, success; debug APK produced).
- [x] Run parser and descriptor-report tests in GitHub Actions (runs #67 and #72, success).
- [x] Run the USB Host integration build and unit tests in GitHub Actions (run #96, success; APK artifact produced).
- [ ] Install the run #96 APK and exercise the USB permission prompt and descriptor read on the physical S25 Ultra.

**Exit:** repeatable proof of the supported output route(s), or a documented limitation/no-go.

## Phase 2 — core local playback
- [ ] Android playback service and MediaSession.
- [ ] Storage access and local source resolver.
- [ ] Metadata and artwork extraction.
- [ ] Decoder integration after license review.
- [ ] Queue, seek, repeat, shuffle, playlists, and resume.
- [ ] Android audio compatibility backend.
- [ ] Automated unit and integration tests.

**Exit:** reliable local playback using an explicitly identified backend.

## Phase 3 — signal-path correctness and DSP
- [ ] Explicit output planner and capability model.
- [ ] Accurate source/decoder/DSP/output diagnostics.
- [ ] DSP graph and bypass verification.
- [ ] EQ, ReplayGain, balance, crossfeed, headroom, and resampling.
- [ ] Bit-perfect eligibility state machine and independent verification evidence.

**Exit:** UI never overstates fidelity; DSP and conversion states are testable.

## Phase 4 — full product UX
- [ ] Original visual identity and design system.
- [ ] Library, folders, albums, artists, genres, playlists, and search.
- [ ] Now Playing, queue, volume/audio controls, and settings.
- [ ] Responsive layouts, accessibility, and themes.
- [ ] Usability testing on S25 Ultra.

**Exit:** coherent player workflow backed by real engine state.

## Phase 5 — advanced formats and integrations
- [ ] CUE and gapless edge cases.
- [ ] Additional codecs/formats after license and test review.
- [ ] DSD path feasibility and implementation if supported.
- [ ] Network file sources and UPnP/DLNA.
- [ ] Widgets and Android Auto.
- [ ] Optional services only with provider authorization.

**Exit:** each feature has a compatibility matrix, test evidence, and legal review.

## Phase 6 — release hardening
- [ ] Performance, battery, thermal, and long-session tests.
- [ ] Parser/decoder malformed-file testing.
- [ ] Accessibility and localization review.
- [ ] Privacy and security review.
- [ ] Release signing and reproducible build documentation.
- [ ] Public compatibility matrix and known limitations.

**Exit:** release candidate meets documented criteria; no unsupported audio claims.

**Capability probe CI evidence:** The original framework probe passed run #51; the parser/formatter checkpoints passed runs #67 and #72; the full USB Host integration, including the mutable USB permission PendingIntent tests, passed run #96 on 2026-12-05. The USB Host flow still requires a physical-device run. No active stream or bit-perfect sample verification has been performed.
