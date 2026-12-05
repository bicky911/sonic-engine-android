# Delivery Roadmap

The product targets a broad Android audience. Basic playback must not depend on one phone or USB DAC. Advanced output paths are modular, optional and evidence-gated.

## Phase 0 — product definition and research
- [x] Establish independent product intent and repository rules.
- [x] Draft functional requirements and feature tiers.
- [x] Draft modular audio architecture.
- [x] Define USB feasibility and verification plan.
- [x] Research public Android USB Host API transfer limits.
- [x] Research Android preferred mixer attributes and optional bit-perfect HAL support.
- [x] Research documented unrooted native USB file-descriptor hand-off and caveats.
- [x] Define Android USB capability probe and implementation plan.
- [x] Measure framework mixer capabilities on S25 Ultra with baseline USB headphone; only DEFAULT profiles were returned.
- [x] Implement read-only USB descriptor parsing and report formatting.
- [x] Implement USB Host enumeration, permission request and read-only descriptor access in Sonic Probe.
- [x] Receive UAC1 DAC descriptor dump and third-party direct-USB playback logs from S25 Ultra (VID 0x3654, PID 0x5678).
- [x] Implement UAC1 Type I format/rate and Feature Unit parsing with a real descriptor fixture.
- [x] Define hardware-independent audio output architecture and compatibility contract.
- [x] Identify USB Audio Device Class Release 4.0 as a newly published standards-review target (2026-12-01).
- [ ] Review full UAC4 specification, errata and adopters' agreement.
- [ ] Verify Sonic Probe's USB Host permission and descriptor flow physically.
- [ ] Reproduce direct-USB playback and recovery with Sonic's own engine.
- [ ] Resolve third-party “bit-perfect” versus “dithered” discrepancy.
- [ ] Repeat descriptor/framework comparison with additional DACs and Android devices.

## Phase 1 — output capability proof-of-concept
- [x] Build diagnostic Android app and CI workflow.
- [x] Enumerate Android output devices and report USB/audio capabilities.
- [x] Query API 34+ mixer profiles and test request/read-back/cleanup.
- [x] Implement USB descriptor parser, formatter and malformed-input tests.
- [x] Verify diagnostic tests and debug APK assembly in CI.
- [ ] Test USB permission and descriptor flow physically.
- [ ] Run active sample/transport validation.
- [x] Record third-party logs reporting libusb isochronous playback on S25 Ultra with one UAC1 DAC.
- [ ] Reproduce active streaming and packet/error accounting in Sonic.
- [ ] Record native USB go/no-go after Sonic's implementation passes.

## Phase 2 — core local playback
- [x] Add standalone user-facing player module.
- [x] Add local multi-file selection through Storage Access Framework.
- [x] Persist user-granted URI access and local library selections.
- [x] Add Media3 ExoPlayer playback service and MediaSession.
- [x] Add play/pause, previous/next, seek and queue controls.
- [x] Add first Compose library and Now Playing interface.
- [x] Add pure UAC1 packet planner and tests for reference 44.1/48 kHz PCM16/PCM24 sizing.
- [x] Pass GitHub Actions tests and debug APK assembly for both modules (PR #2 run #156).
- [x] Receive user-reported S25 Ultra smoke-test confirmation: FLAC via USB DAC, screen-off playback, controls, queue, stability and unplug/reconnect passed through Android-managed routing.
- [ ] Connect a packet planner to native transport only after the transfer lifecycle exists.
- [ ] Add automatic media indexing and real folder browser.
- [ ] Add metadata/tag and artwork extraction.
- [ ] Add queue editing, playlists, repeat/shuffle, resume and gapless playback.
- [ ] Test basic player across additional Android versions and OEMs.

**Exit:** reliable local playback and system controls on a documented device matrix.

## Phase 3 — output planning and PCM correctness
- [ ] Implement typed canonical PCM format/buffer contract.
- [ ] Implement backend lifecycle contract independent of UI and decoder.
- [ ] Add capability model with evidence provenance and confidence.
- [ ] Add output planner with explainable negotiated plans.
- [ ] Report source, decoder, DSP, backend and negotiated output separately.
- [ ] Identify route changes, decoder limitations and format conversions.
- [ ] Add bit-perfect eligibility invalidation for DSP, software volume, resampling and route changes.
- [ ] Add API 34+ mixer attribute query/request/observe/cleanup where supported.

**Exit:** accurate output decisions and signal-path reporting without inferring sample identity from format matching.

## Phase 4 — USB transport proof and expansion
- [ ] Create native USB transport spike behind backend contract.
- [ ] Prove Android permission/open-FD/native hand-off on target build.
- [ ] Implement UAC1 descriptor/profile normalization using fixtures, not device-specific production constants.
- [ ] Implement UAC1 controls, alternate-setting selection, sample-rate configuration, synchronous isochronous transfer and exact frame accounting.
- [ ] Implement bounded buffers, per-packet completion accounting, underrun/error metrics and cancellation.
- [ ] Handle hardware volume/mute and safe restoration where possible.
- [ ] Prove hot-unplug/reconnect, exact-once resource release and Android/system-audio hand-back.
- [ ] Test a second DAC and second Android OEM before broadening claims.
- [ ] Add UAC2 clock source/domain/selector/feedback support with dedicated fixtures and hardware.
- [ ] Review UAC3 and UAC4 independently before implementation/support claims.

**Exit:** direct USB is enabled only for validated combinations; Android-managed output remains available.

## Phase 5 — bit-perfect eligibility and verification
- [ ] Build reference PCM vectors and independently validate decoder output.
- [ ] Preserve integer PCM sample values/packing exactly where decoder permits.
- [ ] Implement demonstrable no-processing bypass.
- [ ] Separate HAL-reported behavior, software-path eligibility, USB transport verification and DAC-side verification.
- [ ] Trace third-party dither discrepancy; never inherit its bit-perfect label.
- [ ] Add automated tests that invalidate eligibility after every sample-changing operation.
- [ ] Publish only claims supported by evidence scope.

**Exit:** precise, auditable fidelity status, not a decorative badge.

## Phase 6 — complete player UX and audio controls
- [x] Establish first original dark Compose interface.
- [ ] Design/validate design system and consumer identity.
- [ ] Add library navigation for tracks, albums, artists, genres, folders and playlists.
- [ ] Add richer Now Playing, queue editing, search, sorting and settings.
- [ ] Add artwork, metadata policy and accessibility polish.
- [ ] Add responsive tablet/foldable layouts and localization.
- [ ] Add EQ, ReplayGain, balance, crossfeed, headroom and configurable resampling after core path is correct.
- [ ] Recalculate bit-perfect eligibility whenever processing or volume changes.

## Phase 7 — advanced formats and release hardening
- [ ] Evaluate CUE, native DSD, DoP and DSD-to-PCM independently.
- [ ] Review decoder licenses and native dependencies.
- [ ] Add network/UPnP only after security, privacy and interoperability review.
- [ ] Run performance, memory, battery, thermal and long-session tests.
- [ ] Test corrupt, truncated and unusual media files.
- [ ] Complete accessibility, localization, privacy and security reviews.
- [ ] Publish per-feature Android/OEM/DAC matrix and known limitations.
- [ ] Set up reproducible release builds and signing outside public repository.

**Current physical test boundary:** S25 Ultra FLAC-through-USB-DAC smoke test exercises Android-managed routing. It does not test Sonic's direct USB transport or establish bit-perfect sample identity. The pure UAC1 packet planner is not connected to USB I/O.
