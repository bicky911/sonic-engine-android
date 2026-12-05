package dev.bicky.sonicprobe

fun formatUsbDeviceInspectionReport(report: UsbDeviceInspectionReport): String {
    val descriptors = report.descriptors
    val identity = report.identity
    return buildString {
        appendLine("USB DESCRIPTOR INSPECTION")
        appendLine("VID:PID %04X:%04X".format(identity.vendorId, identity.productId))
        cleanUsbLabel(identity.manufacturerName)?.let { appendLine("Manufacturer: $it") }
        cleanUsbLabel(identity.productName)?.let { appendLine("Product: $it") }
        appendLine("Android device class: 0x%02X / subclass 0x%02X / protocol 0x%02X".format(
            identity.deviceClass, identity.deviceSubclass, identity.deviceProtocol
        ))
        appendLine("Raw descriptor byte count: ${descriptors.descriptorByteCount}")
        appendLine("Descriptor parse status: ${descriptors.status}")

        descriptors.device?.let { device ->
            appendLine("USB version: ${formatUsbBcdVersion(device.usbVersionBcd)}")
            appendLine("Device descriptor VID:PID %04X:%04X".format(device.vendorId, device.productId))
            appendLine("Device descriptor class: 0x%02X / subclass 0x%02X / protocol 0x%02X".format(
                device.deviceClass, device.deviceSubclass, device.deviceProtocol
            ))
            appendLine("Device revision: ${formatUsbBcdVersion(device.deviceVersionBcd)}")
            appendLine("Declared configurations: ${device.configurationCount}")
        } ?: appendLine("Device descriptor: not present in returned descriptor bytes")

        descriptors.configurations.forEach { configuration ->
            appendLine(
                "Configuration ${configuration.configurationValue}: " +
                    "${configuration.interfaceCount} interface number(s), " +
                    "attributes 0x%02X, max-power field %d".format(
                        configuration.attributes, configuration.maxPower
                    )
            )
        }

        if (descriptors.interfaces.isEmpty()) {
            appendLine("Interfaces: none parsed")
        } else {
            appendLine("INTERFACES AND ALTERNATE SETTINGS")
            descriptors.interfaces.forEach { intf ->
                appendLine(
                    "  Interface ${intf.interfaceNumber}, alternate setting ${intf.alternateSetting}: " +
                        "${usbInterfaceClassLabel(intf.interfaceClass, intf.interfaceSubclass)} " +
                        "(class 0x%02X, subclass 0x%02X, protocol 0x%02X)".format(
                            intf.interfaceClass, intf.interfaceSubclass, intf.interfaceProtocol
                        )
                )
                intf.audioClassVersionBcd?.let {
                    appendLine("    USB Audio Class version: ${formatUsbBcdVersion(it)}")
                }
                if (intf.classSpecificInterfaceSubtypes.isNotEmpty()) {
                    appendLine(
                        "    Class-specific interface descriptor subtypes: " +
                            intf.classSpecificInterfaceSubtypes.joinToString { "0x%02X".format(it) }
                    )
                }
                intf.audioStreamingGeneral?.let { streaming ->
                    val formatLabel = if (streaming.formatTag == 0x0001) "PCM" else "format tag 0x%04X".format(streaming.formatTag)
                    appendLine(
                        "    AudioStreaming: terminal link ${streaming.terminalLink}, " +
                            "delay ${streaming.delayFrames} frame(s), $formatLabel"
                    )
                }
                intf.audioTypeIFormat?.let { format ->
                    val rates = when {
                        format.sampleRatesHz.isNotEmpty() -> format.sampleRatesHz.joinToString(" / ") { "${it} Hz" }
                        format.continuousSampleRateLowerHz != null && format.continuousSampleRateUpperHz != null ->
                            "${format.continuousSampleRateLowerHz}–${format.continuousSampleRateUpperHz} Hz (continuous)"
                        else -> "not decoded"
                    }
                    appendLine(
                        "    Type I audio format: ${format.channelCount} channel(s), " +
                            "${format.bitResolution}-bit in ${format.subframeSizeBytes}-byte subframes, rates $rates"
                    )
                }
                intf.audioFeatureUnits.forEach { feature ->
                    val mute = (feature.masterControlBits and 0x01L) != 0L
                    val volume = (feature.masterControlBits and 0x02L) != 0L
                    appendLine(
                        "    Feature Unit ${feature.unitId} (source ${feature.sourceId}): " +
                            "master mute ${if (mute) "yes" else "no"}, " +
                            "master volume ${if (volume) "yes" else "no"}, " +
                            "${feature.channelControlBits.size} channel control entr(y/ies)"
                    )
                }
                appendLine(
                    "    Endpoints: ${intf.endpoints.size} parsed / " +
                        "${intf.declaredEndpointCount} declared"
                )
                intf.endpoints.forEach { endpoint ->
                    val candidatePlayback = intf.interfaceClass == 0x01 &&
                        intf.interfaceSubclass == 0x02 &&
                        endpoint.transferType == 0x01 &&
                        endpoint.direction == "OUT"
                    append(
                        "      Endpoint 0x%02X %s: %s".format(
                            endpoint.address, endpoint.direction, usbTransferTypeLabel(endpoint.transferType)
                        )
                    )
                    if (endpoint.transferType == 0x01) {
                        append(
                            ", ${usbSynchronizationTypeLabel(endpoint.synchronizationType)}" +
                                ", usage ${usbEndpointUsageLabel(endpoint.usageType)}"
                        )
                    }
                    append(
                        ", max packet ${endpoint.maxPacketSize} byte(s)" +
                            " (raw wMaxPacketSize 0x%04X)".format(endpoint.rawMaxPacketSize) +
                            ", interval ${endpoint.interval}"
                    )
                    if (candidatePlayback) append(" — candidate playback data endpoint")
                    appendLine()
                }
            }
        }

        if (descriptors.unknownDescriptorTypes.isNotEmpty()) {
            appendLine(
                "Unparsed/unknown descriptor types: " +
                    descriptors.unknownDescriptorTypes.joinToString { "0x%02X".format(it) }
            )
        }

        appendLine()
        appendLine("INTERPRETATION LIMITS")
        appendLine("Descriptor fields are reported as advertised topology, not a tested playback configuration.")
        appendLine("An isochronous OUT endpoint on an AudioStreaming interface is only a candidate playback data endpoint.")
        appendLine("Sample-rate ranges, clock controls, and runtime feedback have not been queried.")
        appendLine("No interface was claimed; no configuration or alternate setting was changed.")
        appendLine("No endpoint transfers or USB Audio Class control requests were issued.")
    }
}

private fun cleanUsbLabel(value: String?): String? =
    value
        ?.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ")
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        ?.take(96)
        ?.takeIf { it.isNotBlank() }
