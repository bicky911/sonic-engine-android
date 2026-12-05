# Player Foundation

## Goal

Deliver basic local music playback for Android users before requiring any particular USB DAC. The app must remain useful with the phone speaker, wired headset, Bluetooth output, and Android-recognized USB audio devices.

## Module boundary

- `:player` is the user-facing app.
- `:app` remains Sonic Probe, a separate diagnostic utility.
- UI state does not own the audio engine.
- The playback service owns ExoPlayer and the MediaSession.
- Local file identities are persisted as user-granted content URIs.
- The first output path is Android's selected media route. The future direct-USB transport is optional and must not be required to build or use the basic app.

## Initial implementation

- **Minimum Android API:** 26 (Android 8.0).
- **Compile SDK:** 36; **target SDK:** 36 for this development checkpoint.
- **UI:** Jetpack Compose using the documented stable BOM 2026.06.00 and Activity Compose 1.13.0, pinned to the Compose 1.11 line for API 36 builds.
- **Playback:** AndroidX Media3 1.11.1, ExoPlayer and MediaSession.
- **Decoder coverage:** Media3 uses Android's available platform decoders in this build. No separate software FLAC decoder is bundled; FLAC support therefore depends on the device's decoder capabilities, which must be tested.
- **File access:** Android Storage Access Framework via multi-document picker. The app requests access only to files selected by the user.
- **Privacy:** no Internet permission, telemetry, cloud service, or account requirement.

## First user workflow

1. Open Sonic Player.
2. Choose one or more local audio files using Android's document picker.
3. The app persists the granted read access and stores the selected file references locally.
4. Tap a track to start playback. The selected library is loaded as the playback queue.
5. Use the in-app mini-player or Android system media controls for transport actions.

## Output behavior and truthfulness

This checkpoint sends decoded audio through Media3 and Android's standard audio path. Android controls routing to the currently selected speaker, wired output, Bluetooth device, or recognized USB DAC. It does not claim that the stream bypasses Android mixing, that the DAC receives the source samples unchanged, or that an accepted mixer configuration proves bit-perfect playback.

The USB diagnostic module is not itself a playback backend. The player module now contains a pure UAC1 synchronous packet planner, tested against the reference DAC's 44.1/48 kHz stereo PCM16/PCM24 profile. It calculates PCM frames and payload sizes per millisecond but performs no USB I/O. A custom direct-USB output path will still need UAC1 sampling-frequency control, interface/alternate-setting selection, native isochronous transfers, packet-completion handling, volume/mute controls, and disconnect/recovery. It will remain optional so ordinary users can play music without it.

## Deliberate exclusions from this first checkpoint

- Automatic whole-device MediaStore scanning.
- Folder-tree browsing and editable playlists.
- Complete metadata/tag and cover-art extraction.
- Gapless and crossfade validation.
- DSP/EQ/ReplayGain.
- DSD/DoP.
- Direct USB interface claiming or native isochronous transfers.
- Bit-perfect eligibility or verification badges.

These are roadmap items, not implied capabilities.

## Verification required

Before calling the player checkpoint complete:

- Build both `:app` and `:player` using a clean Gradle invocation.
- Run unit tests for the diagnostic module and player logic.
- Install on the S25 Ultra and at least one non-Samsung Android device.
- Test locally selected MP3 and FLAC files, transport controls, seek, screen-off playback, audio focus, unplug/noisy-route behavior, process death, and notification controls.
- Record actual decoder/output format and route behavior; do not infer physical bit-perfect output from framework metadata.
