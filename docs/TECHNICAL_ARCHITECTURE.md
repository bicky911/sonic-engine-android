# Technical Architecture

**Status:** Proposed architecture; USB transport remains a research and feasibility gate.

## 1. Platform strategy
- Kotlin for Android application, lifecycle, MediaSession, storage, and platform integration.
- Jetpack Compose for presentation, subject to accessibility and performance checks.
- Native C++ evaluated for performance-critical audio/DSP/transport behind a narrow JNI boundary where justified.
- Gradle, Android Gradle Plugin, Kotlin, Android SDK; NDK/CMake only for native modules.
- Initial native ABI: arm64-v8a.

Do not introduce native code by default. The transport feasibility investigation determines the required native boundary.

## 2. Modules
- **App:** navigation, screens, settings, theme, accessibility, UI state. UI observes engine state and does not own audio resources.
- **Playback service:** foreground service, MediaSession, audio focus, wake lock, notifications, media buttons, lifecycle recovery.
- **Library/source:** MediaStore, Storage Access Framework grants, file resolver, metadata/artwork, playlists, CUE parsing, later network adapters.
- **Decode:** codec/container detection, decoder selection, PCM frame output, format metadata, error reporting. Review every decoder's license, maintenance, ABI, and security.
- **Playback coordinator:** queue, transitions, seek, gapless orchestration, buffering, cancellation, synchronization.
- **DSP graph:** optional EQ, ReplayGain, balance, crossfeed, convolution, gain/headroom, and sample-rate conversion. Bypass must be demonstrable.
- **Output planner:** select route only after comparing requested format, decoder output, device capabilities, and backend capabilities. Produce explainable decisions/failures.
- **USB backend:** enumeration, permission lifecycle, descriptors, interfaces/alternate settings, endpoints, clock capability model, transfers, buffers, disconnect recovery.
- **Android audio backend:** compatibility output using supported Android APIs, reporting negotiated format and known conversion limitations.
- **Diagnostics:** privacy-safe logs, signal path, negotiated formats, underruns, route changes, and verification level.

## 3. Pipeline
Source resolver → parser → decoder → PCM frame queue → optional DSP → output planner → selected backend → audio device.

Every boundary defines sample representation/endianness, rate, channel layout, valid bit depth, buffer ownership, threading, backpressure, underrun behavior, cancellation, and disconnect semantics. Conversions must be explicit and visible.

## 4. USB transport research gate
Android USB Host API limitations around isochronous transfers are a critical question because USB Audio uses isochronous data endpoints. Android platform USB audio support and a custom direct USB transport are distinct paths; neither is assumed equivalent to UAPP's driver.

Establish:
1. Whether target device and interfaces are exposed to an ordinary app.
2. Exact descriptors: VID/PID, configurations, interfaces, alternate settings, endpoint addresses/types, packet sizes, intervals, synchronization/usage attributes, and class-specific descriptors.
3. UAC revision and supported rates/formats/channels.
4. Whether required isochronous transfer mechanism is available on this Android build.
5. Whether a maintained, legally usable native implementation can support the transfer model.
6. Whether clocks/feedback can be handled reliably.
7. Whether sustained playback, suspend/resume, and disconnect recovery work.

If the app sandbox/API cannot support required transport, record the blocker. Do not invent a driver.

## 5. USB Audio Class concerns
Research UAC1 and UAC2 separately. Device behavior can include asynchronous, synchronous, or adaptive synchronization; explicit/implicit feedback; clock sources/selectors; alternate settings; and high-speed packet scheduling.

Do not hardcode one device's descriptors as universal behavior. Do not assume all UAC2 devices expose identical controls. Do not infer maximum PCM rate or native DSD from marketing.

## 6. Bit-perfect eligibility
Eligibility is a conjunction, not a toggle. It requires evidence that:
- Source is represented/decoded without lossy transformation.
- Decoder output preserves intended sample values.
- No DSP, ReplayGain, EQ, crossfeed, mixing, or sample-rate conversion modifies samples.
- Software volume does not alter samples; hardware volume behavior is understood.
- Output format negotiation matches intended stream representation.
- Transport does not drop, duplicate, reorder, or alter samples.
- Verification method is appropriate to the claim.

Terminology:
- "Direct USB active" describes route selection.
- "Format matched" describes negotiated format agreement.
- "Bit-perfect eligible" describes known preconditions.
- "Bit-perfect verified" requires independent evidence for the full signal path.

Never conflate these states.

## 7. DSD strategy
Treat native DSD, DoP, and DSD-to-PCM as separate paths. Determine decoder licensing, USB packet representation, DAC support, and device support independently. Do not advertise native DSD until the complete chain is proven.

## 8. Security and privacy
Request USB permission only when needed and explain why. Persist only required user-granted storage access. Validate file and metadata inputs. Keep network services opt-in and secure. Do not upload audio, filenames, metadata, or diagnostics by default. Keep signing keys and credentials out of Git.

## 9. Architecture decisions
Record consequential choices in docs/DECISIONS.md with context, alternatives, evidence, decision, consequences, and revisit conditions. Unknowns remain open questions, not assumptions.