# Technical Architecture

**Status:** Hardware-independent architecture contract. The current player uses Android-managed output; direct USB and bit-perfect paths remain separate, optional and evidence-gated.

## 1. Product-level rules

1. The product is not defined by one phone or DAC. The S25 Ultra and supplied UAC1 DAC are reference fixtures only. No model-specific rate, format, endpoint, interface number or VID/PID may become a product-wide assumption.
2. Discover, negotiate, verify, then expose. Capabilities come from OS routes, descriptors, backend behavior and measured tests—not marketing names or guessed compatibility lists.
3. Separate audio policy from transport. The player, PCM engine, output planner, Android framework backend and native USB transports have explicit boundaries.
4. No silent fidelity changes. Resampling, sample-format conversion, channel mapping, software volume, DSP and fallback are explicit operations visible in the signal path.
5. A fallback must be honest. It must not silently preserve a bit-perfect state after changing backend or signal path.
6. UAC revisions are versioned protocol profiles. A newly published revision is not automatically supported.

“Future-proof” means new formats, class revisions, clocks, USB speeds and output backends can be added without redesigning the playback core. It does not mean every future phone or DAC can be guaranteed to work.

## 2. Platform strategy

- Kotlin owns Android lifecycle, MediaSession, storage, permissions, route observation, capability discovery, output planning and user-facing state.
- Jetpack Compose owns presentation only; screens do not own audio devices, native handles, USB interfaces or streaming buffers.
- A platform-neutral playback core owns source timing, queue coordination, decoder output, PCM buffer contracts and processing state.
- Native C/C++ is isolated behind a narrow JNI boundary and introduced only for a demonstrated capability that supported Android APIs cannot provide adequately.
- Native dependencies are pinned, license-reviewed, security-reviewed and built reproducibly for every shipped ABI.
- Android API 26 remains the minimum for basic local playback. Advanced features have separate API/device requirements; minSdk is not a promise of every backend.

## 3. Audio engine layers

**Source resolver → demux/parser → decoder → canonical PCM buffers → optional DSP graph → output planner → backend session → physical output**

- **Source resolver:** user-granted local URIs, MediaStore, removable storage and later approved network sources. Resolves access without owning decoding.
- **Demux/parser:** identifies containers/streams, validates untrusted media input and exposes timestamps/codec configuration.
- **Decoder:** produces timestamped PCM frames and reports its actual output representation. Decoder selection is independent of output device.
- **Canonical PCM contract:** represents encoding, valid bits, container/subframe bits, endianness, rate, channel layout, frame count and timestamps. Preserve integer sample values when possible; do not force all material through floating point.
- **DSP graph:** optional nodes declare latency, format requirements and whether they change samples. A true bypass must bypass processing, not merely hide controls.
- **Output planner:** compares source/decoder output, processing requirements, active device and backend capabilities, and user policy. Produces an explainable plan or a specific failure reason.
- **Backend session:** owns resources for its active route and reports negotiated format, lifecycle, buffers, underruns, errors and route loss.
- **Diagnostics:** privacy-safe technical state only. Do not log audio payloads, full local paths, serial numbers or media metadata by default.

Every boundary defines ownership, thread/dispatcher, queue depth, backpressure, cancellation, clock domain, timestamp interpretation, error propagation and cleanup.

## 4. Output backend contract

Each backend provides conceptual operations:

1. **Discover/query:** report availability and capability evidence for the current route.
2. **Negotiate:** return exact selected format, clock policy, buffering policy and conversions.
3. **Open/start:** acquire route-specific resources after plan acceptance.
4. **Write/submit:** consume owned PCM frames with bounded buffering and explicit completion/error reporting.
5. **Observe:** expose route state, negotiated format, transfer statistics and device-control state.
6. **Stop/close:** cancel pending work, quiesce callbacks, restore state where possible, release resources exactly once and report cleanup outcome.

### A. Android shared/framework output

Baseline for speakers, wired routes, Bluetooth and Android-recognized USB. It remains useful when no advanced USB feature is available.

### B. Android preferred USB mixer attributes

On API 34+, query supported mixer attributes before requesting one. Use only configurations returned by the device/HAL. `BIT_PERFECT` is optional and vendor/HAL-dependent. Record separately: profile advertised, request accepted, preferred attributes read back, active route observed and sample-path verification.

A framework profile reported as `BIT_PERFECT` is framework evidence, not an independent measurement of samples at the physical DAC.

### C. Native direct USB

Optional backend for tested device/OS combinations. Android USB permission/open-file-descriptor hand-off with libusb is a candidate, not a compatibility guarantee. Account for host permissions, interface ownership, kernel/driver conflicts, SELinux, OS changes, power management, detach, app lifecycle and system-audio coexistence.

Android's public `UsbRequest` documents bulk and interrupt transfer support, not isochronous audio streaming. The native path must prove the required isochronous behavior on each declared target.

### D. Future backends

Future Android APIs, licensed vendor interfaces or other local transports may be added behind the same contract. They must not leak vendor assumptions into the decoder, PCM model or UI.

## 5. Capability and negotiation model

Capabilities are observed facts with provenance and confidence, not a single “DAC supported” boolean. Record as applicable:

- Android API level, build family and observed OEM audio behavior.
- Route type, connection identity and permission state; use session-scoped identity rather than a persistent USB address.
- USB speed, configuration, interfaces, alternate settings and complete raw descriptors.
- Audio class/subclass/protocol revision and descriptor parser revision.
- Format type, encoding, channels/layout, subframe size, valid resolution and advertised rates/ranges.
- Endpoint direction, transfer type, synchronization, usage, service interval and payload capacity.
- Clock sources/domains, selectors/multipliers and explicit/implicit feedback topology.
- Feature Unit controls and actual control-transfer support/read-back; descriptor bits alone do not prove controls work.
- Backend support, negotiated format, transfer completion/error counts, underruns, route changes and recovery outcome.
- Evidence source: Android API, descriptor, control response, runtime observation, fixture or physical test.

Distinguish **advertised**, **requested**, **accepted**, **observed active** and **independently tested**. Never infer a maximum rate or bit depth from one endpoint's maximum packet size.

### Format policy

- Model PCM encoding and container representation separately. Packed 24-bit and 24-valid-bits-in-32-bit are not interchangeable wire formats.
- Support integer PCM widths and floating-point representations only when decoder and backend support the exact representation.
- Preserve channel layout explicitly; do not assume stereo.
- Accept exact rates/ranges a device advertises and the backend proves it can sustain. Do not hard-code a global maximum rate.
- Treat native DSD, DoP and DSD-to-PCM as separate paths, not implied by PCM support.

## 6. USB Audio Class strategy

Keep a versioned protocol layer separate from the isochronous transfer engine:

- **UAC1:** first reference profile, including AudioControl/AudioStreaming descriptors, sampling-frequency controls, Feature Units and endpoint modes.
- **UAC2:** add clock-source/domain model, clock selection/frequency control, richer format/topology descriptors and feedback behavior after fixture-driven parser work and physical testing.
- **UAC3:** review its specification and real device topology; do not assume it is a descriptor-compatible UAC2 variant.
- **UAC4:** USB-IF published Audio Device Class Release 4.0 on 2026-12-01. Review full specification/errata; do not claim support until real devices are tested.

The transport model must accommodate synchronous, adaptive and asynchronous clocking, explicit/implicit feedback, service intervals and USB speeds. Do not assume every DAC uses a 1 ms full-speed schedule, no feedback endpoint or fixed interface/alternate-setting number.

Parser modules are version-specific and fixture-tested. The transfer scheduler consumes a normalized stream/clock plan; it does not parse class descriptors.

## 7. Clocking, buffering and transport correctness

- Separate source/media clock, PCM production clock, USB service clock and device sample clock.
- Represent clock domains and the mechanism that keeps them synchronized.
- Use exact rational arithmetic or an equivalent drift-safe model for packet scheduling; floating-point accumulation is not acceptable for long-term sample accounting.
- Asynchronous/feedback paths consume and validate feedback according to their profile. Synchronous/adaptive paths use their correct host/device clock relationship.
- Handle full-speed, high-speed and future intervals without assuming a universal cadence or interpreting `wMaxPacketSize` without speed/transaction context.
- Use bounded ring buffers and explicit watermarks. Detect underrun, overrun, late completion, malformed feedback, cancellation and clock drift separately.
- No unbounded queue growth and no blocking UI/lifecycle thread on USB I/O.
- Count completed packets and frames, not only successful API calls or bytes submitted.

## 8. Device controls and coexistence

Model software DSP/volume, Android system volume, UAC Feature Unit controls and vendor controls separately. Hardware volume downstream of the host PCM payload is not the same as software attenuation. Read current values where supported, verify accepted changes and restore prior state on stop/failure where safe.

Do not assume a descriptor-advertised control is operable. Direct USB may take exclusive interface control and interfere with Android audio, other apps, alarms, notifications or accessibility audio. This is release-blocking, not a minor edge case.

On disconnect, cancel submissions, quiesce callbacks, prevent use-after-free, release each interface once, close handles and re-enumerate only after Android reports a new device/session.

## 9. Bit-perfect semantics and UI states

“Bit-perfect” is an evidence claim, not an audio-quality preset:

- **Format matched:** source and output format fields match. Says nothing about sample identity.
- **Android HAL bit-perfect reported:** framework advertises and accepts a `BIT_PERFECT` profile. Framework evidence, not independent DAC verification.
- **Bit-perfect eligible:** software path preserves decoded PCM values; no sample-changing DSP, software attenuation, remixing, resampling or lossy conversion is active; channel mapping/packing are exact; backend supports unchanged frames.
- **USB transport verified:** independent tests confirm expected PCM frames/bytes at the tested transport boundary and validate completion/order. This does not prove the DAC's internal digital/analog behavior.
- **DAC-side digital verification:** only with independent digital capture/loopback or an instrumented device.
- **Not eligible / unknown:** show the reason or missing evidence.

DSP, ReplayGain, software volume, rate/bit-depth conversion, channel remapping or an unverified backend transition recomputes eligibility. Hardware-side volume is reported separately because it may change output level without changing USB PCM payload; device implementation still needs validation.

Never use one green badge to collapse API support, negotiated format, transport stability and sample identity.

## 10. Testing and compatibility policy

Compatibility is reported per feature and route:

- Basic Android-managed playback: test API 26+ behavior, decoders, lifecycle and routes; publish only versions/devices actually tested.
- Preferred mixer attributes: API 34+ and only when the target HAL reports a supported profile.
- Native USB: record exact Android OEM/build, USB host/OTG path, DAC, UAC revision, stream mode and reconnect behavior.
- Broad compatibility claims require multiple Android OEMs and DAC implementations, including different UAC revisions and clocking styles.
- UAC4 requires specification/errata review and device fixtures before support claims.
- Every supported mode needs parser fixtures, unit/integration tests, long-session tests, disconnect/reconnect tests and documented limitations.

See [AUDIO_OUTPUT_ARCHITECTURE.md](AUDIO_OUTPUT_ARCHITECTURE.md), [PRODUCT_REQUIREMENTS.md](PRODUCT_REQUIREMENTS.md) and [ANDROID_USB_AUDIO_RESEARCH.md](ANDROID_USB_AUDIO_RESEARCH.md).
