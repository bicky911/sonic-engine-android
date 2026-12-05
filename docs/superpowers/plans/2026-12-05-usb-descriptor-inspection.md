# USB Descriptor Inspection — Implementation Plan

**Date:** 2026-12-05  
**Design:** `docs/superpowers/specs/2026-12-05-usb-descriptor-inspection-design.md`

## Task 1 — Pure descriptor parser (test first)

Files:
- Add `app/src/main/java/dev/bicky/sonicprobe/UsbDescriptorParser.kt`.
- Add `app/src/test/java/dev/bicky/sonicprobe/UsbDescriptorParserTest.kt`.

Steps:
1. Write synthetic byte-array tests for device/configuration/interface/endpoint descriptors, AudioControl and AudioStreaming interfaces, multiple alternate settings, UAC header version, endpoint direction/transfer/sync/usage, unknown descriptors, zero/one-byte lengths, and truncated descriptors.
2. Run the Android unit-test workflow and observe the expected red result before implementation.
3. Implement a small bounds-checked parser that preserves partial results and exposes a parse status/warnings.
4. Re-run the targeted and full unit-test suite.

## Task 2 — USB Host access boundary

Files:
- Add `app/src/main/java/dev/bicky/sonicprobe/UsbDescriptorRepository.kt`.
- Update `app/src/main/AndroidManifest.xml`.

Steps:
1. Add optional `android.hardware.usb.host` feature declaration (`required=false`).
2. Enumerate attached devices with `UsbManager.deviceList`.
3. Implement a single-device inspection method that checks temporary permission, opens the device, reads `getRawDescriptors()`, and closes the connection in `finally`.
4. Keep all USB access out of the UI thread. Do not claim interfaces, select configurations/alternate settings, issue control transfers, or send endpoint data.
5. Return explicit statuses for missing permission, open failure, empty descriptors, and parser warnings.

## Task 3 — User-triggered permission and inspection UI

Files:
- Update `app/src/main/java/dev/bicky/sonicprobe/MainActivity.kt`.

Steps:
1. Display attached USB devices separately from Android audio outputs, including VID/PID and available product/manufacturer labels.
2. Add an explicit **Inspect USB descriptors** action for each device.
3. Request USB permission with an app-scoped, explicit PendingIntent and show denial distinctly.
4. On permission success, run open/read/close and parsing on the worker executor.
5. Refresh the USB list after completion and on return to the app; handle detach/open failures without crashing.

## Task 4 — Diagnostic report and documentation

Files:
- Update `AudioCapabilityModels.kt` and `AudioCapabilityFormatter.kt`.
- Update `capability-probe/README.md`, `docs/ANDROID_USB_AUDIO_RESEARCH.md`, and `docs/ROADMAP.md`.

Steps:
1. Append safe parsed USB identity/topology to the share report.
2. Never read or emit USB serial numbers or raw descriptor/string contents.
3. Correct the target-device note to the observed S25 Ultra Android 17 / API 37 report, without publishing transient Android audio-device IDs or the full firmware fingerprint.
4. Document that descriptors are not proof of playback, bit-perfect output, or native isochronous feasibility.
5. Run all unit tests and assemble the debug APK through CI; inspect the diff and workflow logs before reporting completion.
