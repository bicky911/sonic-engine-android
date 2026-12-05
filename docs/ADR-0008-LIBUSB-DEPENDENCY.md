# ADR-0008 — Pin upstream libusb as a native transport dependency

- **Status:** Accepted for build integration only; runtime USB transport remains unimplemented.
- **Date:** 2026-12-05
- **Scope:** Native USB transport dependency and Android build configuration.

## Context

A direct USB Audio Class backend needs native isochronous transfer support. Android's public `UsbRequest` API does not expose isochronous transfers. Upstream libusb documents an Android path that obtains permission/open access through `UsbManager`, passes the `UsbDeviceConnection` file descriptor to native code, initializes libusb without device enumeration, and wraps that existing descriptor with `libusb_wrap_sys_device()`.

Upstream libusb explicitly cautions that the Android file-descriptor approach is not guaranteed to work on all future Android versions/devices. Building the library is only dependency/toolchain evidence; it does not demonstrate that a device can be opened or that an isochronous endpoint can stream reliably.

## Decision

- Pin official upstream libusb **v1.0.30** at commit `87a55632db62c9bdc58cd31d3ccfa673f1bb017f` as a Git submodule.
- Build only the Android/Linux implementation sources documented by upstream's Android NDK build instructions.
- Produce `libusb-1.0.so` as a separate shared library. Do not statically link libusb into Sonic or combine it into the future UAC engine shared library.
- Target `arm64-v8a` initially. Other ABIs require separate CI/build and device validation.
- Keep the full upstream source and `COPYING` license available through the pinned submodule. Provide a top-level third-party notice and preserve the ability to replace/relink the dynamic library under LGPL terms.
- Do not add USB device enumeration, USB permissions, interface claims, UAC parsing, isochronous transfers, or audio playback as part of this dependency-only milestone.

## Build configuration

- Android Gradle Plugin: use the project's pinned plugin version.
- NDK: `28.2.13676358`.
- CMake: `3.22.1`.
- SDK compile target remains API 36; minimum Android API remains 26.
- CI checks out Git submodules recursively and installs the pinned NDK/CMake packages.

## Acceptance criteria

- Git submodule points to the exact upstream commit above.
- CI checks out the submodule and runs the existing application unit tests.
- CI configures and builds the separate `libusb-1.0.so` for arm64-v8a as part of the player APK assembly.
- APK contents include libusb as a separate shared object.
- Source and licence corresponding to the shipped binary are present and traceable.

## Explicit non-goals

Passing this build does **not** prove:
- Android USB permission or file descriptor hand-off works on the user's S25 Ultra.
- libusb can claim or detach Android's USB audio driver on that device.
- any UAC descriptor can be parsed or negotiated.
- isochronous OUT/feedback transfers work.
- playback is clean, continuous, sample-accurate, or bit-perfect.

## Revisit conditions

Revisit the pinned version if upstream compatibility/security fixes require an update, or if the NDK build does not behave reliably on supported Android versions. Reassess the dependency if Android's public APIs or a better-maintained native alternative provide a safer, simpler route.
