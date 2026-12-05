package dev.bicky.sonicprobe

data class UsbDeviceDescriptorReport(
    val usbVersionBcd: Int,
    val deviceClass: Int,
    val deviceSubclass: Int,
    val deviceProtocol: Int,
    val vendorId: Int,
    val productId: Int,
    val deviceVersionBcd: Int,
    val configurationCount: Int
)

data class UsbConfigurationDescriptorReport(
    val interfaceCount: Int,
    val configurationValue: Int,
    val attributes: Int,
    val maxPower: Int
)

data class UsbEndpointDescriptorReport(
    val address: Int,
    val direction: String,
    val endpointNumber: Int,
    val attributes: Int,
    val transferType: Int,
    val synchronizationType: Int,
    val usageType: Int,
    val maxPacketSize: Int,
    val rawMaxPacketSize: Int,
    val transactionsPerMicroframe: Int,
    val interval: Int
)

data class UsbAudioStreamingGeneralDescriptorReport(
    val terminalLink: Int,
    val delayFrames: Int,
    val formatTag: Int
)

data class UsbAudioTypeIFormatDescriptorReport(
    val channelCount: Int,
    val subframeSizeBytes: Int,
    val bitResolution: Int,
    val sampleRatesHz: List<Int>,
    val continuousSampleRateLowerHz: Int? = null,
    val continuousSampleRateUpperHz: Int? = null
)

data class UsbAudioFeatureUnitDescriptorReport(
    val unitId: Int,
    val sourceId: Int,
    val controlSizeBytes: Int,
    val masterControlBits: Long,
    val channelControlBits: List<Long>
)

data class UsbInterfaceDescriptorReport(
    val configurationValue: Int?,
    val interfaceNumber: Int,
    val alternateSetting: Int,
    val declaredEndpointCount: Int,
    val interfaceClass: Int,
    val interfaceSubclass: Int,
    val interfaceProtocol: Int,
    val audioClassVersionBcd: Int?,
    val classSpecificInterfaceSubtypes: List<Int>,
    val endpoints: List<UsbEndpointDescriptorReport>,
    val audioStreamingGeneral: UsbAudioStreamingGeneralDescriptorReport? = null,
    val audioTypeIFormat: UsbAudioTypeIFormatDescriptorReport? = null,
    val audioFeatureUnits: List<UsbAudioFeatureUnitDescriptorReport> = emptyList()
)

data class UsbDescriptorParseResult(
    val descriptorByteCount: Int,
    val status: String,
    val device: UsbDeviceDescriptorReport?,
    val configurations: List<UsbConfigurationDescriptorReport>,
    val interfaces: List<UsbInterfaceDescriptorReport>,
    val unknownDescriptorTypes: List<Int>
)

data class UsbDeviceIdentityReport(
    val vendorId: Int,
    val productId: Int,
    val manufacturerName: String?,
    val productName: String?,
    val deviceClass: Int,
    val deviceSubclass: Int,
    val deviceProtocol: Int
)

data class UsbDeviceInspectionReport(
    val identity: UsbDeviceIdentityReport,
    val descriptors: UsbDescriptorParseResult
)

/**
 * Parses the length-prefixed descriptor stream returned by UsbDeviceConnection.getRawDescriptors().
 *
 * This parser never performs USB I/O. It deliberately keeps every interface alternate setting
 * separate and treats descriptor contents as capability evidence, not proof of active playback.
 */
fun parseUsbDescriptors(raw: ByteArray): UsbDescriptorParseResult {
    if (raw.isEmpty()) {
        return UsbDescriptorParseResult(
            descriptorByteCount = 0,
            status = "EMPTY: Android returned no raw USB descriptor bytes.",
            device = null,
            configurations = emptyList(),
            interfaces = emptyList(),
            unknownDescriptorTypes = emptyList()
        )
    }

    data class MutableInterface(
        val configurationValue: Int?,
        val interfaceNumber: Int,
        val alternateSetting: Int,
        val declaredEndpointCount: Int,
        val interfaceClass: Int,
        val interfaceSubclass: Int,
        val interfaceProtocol: Int,
        var audioClassVersionBcd: Int? = null,
        val classSpecificInterfaceSubtypes: MutableList<Int> = mutableListOf(),
        val endpoints: MutableList<UsbEndpointDescriptorReport> = mutableListOf(),
        var audioStreamingGeneral: UsbAudioStreamingGeneralDescriptorReport? = null,
        var audioTypeIFormat: UsbAudioTypeIFormatDescriptorReport? = null,
        val audioFeatureUnits: MutableList<UsbAudioFeatureUnitDescriptorReport> = mutableListOf()
    ) {
        fun freeze() = UsbInterfaceDescriptorReport(
            configurationValue = configurationValue,
            interfaceNumber = interfaceNumber,
            alternateSetting = alternateSetting,
            declaredEndpointCount = declaredEndpointCount,
            interfaceClass = interfaceClass,
            interfaceSubclass = interfaceSubclass,
            interfaceProtocol = interfaceProtocol,
            audioClassVersionBcd = audioClassVersionBcd,
            classSpecificInterfaceSubtypes = classSpecificInterfaceSubtypes.toList(),
            endpoints = endpoints.toList(),
            audioStreamingGeneral = audioStreamingGeneral,
            audioTypeIFormat = audioTypeIFormat,
            audioFeatureUnits = audioFeatureUnits.toList()
        )
    }

    fun u8(index: Int): Int = raw[index].toInt() and 0xFF
    fun u16(index: Int): Int = u8(index) or (u8(index + 1) shl 8)
    fun u24(index: Int): Int = u8(index) or (u8(index + 1) shl 8) or (u8(index + 2) shl 16)
    fun unsignedLittleEndian(index: Int, size: Int): Long {
        var value = 0L
        repeat(size) { byteIndex ->
            value = value or (u8(index + byteIndex).toLong() shl (8 * byteIndex))
        }
        return value
    }

    val configurations = mutableListOf<UsbConfigurationDescriptorReport>()
    val interfaces = mutableListOf<UsbInterfaceDescriptorReport>()
    val unknownTypes = linkedSetOf<Int>()
    var device: UsbDeviceDescriptorReport? = null
    var currentConfigurationValue: Int? = null
    var currentInterface: MutableInterface? = null
    var status = "OK"
    var offset = 0

    fun finishInterface() {
        currentInterface?.let { interfaces += it.freeze() }
        currentInterface = null
    }

    while (offset < raw.size) {
        val remaining = raw.size - offset
        val length = u8(offset)
        if (length < 2) {
            status = "MALFORMED: descriptor at offset $offset has invalid length $length."
            break
        }
        if (length > remaining) {
            status = "TRUNCATED: descriptor at offset $offset declares $length byte(s), but only $remaining remain."
            break
        }

        val type = u8(offset + 1)
        when (type) {
            0x01 -> {
                if (length < 18) {
                    status = "MALFORMED: device descriptor at offset $offset is shorter than 18 bytes."
                    break
                }
                device = UsbDeviceDescriptorReport(
                    usbVersionBcd = u16(offset + 2),
                    deviceClass = u8(offset + 4),
                    deviceSubclass = u8(offset + 5),
                    deviceProtocol = u8(offset + 6),
                    vendorId = u16(offset + 8),
                    productId = u16(offset + 10),
                    deviceVersionBcd = u16(offset + 12),
                    configurationCount = u8(offset + 17)
                )
            }

            0x02 -> {
                if (length < 9) {
                    status = "MALFORMED: configuration descriptor at offset $offset is shorter than 9 bytes."
                    break
                }
                finishInterface()
                currentConfigurationValue = u8(offset + 5)
                configurations += UsbConfigurationDescriptorReport(
                    interfaceCount = u8(offset + 4),
                    configurationValue = currentConfigurationValue!!,
                    attributes = u8(offset + 7),
                    maxPower = u8(offset + 8)
                )
            }

            0x04 -> {
                if (length < 9) {
                    status = "MALFORMED: interface descriptor at offset $offset is shorter than 9 bytes."
                    break
                }
                finishInterface()
                currentInterface = MutableInterface(
                    configurationValue = currentConfigurationValue,
                    interfaceNumber = u8(offset + 2),
                    alternateSetting = u8(offset + 3),
                    declaredEndpointCount = u8(offset + 4),
                    interfaceClass = u8(offset + 5),
                    interfaceSubclass = u8(offset + 6),
                    interfaceProtocol = u8(offset + 7)
                )
            }

            0x05 -> {
                if (length < 7) {
                    status = "MALFORMED: endpoint descriptor at offset $offset is shorter than 7 bytes."
                    break
                }
                val address = u8(offset + 2)
                val attributes = u8(offset + 3)
                val rawPacketSize = u16(offset + 4)
                val transferType = attributes and 0x03
                currentInterface?.endpoints?.add(
                    UsbEndpointDescriptorReport(
                        address = address,
                        direction = if ((address and 0x80) != 0) "IN" else "OUT",
                        endpointNumber = address and 0x0F,
                        attributes = attributes,
                        transferType = transferType,
                        synchronizationType = if (transferType == 1) (attributes shr 2) and 0x03 else 0,
                        usageType = if (transferType == 1) (attributes shr 4) and 0x03 else 0,
                        maxPacketSize = rawPacketSize and 0x07FF,
                        rawMaxPacketSize = rawPacketSize,
                        transactionsPerMicroframe = ((rawPacketSize shr 11) and 0x03) + 1,
                        interval = u8(offset + 6)
                    )
                )
            }

            0x24 -> {
                if (length < 3) {
                    status = "MALFORMED: class-specific interface descriptor at offset $offset is shorter than 3 bytes."
                    break
                }
                val current = currentInterface
                val subtype = u8(offset + 2)
                if (current?.interfaceClass == 0x01) {
                    current.classSpecificInterfaceSubtypes += subtype

                    if (current.interfaceSubclass == 0x01 && subtype == 0x01 && length >= 5) {
                        current.audioClassVersionBcd = u16(offset + 3)
                    }

                    // UAC1 Feature Unit descriptor. The last byte is iFeature;
                    // preceding control bytes contain master plus one entry per channel.
                    if (current.interfaceSubclass == 0x01 && subtype == 0x06 && length >= 8) {
                        val controlSize = u8(offset + 5)
                        val controlByteCount = length - 7
                        if (controlSize in 1..4 && controlByteCount >= controlSize &&
                            controlByteCount % controlSize == 0
                        ) {
                            val controlEntries = controlByteCount / controlSize
                            val controls = (0 until controlEntries).map { entry ->
                                unsignedLittleEndian(offset + 6 + entry * controlSize, controlSize)
                            }
                            current.audioFeatureUnits += UsbAudioFeatureUnitDescriptorReport(
                                unitId = u8(offset + 3),
                                sourceId = u8(offset + 4),
                                controlSizeBytes = controlSize,
                                masterControlBits = controls.first(),
                                channelControlBits = controls.drop(1)
                            )
                        }
                    }

                    // UAC1 AudioStreaming General descriptor.
                    if (current.interfaceSubclass == 0x02 && subtype == 0x01 && length >= 7) {
                        current.audioStreamingGeneral = UsbAudioStreamingGeneralDescriptorReport(
                            terminalLink = u8(offset + 3),
                            delayFrames = u8(offset + 4),
                            formatTag = u16(offset + 5)
                        )
                    }

                    // UAC1 Type I Format Type descriptor. Frequencies are 24-bit Hz values.
                    if (current.interfaceSubclass == 0x02 && subtype == 0x02 &&
                        length >= 8 && u8(offset + 3) == 0x01
                    ) {
                        val frequencyCount = u8(offset + 7)
                        if (frequencyCount == 0 && length >= 14) {
                            current.audioTypeIFormat = UsbAudioTypeIFormatDescriptorReport(
                                channelCount = u8(offset + 4),
                                subframeSizeBytes = u8(offset + 5),
                                bitResolution = u8(offset + 6),
                                sampleRatesHz = emptyList(),
                                continuousSampleRateLowerHz = u24(offset + 8),
                                continuousSampleRateUpperHz = u24(offset + 11)
                            )
                        } else if (frequencyCount > 0 && length >= 8 + frequencyCount * 3) {
                            current.audioTypeIFormat = UsbAudioTypeIFormatDescriptorReport(
                                channelCount = u8(offset + 4),
                                subframeSizeBytes = u8(offset + 5),
                                bitResolution = u8(offset + 6),
                                sampleRatesHz = (0 until frequencyCount).map { index ->
                                    u24(offset + 8 + index * 3)
                                }
                            )
                        }
                    }
                }
            }

            0x25 -> {
                if (length < 3) {
                    status = "MALFORMED: class-specific endpoint descriptor at offset $offset is shorter than 3 bytes."
                    break
                }
            }

            else -> {
                // Preserve unknown/vendor-specific types for diagnostics; known SS companion
                // descriptors (0x30) are recognized but do not need parsing in this milestone.
                if (type != 0x30) unknownTypes += type
            }
        }

        offset += length
    }

    finishInterface()
    return UsbDescriptorParseResult(
        descriptorByteCount = raw.size,
        status = status,
        device = device,
        configurations = configurations.toList(),
        interfaces = interfaces.toList(),
        unknownDescriptorTypes = unknownTypes.toList()
    )
}

fun usbTransferTypeLabel(value: Int): String = when (value) {
    0 -> "CONTROL"
    1 -> "ISOCHRONOUS"
    2 -> "BULK"
    3 -> "INTERRUPT"
    else -> "UNKNOWN ($value)"
}

fun usbSynchronizationTypeLabel(value: Int): String = when (value) {
    0 -> "NONE"
    1 -> "ASYNCHRONOUS"
    2 -> "ADAPTIVE"
    3 -> "SYNCHRONOUS"
    else -> "UNKNOWN ($value)"
}

fun usbEndpointUsageLabel(value: Int): String = when (value) {
    0 -> "DATA"
    1 -> "FEEDBACK"
    2 -> "IMPLICIT FEEDBACK DATA"
    3 -> "RESERVED"
    else -> "UNKNOWN ($value)"
}

fun usbInterfaceClassLabel(clazz: Int, subclass: Int): String = when (clazz) {
    0x01 -> when (subclass) {
        0x01 -> "AudioControl"
        0x02 -> "AudioStreaming"
        0x03 -> "MIDIStreaming"
        else -> "Audio subclass 0x%02X".format(subclass)
    }
    0x02 -> "Communications"
    0x03 -> "HID"
    0x08 -> "Mass Storage"
    0x0E -> "Video"
    0xFF -> "Vendor-specific"
    else -> "Class 0x%02X".format(clazz)
}

fun formatUsbBcdVersion(value: Int): String =
    "%d.%02X".format((value shr 8) and 0xFF, value and 0xFF)
