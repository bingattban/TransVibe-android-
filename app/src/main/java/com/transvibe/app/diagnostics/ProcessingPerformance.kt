package com.transvibe.app.diagnostics

import java.util.Locale

internal enum class PerformanceStage { INSPECT, MODEL_OPEN, STREAM, ASR, TRANSLATE, VERIFIED_RANGES }
internal enum class PerformanceOutcome { COMPLETED, FAILED, CANCELLED }

/** Attempt-local telemetry; no audio, filenames, paths or transcript text.
 * STREAM contains overlapping decoding, VAD, ASR and persistence; never add ASR to it.
 * Samples are observations, not continuous process peak measurements. */
internal class ProcessingPerformance(
    private val clockMs: () -> Long,
    private val pssKb: () -> Long?,
    private val thermal: () -> Int?
) {
    private val started = clockMs()
    private val stages = mutableMapOf<PerformanceStage, Long>()
    private var lastSample: Long? = null
    private var sampledPss: Long? = null
    private var sampledThermal: Int? = null
    private var samples = 0
    private var audioMs = 0L
    private var retry = false
    private var pcmPeak = 0
    private var pcmRemaining = 0
    private var attempts = 0
    private var firstPlayableMs: Long? = null
    private var priorityRanges = 0L
    private var gapRanges = 0L
    private var committedRangeUs = 0L
    private var inputCalls = 0L
    private var inputSamples = 0L
    private var inputWallMs = 0L
    private var shortCalls = 0L
    private var shortWallMs = 0L
    private var rangeAsrCalls = 0L
    private var rangeAsrWallMs = 0L
    private var failedInputCalls = 0L
    private var maxInputWallMs = 0L

    @Synchronized
    fun recordCommittedRange(priority: Boolean, durationUs: Long) {
        require(durationUs > 0L)
        if (priority) priorityRanges++ else gapRanges++
        committedRangeUs += durationUs
    }

    /** Numeric call statistics for both ASR paths, including interrupted calls.
     * A normal return is not proof of nonempty or correct recognized text. */
    suspend fun <T> measureAsrInput(samples16k: Int, independent: Boolean, block: suspend () -> T): T {
        val start = now()
        var returned = false
        try {
            return block().also { returned = true }
        } finally {
            recordAsrInput(samples16k, independent, returned, (now() - start).coerceAtLeast(0L))
        }
    }

    @Synchronized
    private fun recordAsrInput(samples16k: Int, independent: Boolean, returned: Boolean, elapsed: Long) {
        inputCalls++
        inputSamples += samples16k.coerceAtLeast(0).toLong()
        inputWallMs += elapsed
        maxInputWallMs = maxOf(maxInputWallMs, elapsed)
        if (samples16k < 64_000) {
            shortCalls++
            shortWallMs += elapsed
        }
        if (independent) {
            rangeAsrCalls++
            rangeAsrWallMs += elapsed
        }
        if (!returned) failedInputCalls++
    }

    fun now(): Long = clockMs()

    /** Time from orchestrator attempt start to persisted playable prefix, not user tap. */
    @Synchronized
    fun recordFirstPlayable() {
        if (firstPlayableMs == null) firstPlayableMs = (clockMs() - started).coerceAtLeast(0L)
    }

    @Synchronized
    fun record(stage: PerformanceStage, sinceMs: Long) {
        val elapsed = (clockMs() - sinceMs).coerceAtLeast(0L)
        stages[stage] = (stages[stage] ?: 0L) + elapsed
        if (stage == PerformanceStage.ASR) attempts++
    }

    suspend fun <T> measure(stage: PerformanceStage, block: suspend () -> T): T {
        val start = now()
        try { return block() } finally { record(stage, start) }
    }

    @Synchronized
    fun setInput(durationMs: Long, isRetry: Boolean) {
        audioMs = durationMs.coerceAtLeast(0L)
        retry = isRetry
    }

    @Synchronized
    fun recordPcm(peak: Int, remaining: Int) {
        pcmPeak = peak.coerceAtLeast(0)
        pcmRemaining = remaining.coerceAtLeast(0)
    }

    @Synchronized
    fun sample(force: Boolean = false) {
        val now = clockMs()
        if (!force && lastSample?.let { now - it < 5_000L } == true) return
        lastSample = now
        samples++
        runCatching { pssKb() }.getOrNull()?.takeIf { it > 0L }?.let {
            sampledPss = maxOf(sampledPss ?: it, it)
        }
        runCatching { thermal() }.getOrNull()?.takeIf { it in 0..6 }?.let {
            sampledThermal = maxOf(sampledThermal ?: it, it)
        }
    }

    @Synchronized
    fun summary(outcome: PerformanceOutcome): String {
        val wall = (clockMs() - started).coerceAtLeast(0L)
        val rtf = if (outcome == PerformanceOutcome.COMPLETED && !retry && audioMs > 0L && wall > 0L) {
            String.format(Locale.ROOT, "%.4f", wall.toDouble() / audioMs)
        } else "NA"
        fun duration(stage: PerformanceStage) = stages[stage]?.toString() ?: "NA"
        return "schema=1 outcome=${outcome.name} retry=$retry audioMs=$audioMs wallMs=$wall" +
            " inspectMs=${duration(PerformanceStage.INSPECT)} modelOpenMs=${duration(PerformanceStage.MODEL_OPEN)}" +
            " streamWallMs=${duration(PerformanceStage.STREAM)} asrCallWallMs=${duration(PerformanceStage.ASR)}" +
            " asrAttempts=$attempts translationWallMs=${duration(PerformanceStage.TRANSLATE)}" +
            " sampledPssMaxKb=${sampledPss ?: "NA"} sampledThermalMax=${sampledThermal ?: "NA"} samples=$samples" +
            " pcmPeakBytes=$pcmPeak pcmRemainingBytes=$pcmRemaining fullJobRtf=$rtf" +
            " firstPlayableMs=" + (firstPlayableMs?.toString() ?: "NA") +
            " verifiedRangeWallMs=${duration(PerformanceStage.VERIFIED_RANGES)}" +
            " priorityRanges=$priorityRanges gapRanges=$gapRanges committedRangeUs=$committedRangeUs" +
            " asrInputCalls=$inputCalls asrInputSamples=$inputSamples asrInputWallMs=$inputWallMs" +
            " asrShortCalls=$shortCalls asrShortWallMs=$shortWallMs" +
            " rangeAsrCalls=$rangeAsrCalls rangeAsrWallMs=$rangeAsrWallMs" +
            " asrFailedInputCalls=$failedInputCalls asrMaxInputWallMs=$maxInputWallMs"
    }
}
