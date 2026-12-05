# Delivery Roadmap

The project is being developed for a broad Android audience. Basic local playback must not depend on a particular Samsung phone or USB DAC. Advanced output paths are separate, evidence-gated capabilities.

## Phase 0 — product definition and research
- [x] Establish independent product intent and repository rules.
- [x] Draft functional requirements and feature tiers.
- [x] Draft modular audio architecture.
- [x] Define USB feasibility and verification plan.
- [x] Research public Android USB Host API transfer limits.
- [x] Research Android preferred mixer attributes and optional bit-perfect HAL support.
- [x] Research documented unrooted native USB file-descriptor hand-off and caveats.
- [x] Define the Android USB capability probe and implementation plan.
- [x] Measure framework mixer capabilities on the S25 Ultra with the baseline USB headphone; only DEFAULT profiles were returned.
- [x] Implement read-only USB descriptor parsing and report formatting.
- [x] Implement USB Host enumeration, explicit permission request, and read-only descriptor access in Sonic Probe.
- [x] Receive a real UAC1 DAC descriptor dump and third-party direct-USB playback logs from the S25 Ultra (VID 0x3654, PID 0x5678).
- [x] Implement UAC1 Type I format/rate and Feature Unit parsing with a regression fixture from the supplied raw descriptor.
- [ ] Verify Sonic Probe's own USB Host permission and descriptor flow physically.
- [ ] Reproduce direct-USB playback and disconnect/reconnect recovery with Sonic's own engine on this phone/DAC.
- [ ] Resolve the third-party "bit-perfect" versus "dithered" log discrepancy using sample-path tracing or independent sample comparison.
- [ ] Repeat descriptor and framework comparison with additional DACs and Android devices.

## Phase 1 — output capability proof-of-concept
- [x] Build the diagnostic Android app and CI workflow.
- [x] Enumerate Android output devices and report USB/audio capabilities.
- [x] Query API 34+ mixer profiles and test request/read-back/cleanup.
- [x] Implement USB descriptor parser, formatter, and malformed-input tests.
- [x] Verify unit tests and debug APK assembly in GitHub Actions run #96.
- [ ] Test the USB permission and descriptor flow physically.
- [ ] Run active sample/transport validation; document what can and cannot be verified.
- [x] Third-party logs demonstrate libusb isochronous playback on the S25 Ultra with one UAC1 DAC, including multi-minute sessions reported with zero underruns.
- [ ] Reproduce active streaming and packet/error accounting in Sonic's own implementation.
- [ ] Record a device-specific native USB go/no-go result after our implementation passes.

## Phase 2 — core local playback
- [x] Add a standalone user-facing Android player application module.
- [x] Add local multi-file selection through Android's Storage Access Framework.
- [x] Persist user-granted URI access and local library selections.
- [x] Add a Media3 ExoPlayer playback service and MediaSession.
- [x] Add first-pass play/pause, previous/next, seek, and selected-library queue controls.
- [x] Add the initial Compose library and Now Playing interface.
- [x] Add a pure UAC1 synchronous packet planner and unit tests for 44.1/48 kHz PCM16/PCM24 packet sizing.
- [ ] Connect the packet planner to a native transport only after the native transfer lifecycle is implemented.
- [ ] Build both Android modules and run unit tests in CI.
- [ ] Verify playback, notification controls, focus changes, and background lifecycle on physical devices.
- [ ] Add automatic media indexing and an actual folder browser.
- [ ] Add metadata/tag and artwork extraction.
- [ ] Add queue editing, playlists, repeat/shuffle, resume, and gapless playback.
- [ ] Test the initial player across multiple Android versions and OEMs.

**Exit:** reliable local playback and system controls on a documented device matrix.

## Phase 3 — output planning and signal-path correctness
- [ ] Add an explicit output capability and output-planning model.
- [ ] Report source format, decoder output, processing, backend, and negotiated output separately.
- [ ] Identify Android route changes and decoder/format limitations.
- [ ] Add an optional custom USB backend interface without coupling it to UI state.
- [ ] Establish a native isochronous-transfer feasibility result across more than one device.
- [ ] Only expose direct USB when transport behavior and recovery are verified.
- [ ] Add bit-perfect eligibility state and independent verification strategy.

**Exit:** the app describes the actual route and never overstates fidelity.

## Phase 4 — complete player UX
- [x] Establish the first original dark Compose interface.
- [ ] Design and validate a coherent design system and final consumer identity.
- [ ] Add library navigation for tracks, albums, artists, genres, folders, and playlists.
- [ ] Add richer Now Playing, queue editing, search, sorting, and settings.
- [ ] Add artwork, metadata editing policy, and accessibility polish.
- [ ] Add responsive tablet/foldable layouts and localization.
- [ ] Conduct usability tests with non-technical users.

## Phase 5 — audio controls and advanced formats
- [ ] Add DSP graph and verified bypass behavior.
- [ ] Add EQ, ReplayGain, balance, crossfeed, headroom, and configurable resampling.
- [ ] Recalculate bit-perfect eligibility when any processing control changes.
- [ ] Evaluate CUE, DSD/DoP, and additional formats individually.
- [ ] Review decoder licenses and native dependencies.
- [ ] Add network/UPnP features only after security, privacy, and interoperability reviews.

## Phase 6 — release hardening
- [ ] Run performance, memory, battery, thermal, and long-session tests.
- [ ] Test corrupt, truncated, and unusual media files.
- [ ] Complete accessibility, localization, privacy, and security reviews.
- [ ] Publish a compatibility matrix and known limitations.
- [ ] Set up reproducible release builds and signing outside the public repository.

**USB probe evidence:** GitHub Actions run #96 passed the original descriptor-parser unit tests and debug APK assembly on 2026-12-05. A separate third-party diagnostic has since supplied a real UAC1 DAC descriptor and logs of direct USB streaming on the S25 Ultra. Sonic's new UAC1 format/Feature Unit parser and real-device fixture still require CI verification; our own USB Host permission flow, direct transport, recovery, and sample-identity verification remain untested.

**Player foundation status:** the player module has been added on `feat/player-foundation`. Its first clean CI build is the immediate verification gate; no physical playback result is claimed.
