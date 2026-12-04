# USB Descriptor Inspection — Design

**Status:** Proposed implementation for the existing Sonic Probe draft PR  
**Date:** 2026-12-05

## Intent

Extend Sonic Probe so it can identify a connected USB audio device and inspect the USB descriptors Android exposes after the user grants temporary USB access. This supplies the device-level evidence missing from the first audio-framework report and gives us a sound basis for deciding whether a later native isochronous feasibility spike is justified.

## Current state and constraint

The current probe uses `AudioManager` only. It sees an Android USB audio output and framework-reported mixer profiles, but it does not identify USB VID/PID or inspect USB Audio Class interfaces and endpoints.

Android exposes `UsbDeviceConnection.getRawDescriptors()`. Calling it requires opening the device through `UsbManager`, which requires USB Host support and temporary app permission. Android documents that permission as lasting only until disconnection. The descriptor scan will not claim an interface or perform endpoint/control transfers.

## Goals

- Enumerate currently attached USB devices and show VID/PID plus Android-provided manufacturer/product strings when available.
- Let the user explicitly select one device for descriptor inspection.
- Request USB permission through Android's system flow only when necessary.
- Open the selected device on a worker thread, copy the raw descriptor bytes, and close the connection in a `finally` path.
- Parse descriptor boundaries defensively and report malformed/truncated input without crashing.
- Report device/configuration information, interface number and alternate setting, interface class/subclass/protocol, class-specific Audio descriptors, and endpoint address/direction/transfer/synchronization/usage/max-packet/interval.
- Identify AudioControl and AudioStreaming interfaces and isochronous endpoints without claiming that a format/rate is usable.
- Add unit tests using synthetic descriptor byte arrays.
- Include the descriptor findings in the shareable diagnostic report.

## Non-goals

- No audio playback, test tone, AudioTrack, native/JNI/libusb code, or bit-perfect verification.
- No interface claim/release, configuration or alternate-setting changes, endpoint transfers, or class-specific control requests.
- No USB serial-number reads, IMEI, hardware address, file metadata, audio content, or network permission.
- No assumption that advertised descriptors prove a stable or supported playback path.

## Approaches considered

1. **Read-only Android USB Host descriptor scan (selected).** Uses documented public APIs and explicit temporary permission. It can reveal real descriptor topology while avoiding interface takeover and data transfers. It is bounded and reversible.
2. **Issue USB Audio Class control requests.** Could query additional clock ranges and runtime controls, but changes the risk profile and is unnecessary for first-pass identification. Defer.
3. **Native direct-USB experiment.** Needed only to test isochronous transport feasibility; substantially more complex and premature before the device descriptors are known. Defer.

## User flow

1. The app lists attached USB devices separately from Android audio outputs.
2. The user taps **Inspect USB descriptors** for one device.
3. If needed, Android displays its USB permission prompt. Denial is shown as denial, not a device failure.
4. On approval, Sonic Probe opens the device, reads descriptor bytes, closes the connection, parses the bytes off the UI thread, and displays a report.
5. The user may share the combined report. USB serial numbers are never read or included.

## Parsing and reporting rules

- Treat every descriptor as a length-prefixed record. Reject zero/one-byte lengths, stop safely at truncated records, and preserve descriptors parsed before the error.
- Preserve unknown descriptor types and unknown enum values in the report rather than silently dropping them.
- Decode transfer type from endpoint `bmAttributes[1:0]`; for isochronous endpoints, decode synchronization type from bits 3:2 and usage type from bits 5:4.
- Keep every interface alternate setting distinct. Do not infer that all listed alternate settings can be selected simultaneously.
- Treat UAC version/header and class-specific descriptors as descriptor evidence only. UAC2 clock ranges may require later class-specific control requests and are not inferred from the standard interface list.
- Report an isochronous OUT endpoint as a candidate playback data endpoint only when it is associated with an AudioStreaming interface; do not label it a working endpoint or a supported sample rate.
- Do not export raw byte arrays or USB string-descriptor contents. Export only parsed fields and safe device identifiers (VID/PID).

## Acceptance criteria

- USB enumeration works without asking for permission.
- Descriptor access is explicit and requests permission only when required.
- Permission denial, detached device, open failure, empty descriptor data, malformed descriptor length, and truncated descriptor data are reported distinctly.
- Connections are always closed after descriptor access.
- No interface is claimed and no transfer/control request is issued.
- Unit tests cover valid device/config/interface/endpoint descriptors, multiple alternate settings, UAC class descriptors, endpoint bit decoding, unknown descriptors, zero-length descriptors, and truncated descriptors.
- The existing Android unit tests and debug APK build pass in CI.
