# Delivery Roadmap

This roadmap is staged by technical risk. Later phases are not promised until earlier acceptance gates pass.

## Phase 0 — product definition and research
- [x] Establish independent product intent and repository rules.
- [x] Draft functional requirements and feature tiers.
- [x] Draft modular audio architecture.
- [x] Define USB feasibility and verification plan.
- [ ] Verify current Android USB/audio API constraints against official documentation.
- [ ] Inspect target USB audio device descriptors.
- [ ] Record initial architecture decisions and evidence.

**Exit:** requirements/constraints reviewed, target hardware identified, critical unknowns explicit.

## Phase 1 — USB transport proof-of-concept
- [ ] Create minimal Android project and build configuration.
- [ ] Implement USB discovery and safe descriptor dump.
- [ ] Determine feasible isochronous transfer mechanism on target Android.
- [ ] Implement smallest legal, maintainable transport experiment if feasible.
- [ ] Test sustained output, clocking/feedback, disconnect, and recovery.
- [ ] Record evidence and go/no-go decision.

**Exit:** repeatable hardware proof on target phone, or documented no-go/limited-support decision.

## Phase 2 — core local playback
- [ ] Android playback service and MediaSession.
- [ ] Storage access and local source resolver.
- [ ] Metadata and artwork extraction.
- [ ] Decoder integration after license review.
- [ ] Queue, seek, repeat, shuffle, playlists, and resume.
- [ ] Android audio compatibility backend.
- [ ] Automated unit and integration tests.

**Exit:** reliable local playback using explicitly identified backend.

## Phase 3 — signal-path correctness and DSP
- [ ] Explicit output planner and capability model.
- [ ] Accurate source/decoder/DSP/output diagnostics.
- [ ] DSP graph and bypass verification.
- [ ] EQ, ReplayGain, balance, crossfeed, headroom, and resampling.
- [ ] Bit-perfect eligibility state machine and verification evidence.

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

**Exit:** each feature has compatibility matrix, test evidence, and legal review.

## Phase 6 — release hardening
- [ ] Performance, battery, thermal, and long-session tests.
- [ ] Parser/decoder malformed-file testing.
- [ ] Accessibility and localization review.
- [ ] Privacy and security review.
- [ ] Release signing and reproducible build documentation.
- [ ] Public compatibility matrix and known limitations.

**Exit:** release candidate meets documented criteria; no unsupported audio claims.