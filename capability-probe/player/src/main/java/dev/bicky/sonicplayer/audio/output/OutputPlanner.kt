package dev.bicky.sonicplayer.audio.output

import dev.bicky.sonicplayer.audio.pcm.PcmFormat

data class AudioOutputRequest(val sourceFormat: PcmFormat)

data class OutputPlan(
    val backendId: String,
    val backendType: OutputBackendType,
    val routeId: String?,
    val sourceFormat: PcmFormat,
    val negotiatedFormat: PcmFormat,
    val clockingMode: OutputClockingMode,
    val evidence: List<CapabilityEvidence>,
    val samplePathGuarantee: OutputSamplePathGuarantee = OutputSamplePathGuarantee.UNKNOWN
) {
    init {
        require(backendId.isNotBlank()) { "Backend ID must not be blank." }
        require(sourceFormat == negotiatedFormat) {
            "The initial planner supports exact-format matches only."
        }
        require(evidence.isNotEmpty()) { "An output plan must retain capability evidence." }
    }
}

enum class OutputPlanningFailure { NO_AVAILABLE_BACKEND, NO_EXACT_FORMAT_MATCH }

sealed interface OutputPlanningResult {
    data class Ready(val plan: OutputPlan) : OutputPlanningResult
    data class Unavailable(
        val reason: OutputPlanningFailure,
        val diagnostics: List<String>
    ) : OutputPlanningResult
}

/**
 * Pure planner: no I/O and no invented conversions.
 * Backend preferences are explicit; otherwise discovery order is preserved.
 * Conversion planning will be added separately and must never be an implicit fallback.
 */
object OutputPlanner {
    fun plan(
        request: AudioOutputRequest,
        candidates: List<OutputBackendCapabilities>,
        preferredBackendIds: List<String> = emptyList()
    ): OutputPlanningResult {
        val available = candidates.filter {
            it.availability == OutputBackendAvailability.AVAILABLE
        }

        if (available.isEmpty()) {
            val diagnostics = candidates.map {
                "${it.backendId}: ${it.availability} (${it.unavailableReason ?: "no additional detail"})"
            }
            return OutputPlanningResult.Unavailable(
                reason = OutputPlanningFailure.NO_AVAILABLE_BACKEND,
                diagnostics = diagnostics
            )
        }

        val preferenceOrder = preferredBackendIds
            .withIndex()
            .associate { it.value to it.index }

        val discoveryOrder = candidates
            .mapIndexed { index, capability -> capability.backendId to index }
            .toMap()

        val matches = available.flatMap { capability ->
            capability.supportedProfiles
                .filter { profile -> profile.format == request.sourceFormat }
                .map { profile -> capability to profile }
        }.sortedWith(
            compareBy<Pair<OutputBackendCapabilities, SupportedPcmProfile>>(
                { preferenceOrder[it.first.backendId] ?: Int.MAX_VALUE },
                { discoveryOrder[it.first.backendId] ?: Int.MAX_VALUE }
            )
        )

        val selected = matches.firstOrNull()
            ?: return OutputPlanningResult.Unavailable(
                reason = OutputPlanningFailure.NO_EXACT_FORMAT_MATCH,
                diagnostics = available.map { capability ->
                    val supported = capability.supportedProfiles
                        .map { it.format.toDiagnosticString() }
                        .distinct()
                    "${capability.backendId}: no exact match; advertised=${supported.ifEmpty { listOf("none") }}"
                }
            )

        val (backend, profile) = selected
        return OutputPlanningResult.Ready(
            OutputPlan(
                backendId = backend.backendId,
                backendType = backend.backendType,
                routeId = backend.routeId,
                sourceFormat = request.sourceFormat,
                negotiatedFormat = profile.format,
                clockingMode = profile.clockingMode,
                evidence = backend.evidence + profile.evidence,
                samplePathGuarantee = backend.samplePathGuarantee
            )
        )
    }

    private fun PcmFormat.toDiagnosticString(): String =
        "${sampleRateHz}Hz/${encoding}/${validBitsPerSample}-in-${containerBitsPerSample}/" +
            "${channelLayout.channelCount}ch/${interleaving}"
}
