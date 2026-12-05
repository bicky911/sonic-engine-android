# Audio Output Architecture and Compatibility Contract

**Status:** Proposed architecture contract. This defines how Sonic scales from the current Android-managed player to a multi-backend audio engine. It does not claim planned backends or formats are implemented.

## 1. Product promise

Sonic is intended for many Android phones and USB DACs—not one phone, dongle, UAC revision or maximum sample rate.

The promise is **best validated output for the actual device combination**, without silent processing or false fidelity claims. When an advanced route is unavailable, Sonic remains a local music player through Android-managed audio.

No architecture can guarantee every OEM exposes the same host permissions, kernel behavior, USB driver ownership, Audio HAL features or DAC capabilities. Future-proofing means extensible design plus a published compatibility matrix, not universal hardware guarantees.

## 2. Non-negotiable rules

- Discover device capabilities dynamically. Do not encode the reference DAC VID/PID, endpoint 0x03, interface 1, 1 ms interval, stereo topology, 44.1/48 kHz rates or PCM16/24 as global assumptions.
- Tag every capability with evidence source/confidence: Android API, class descriptor, control request, runtime observation, fixture or physical test.
- Keep decoding, PCM representation, DSP, planning and physical transport independent.
- No implicit conversion, resampling, channel remapping or software attenuation on a bit-perfect-eligible path.
- Backend failure is visible. Explicit fallback resets all route/fidelity states.
- Add class revisions, formats and clock models as modular protocol profiles.
- Publication of a standards document does not prove device adoption.

## 3. Output backend portfolio

| Backend | Purpose | Availability rule | Fidelity statement |
|---|---|---|---|
| Android shared audio | Default route for speakers, wired, Bluetooth and Android-recognized USB | Use active route and decoder/format support | Do not claim bit-perfect by default |
| Android preferred USB mixer | Request supported USB mixer format/behavior | API 34+; query profiles at runtime; BIT_PERFECT only when HAL reports it | HAL-reported behavior is distinct from independent verification |
| Native direct USB | Optional direct USB Audio Class streaming | Only on tested Android build/USB host/DAC/profile | Eligible only if the full software/transport path preserves exact PCM frames |
| Future platform/vendor backend | Later Android APIs or licensed vendor interfaces | Separate implementation and compatibility gate | Must satisfy the same PCM/verification contract |

### Android framework route

Android AudioManager preferred mixer attribute APIs were added in API 34. Query supported attributes for the connected USB output, choose only returned configurations, request one, read it back, observe the active route and clear app-owned preferences during cleanup.

MIXER_BEHAVIOR_BIT_PERFECT describes a framework mixer behavior in which mixing is not performed and data is passed as-is down to the HAL. This is useful evidence, but does not independently instrument the DAC's internal digital path. OEM Audio HAL support is optional.

### Native direct USB route

Android's public UsbRequest API supports bulk and interrupt endpoint transfers; it is not the isochronous transport required by common USB Audio streaming devices. The candidate native route is an Android-permission/open-device hand-off into a native USB library such as libusb. It is not guaranteed across Android versions/vendors.

Direct access can conflict with Android's USB audio driver or system audio, affecting alarms, notifications, calls or accessibility audio. Prove interface ownership, transfer scheduling, controls, disconnect safety, restoration and coexistence before exposing it as supported.

## 4. Engine boundary and canonical PCM contract

**File/source → demux/parser → decoder → timestamped PCM frames → optional DSP graph → output planner → backend session → output device**

Each PCM buffer carries:
- Encoding (for example signed integer PCM or floating point).
- Valid sample bits and storage/container/subframe bits separately.
- Endianness and byte packing.
- Sample rate.
- Channel count and explicit channel layout/mask.
- Frame count, timestamps and discontinuity information.
- Buffer ownership/lifetime and producer/consumer contract.

Do not force every decoder output through float. A lossless integer path must preserve decoded integer samples and exact packing when the backend supports them. Float conversion is visible and makes bit-perfect ineligible unless exact equivalence is independently proven.

DSP nodes declare whether they alter samples, change format/rate/channel layout, add latency or require lookahead. Bypass must bypass the operation itself. Software volume, normalization, ReplayGain, EQ, convolution, crossfeed and resampling change samples.

## 5. Backend lifecycle contract

1. **Discover:** inspect route and return capability facts with provenance.
2. **Plan:** negotiate full format and clock/transport strategy before exclusive resource acquisition.
3. **Open:** request permission and acquire only necessary resources.
4. **Configure:** set device clock/rate and endpoint/interface state using the protocol profile; read back where possible.
5. **Start:** initialize bounded buffers and callbacks before submitting data.
6. **Stream:** report completed frames/packets, underruns, late/missed packets, clock drift, cancellation and errors.
7. **Stop:** stop submissions and quiesce callbacks before releasing memory/handles.
8. **Restore/close:** restore controls/system state where possible, release interfaces exactly once and close descriptors.
9. **Recover:** treat unplug, app suspension, permission revocation, process death and reattachment as separate transitions.

The UI observes a state machine; it does not own transport resources. Async callback ownership must prevent use-after-free and duplicate release.

## 6. USB protocol layers and standards strategy

Separate:
- **Descriptor parsers:** interpret class descriptors by revision and produce a normalized device graph.
- **UAC protocol profiles:** class-specific controls, clock selection, feature controls and format negotiation for one revision/profile.
- **USB transfer engine:** control/isochronous transport, scheduling, buffer ownership, completion and cancellation independently of descriptor parsing.

| Revision | Engineering treatment | Initial support policy |
|---|---|---|
| UAC1 | Reference implementation and fixture baseline | First direct-USB proof-of-concept |
| UAC2 | Separate clock-source/domain, selector, format and feedback implementation | Add after UAC1 POC and UAC2 fixture/hardware validation |
| UAC3 | Review specification and real device topology; do not assume UAC2 equivalence | No claim until a real device path is tested |
| UAC4 | USB-IF release dated 2026-12-01; review full specification, errata and adopters' agreement | Extension point only; no support claim until reviewed/tested |

USB-IF source: [USB Audio Devices Release 4.0 and Adopters Agreement](https://www.usb.org/document-library/usb-audio-devices-release-40-and-adopters-agreement).

The normalized model must represent synchronous, adaptive and asynchronous clocking; explicit/implicit feedback; endpoint direction/type/usage; service intervals; USB speed and packet capacity. The scheduler must not assume 1 ms service, no feedback or full-speed packet rules.

Clock domains and their relation to the host/source timeline must be explicit. Asynchronous/feedback paths require proper feedback interpretation and drift control. Synchronous/adaptive paths require their corresponding clock relationship. Details belong in revision-specific profiles.

### Formats and rates

- Packed PCM24 and PCM24 stored in a 32-bit subframe are different representations.
- Support signed integer 16/24/32-bit and floating-point PCM only when descriptors, decoder and backend agree exactly.
- Support mono, stereo and multichannel where the full chain supports the channel map.
- Discover rates/ranges from descriptors and runtime APIs. Do not impose a product-wide sample-rate ceiling or promise arbitrary rates.
- Model native DSD, DoP and DSD-to-PCM separately from PCM.

## 7. Device controls and coexistence

Separate software DSP/software volume, Android system volume, UAC Feature Unit controls and vendor-specific DAC controls.

For hardware volume, preserve/read the prior value where supported, verify accepted changes and restore it on exit/failure when safe. Hardware-side volume may leave USB payload samples unchanged while changing DAC output level; report that distinction and do not assume all devices implement controls identically.

Direct USB must pass tests for other-app audio, calls, alarms, notifications, accessibility services, reattachment and Android USB audio driver hand-back. If exclusive transport cannot coexist acceptably, disclose that limitation and provide Android-managed output.

## 8. Fidelity states and proof boundaries

- **Format matched:** requested and negotiated fields match. No claim about sample values.
- **HAL bit-perfect reported:** Android exposes and accepts BIT_PERFECT for active USB output. No independent claim about DAC internals.
- **Bit-perfect eligible:** decoded sample values, channel order and packing remain unchanged through software; DSP/software attenuation are bypassed; no resampling/non-exact conversion is required; backend supports exact output.
- **USB transport verified:** independent test data establishes expected sample frames/bytes and order at the tested host-to-device transport boundary, with completion accounting. It does not prove DAC internals.
- **DAC-side digital verified:** reserved for digital loopback/capture or instrumented DAC that independently verifies samples beyond host transport.
- **Unknown/not eligible:** show missing evidence or known transformation.

Listening tests, matching sample-rate labels, no underruns, FLAC filenames or third-party “bit-perfect” labels do not prove sample identity. Specify the scope of every verification claim.

## 9. Compatibility matrix

Publish one row per tested combination:

| Field | Required content |
|---|---|
| Phone | Manufacturer/model family; no identifying serial |
| Android | Version, API level and tested build family |
| Backend | Android shared, preferred mixer or native direct USB |
| USB host | OTG/host behavior, permission and connection path |
| DAC | Public model or anonymized VID:PID |
| UAC profile | Revision, playback interface/alternate and clock mode |
| Formats | Exact PCM encoding, valid/container bits, channels and tested rates |
| Controls | Clock/rate, volume, mute and read-back behavior |
| Stability | Duration, packet/frame counts, underruns/errors, CPU/thermal observations |
| Recovery | Unplug/replug, app stop, route hand-back and system audio |
| Fidelity | Eligible / HAL-reported / transport-verified / DAC-side verified |

One passing row does not establish support for another phone, firmware, DAC revision, port, cable or UAC profile.

## 10. Acceptance gates

### Gate A — architecture foundation
- Canonical PCM/backend contracts reviewed.
- Capability evidence and fidelity states implemented as typed models.
- No UI/decoder dependency on a specific transport.
- Tests cover format identity, conversions, eligibility invalidation and planning.

### Gate B — Android output correctness
- Basic routes work across supported Android versions.
- API 34+ mixer attributes are queried, requested, observed and cleared correctly.
- Shared-route fallback is explicit and clears stale fidelity state.
- Source, decoder and output formats are shown independently.

### Gate C — native USB reference proof
- UAC1 reference profile parsed/negotiated without hard-coded production constants.
- Control requests, alternate setting, clock/rate and exact packet scheduling verified.
- Per-packet completion/frame accounting remains correct in a long session.
- Disconnect, cancellation, cleanup and system-audio hand-back pass on the reference device.

### Gate D — multi-device USB proof
- Test another DAC with a materially different UAC profile and a second Android OEM.
- Add UAC2 clock/feedback behavior before claiming UAC2 compatibility.
- Gate native direct support by exact tested combinations.

### Gate E — sample-identity evidence
- Reference PCM vectors and independent decoder comparisons pass.
- No processing/conversion is active in eligible path.
- Transport-boundary verification records exact bytes/frames and packet completion.
- Claims beyond transport boundary require independent digital capture.

### Gate F — release readiness
- Publish feature-specific Android/OEM/DAC matrix and known limitations.
- Complete lifecycle, thermal, battery, security, privacy, accessibility and license reviews.
- Retain Android output for devices without advanced support.

## 11. Current baseline (2026-12-05)

- User-reported S25 Ultra smoke test passed for local FLAC through a USB DAC using Android-managed output, including screen-off playback, controls, queue navigation and basic unplug/reconnect. This is not a direct-USB or bit-perfect test.
- One supplied UAC1 DAC fixture advertises stereo PCM16/PCM24 at 44.1/48 kHz with synchronous isochronous OUT. Third-party logs report direct libusb streaming on the same phone/DAC; Sonic's transport is not implemented.
- The pure Kotlin UAC1 packet planner is a tested planning helper only; it performs no USB I/O and is not connected to playback.
- Supplied third-party logs contain a “bit-perfect” versus “dithered” inconsistency. It remains unresolved.
- USB-IF published Audio Device Class Release 4.0 on 2026-12-01. UAC4 is a review target; support is not claimed.

## 12. Reference sources

- [Android AudioManager API](https://developer.android.com/reference/android/media/AudioManager)
- [Android AudioMixerAttributes API](https://developer.android.com/reference/android/media/AudioMixerAttributes)
- [Android USB Host overview](https://developer.android.com/develop/connectivity/usb/host)
- [Android UsbRequest API](https://developer.android.com/reference/android/hardware/usb/UsbRequest)
- [libusb Android documentation](https://github.com/libusb/libusb/blob/master/android/README)
- [libusb Android unrooted example](https://github.com/libusb/libusb/blob/master/android/examples/unrooted_android.c)
- [USB-IF Audio Device Class Release 4.0](https://www.usb.org/document-library/usb-audio-devices-release-40-and-adopters-agreement)
- [USB-IF Audio Device Class Release 2.0 with 2026 ECN/errata](https://www.usb.org/document-library/audio-devices-rev-20-and-adopters-agreement)
- [USB-IF Audio Device Class Release 1.0](https://www.usb.org/document-library/audio-devices-rev-10)
