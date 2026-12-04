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
- [ ] Inspect target USB audio device descriptors.
- [ ] Verify actual Samsung Audio HAL mixer capabilities on the S25 Ultra.
- [ ] Record target device/firmware evidence.

**Exit:** target hardware identified, Android platform capabilities measured, critical unknowns explicit.

## Phase 1 — output capability proof-of-concept

**Implementation design and task plan:** docs/superpowers/specs/2026-12-05-android-usb-capability-probe-design.md and docs/superpowers/plans/2026-12-05-android-usb-capability-probe.md.
- [x] Create the minimal Android project, Gradle wrapper, and CI workflow (build still unverified).
- [x] Implement Android output enumeration, USB classification, and capability reporting.
- [x] Implement API 34+ mixer-profile query and display.
- [x] Implement explicit preferred-profile request/read-back/cleanup controls (hardware behavior still unverified).
- [x] Implement live screen, hot-plug refresh, and manual refresh controls (device behavior untested).
- [x] Implement Share report using Android Sharesheet.
- [ ] Determine whether the Audio HAL exposes `BIT_PERFECT` on the S25 Ultra.
- [ ] Run sample/transport validation; record the limits of available verification.
- [ ] Only if necessary, run a separately bounded native isochronous transport experiment.
- [ ] Record evidence and platform/native go-no-go decisions.
- [x] Run the build and unit tests in GitHub Actions (run #51, success; debug APK produced).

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

**Capability probe CI evidence:** GitHub Actions run #51 completed successfully on 2026-12-05. Android SDK 36 / JDK 17 build, unit tests, debug APK assembly and artifact upload passed. Physical S25 Ultra behavior remains unverified.
