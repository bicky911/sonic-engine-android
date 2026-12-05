# Technical Architecture

**Status:** Proposed modular architecture. Android platform USB output and custom direct USB are separate backends. A third-party player has reported direct UAC1 playback on the S25 Ultra with one DAC; Sonic's own implementation remains untested.

## 1. Platform strategy
- Kotlin for Android application, lifecycle, MediaSession, storage, USB permission flow, and platform audio integration.
- Jetpack Compose for presentation, subject to accessibility and performance checks.
- Native C++ only where a verified transport/DSP requirement justifies it, behind a narrow JNI boundary.
- Gradle, Android Gradle Plugin, Kotlin, Android SDK; NDK/CMake only for native modules.
- Initial native ABI: arm64-v8a.

Do not introduce native code by default. Test Android's preferred USB mixer attributes before committing to a custom native transport.

## 2. Output backends

### A. Android USB audio backend — first path to test
Use Android's audio framework with `AudioManager` and `AudioTrack`. On API 34+, query `getSupportedMixerAttributes()` for the connected USB output and request an exact supported configuration with `setPreferredMixerAttributes()`. Use the matching `AudioAttributes.USAGE_MEDIA` and `AudioFormat`.

- Support normal/default mixer behavior.
- Expose a bit-perfect mode only when `BIT_PERFECT` is actually returned as supported by the target's Audio HAL.
- Check the API result and preferred-mixer state; handle route changes and clearing preferences.
- Treat API acceptance as configuration evidence, not proof of sample identity at the DAC.
- The HAL's bit-perfect implementation is optional and vendor-dependent.

### B. Native direct USB backend — conditional research path
The public Android `UsbRequest` API supports bulk and interrupt transfers, not isochronous streaming. A native path may be possible by obtaining USB permission through `UsbManager`, opening the device, and passing `UsbDeviceConnection.getFileDescriptor()` to native code. libusb documents this Android pattern with `libusb_wrap_sys_device()`, but warns it is not guaranteed across Android versions.

Do not treat the presence of libusb isochronous APIs as proof they work on every Android kernel/firmware. A supplied third-party report now provides positive reference-device evidence on the S25 Ultra + one UAC1 DAC: it claims successful interface claims and sustained synchronous isochronous playback with zero reported underruns in several sessions. This justifies a bounded Sonic implementation spike, but does not validate Sonic's own transport or broad compatibility.

For the reference UAC1 device, the reported topology is interface 1 alt 1 (stereo PCM24, 44.1/48 kHz, OUT 0x03, 288-byte max packet) and alt 2 (stereo PCM16, 44.1/48 kHz, OUT 0x03, 192-byte max packet). The endpoint is synchronous isochronous, not asynchronous-feedback. Its UAC1 class-specific endpoint descriptor advertises sampling-frequency control. The capture interface and HID interface are not playback modes.

The native backend remains unapproved for general release until Sonic's own POC proves packet completion accounting, SOF-synchronous pacing, safe device controls, disconnect recovery, and system-audio hand-back. Direct interface takeover may conflict with Android's USB audio HAL and other system audio; account for that explicitly.

## 3. Modules
- **App:** navigation, screens, settings, theme, accessibility, UI state. UI observes engine state and does not own audio resources.
- **Playback service:** foreground service, MediaSession, audio focus, wake lock, notifications, media buttons, lifecycle recovery.
- **Library/source:** MediaStore, Storage Access Framework grants, file resolver, metadata/artwork, playlists, CUE parsing, later network adapters.
- **Decode:** codec/container detection, decoder selection, PCM frame output, format metadata, error reporting. Review every decoder's license, maintenance, ABI, and security.
- **Playback coordinator:** queue, transitions, seek, gapless orchestration, buffering, cancellation, synchronization.
- **DSP graph:** optional EQ, ReplayGain, balance, crossfeed, convolution, gain/headroom, and sample-rate conversion. Bypass must be demonstrable.
- **Output planner:** choose between Android USB audio, native direct USB (only if enabled and verified), and other supported Android outputs. Compare requested format, decoder output, device capabilities, and backend capabilities. Produce explainable decisions and failures.
- **Android USB adapter:** USB output device discovery, preferred mixer attributes, AudioTrack configuration and route observation.
- **Native USB transport:** only after approval; descriptor parsing, interfaces/alternate settings, endpoints, clock capability model, isochronous transfers, buffers, disconnect recovery.
- **Diagnostics:** privacy-safe logs, signal path, negotiated/requested formats, underruns, route changes, and verification level.

## 4. Pipeline
Source resolver → parser → decoder → PCM frame queue → optional DSP → output planner → selected backend → audio device.

Every boundary defines sample representation/endianness, rate, channel layout, valid bit depth, buffer ownership, threading, backpressure, underrun behavior, cancellation, and disconnect semantics. Conversions must be explicit and visible.

## 5. USB Audio capability model
For the Android framework route, record:
- USB `AudioDeviceInfo` identity and route state.
- Supported `AudioMixerAttributes` returned by the device/HAL.
- Format (encoding, rate, channel mask) and mixer behavior (`DEFAULT` or `BIT_PERFECT`).
- Whether the preferred-attributes request was accepted and what state/callback was observed.
- Whether the actual AudioTrack route matches the intended USB output.

For a native direct route, record:
- VID/PID and complete descriptors.
- UAC revision, interfaces and alternate settings.
- Type I/II/III format descriptors, channel count, subframe size, resolution, and advertised discrete/continuous rates.
- Feature Unit controls and terminal links.
- Endpoint transfer type, packet capacity/interval, synchronization and usage types.
- Clock sources, selectors, and explicit/implicit feedback topology where relevant.
- Sampling-frequency control request and accepted device state.
- Runtime transfer submission/completion/error counts, packet frame counts, underruns, disconnects, and recovery.

Never infer a device's capabilities from marketing text or another device's descriptors.

## 6. Bit-perfect eligibility and reporting
Eligibility is a conjunction, not a toggle. It requires evidence that:
- Source is represented/decoded without lossy transformation.
- Decoder output preserves intended sample values.
- No DSP, ReplayGain, EQ, crossfeed, mixing, or sample-rate conversion modifies samples.
- Software volume does not alter samples; hardware volume behavior is understood.
- Output format negotiation matches intended stream representation.
- Transport does not drop, duplicate, reorder, or alter samples.
- Verification method is appropriate to the claim.

Expose distinct states:
- **Android USB route active**
- **Preferred format requested**
- **Preferred format accepted / observed**
- **Bit-perfect mode supported by HAL**
- **Native direct USB active** (only after native POC is approved)
- **Bit-perfect eligible**
- **Bit-perfect verified** (requires independent evidence for the full signal path)

Never use one state as a synonym for another. An accepted Android mixer setting is not itself independent bit-perfect verification.

## 7. DSD strategy
Treat native DSD, DoP, and DSD-to-PCM as separate paths. Determine decoder licensing, framework/native transport representation, DAC support, and device support independently. Do not advertise native DSD until the complete chain is proven.

## 8. Security, coexistence, and privacy
Request USB permission only when needed and explain why. Prefer the Android audio framework route because direct USB access can create security concerns and interfere with playback from other apps, alarms, notifications, and ringtones. If a direct route is eventually implemented, define safe claim/release behavior and test system-audio coexistence.

Persist only required user-granted storage access. Validate file and metadata inputs. Keep network services opt-in and secure. Do not upload audio, filenames, metadata, or diagnostics by default. Keep signing keys and credentials out of Git.

## 9. Architecture decisions
Record consequential choices in docs/DECISIONS.md with context, alternatives, evidence, decision, consequences, and revisit conditions. Unknowns remain open questions, not assumptions.

See docs/ANDROID_USB_AUDIO_RESEARCH.md for source links and the current research conclusion.