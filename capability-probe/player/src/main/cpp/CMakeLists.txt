cmake_minimum_required(VERSION 3.22.1)
project(sonic_usb_transport C)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_C_EXTENSIONS ON)

# Pinned upstream libusb is provided as a Git submodule. Keep it in a
# separate shared object so LGPL relinking obligations remain practical.
set(LIBUSB_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libusb")

add_library(usb-1.0 SHARED
    "${LIBUSB_ROOT}/libusb/core.c"
    "${LIBUSB_ROOT}/libusb/descriptor.c"
    "${LIBUSB_ROOT}/libusb/hotplug.c"
    "${LIBUSB_ROOT}/libusb/io.c"
    "${LIBUSB_ROOT}/libusb/sync.c"
    "${LIBUSB_ROOT}/libusb/strerror.c"
    "${LIBUSB_ROOT}/libusb/os/linux_usbfs.c"
    "${LIBUSB_ROOT}/libusb/os/events_posix.c"
    "${LIBUSB_ROOT}/libusb/os/threads_posix.c"
    "${LIBUSB_ROOT}/libusb/os/linux_netlink.c"
)

target_include_directories(usb-1.0
    PRIVATE
        "${LIBUSB_ROOT}/android"
        "${LIBUSB_ROOT}/libusb"
        "${LIBUSB_ROOT}/libusb/os"
)

target_compile_options(usb-1.0 PRIVATE -fvisibility=hidden -pthread)
target_link_options(usb-1.0 PRIVATE -pthread)
target_link_libraries(usb-1.0 PRIVATE log)

set_target_properties(usb-1.0 PROPERTIES
    OUTPUT_NAME "usb-1.0"
    C_VISIBILITY_PRESET hidden
    VISIBILITY_INLINES_HIDDEN YES
)
