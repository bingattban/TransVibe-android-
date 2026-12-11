package com.transvibe.app.diagnostics

import java.util.Locale
import kotlinx.coroutines.CancellationException

internal enum class PerformanceStage { INSPECT, MODEL_OPEN, STREAM, ASR, TRANSLATE, VERIFIED_RANGES, PACK_PREFLIGHT, PRODUCER, DECODE, RESAMPLE, VAD, ASR_PERSIST, FINALIZE, CLEANUP, RANGE_DECODE, RANGE_RESAMPLE, RANGE_VAD, RANGE_ASR, RANGE_TRANSLATE, RANGE_COMMIT }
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
    private data class StageStats(var calls: Long = 0, var minMs: Long = Long.MAX_VALUE,
        var maxMs: Long = 0, var returned: Long = 0, var thrown: Long = 0,
        var cancelled: Long = 0, var observed: Long = 0)
    private enum class Observation { RETURNED, THROWN, CANCELLED, OBSERVED }
    private val stageStats = mutableMapOf<PerformanceStage, StageStats>()
    private var lastSample: Long? = null
    private var sampledPss: Long? = null
    private var sampledThermal: Int? = null
    private var samples = 0
    private var audioMs = 0L
    private var retry = false
    private var pcmPeak = 0
    private var pcmRemaining = 0
    private var attempts = 0
    private var asrInputMeasuredCalls = 0L
    private var asrInputAudioUs = 0L
    private var asrInputShortCalls = 0L
    private var asrInputMaxUs = 0L
    private var firstPlayableMs: Long? = null
    private var priorityRanges = 0L
    private var gapRanges = 0L
    private var committedRangeUs = 0L

    @Synchronized
    fun recordCommittedRange(priority: Boolean, durationUs: Long) {
        require(durationUs > 0L)
        if (priority) priorityRanges++ else gapRanges++
        committedRangeUs += durationUs
    }

    /** Submitted sequential ASR audio, including repeated/overlapping and cancelled calls.
     * Counts samples, not unique media coverage; independent-range work is separate. */
    @Synchronized
    fun recordAsrInput(sampleCount: Int, sampleRateHz: Int) {
        if (sampleCount <= 0 || sampleRateHz <= 0) return
        val durationUs = sampleCount.toLong() * 1_000_000L / sampleRateHz
        if (durationUs <= 0L) return
        asrInputMeasuredCalls++
        asrInputAudioUs += durationUs
        if (durationUs < 1_000_000L) asrInputShortCalls++
        asrInputMaxUs = maxOf(asrInputMaxUs, durationUs)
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
        recordElapsed(stage, elapsed)
    }

    @Synchronized
    fun recordElapsed(stage: PerformanceStage, elapsedMs: Long) {
        observe(stage, elapsedMs, Observation.OBSERVED)
    }

    @Synchronized
    private fun observe(stage: PerformanceStage, elapsedMs: Long, observation: Observation) {
        val ms = elapsedMs.coerceAtLeast(0L)
        stages[stage] = (stages[stage] ?: 0L) + ms
        val stats = stageStats.getOrPut(stage) { StageStats() }
        stats.calls++
        stats.minMs = minOf(stats.minMs, ms)
        stats.maxMs = maxOf(stats.maxMs, ms)
        when (observation) {
            Observation.RETURNED -> stats.returned++
            Observation.THROWN -> stats.thrown++
            Observation.CANCELLED -> stats.cancelled++
            Observation.OBSERVED -> stats.observed++
        }
        if (stage == PerformanceStage.ASR) attempts++
    }

    suspend fun <T> measure(stage: PerformanceStage, block: suspend () -> T): T {
        val start = now()
        var observation = Observation.THROWN
        try {
            return block().also { observation = Observation.RETURNED }
        } catch (ce: CancellationException) {
            observation = Observation.CANCELLED
            throw ce
        } finally {
            observe(stage, now() - start, observation)
        }
    }

    /** RETURNED describes control flow, not success of a Result-valued operation. */
    @Synchronized
    fun stageDetails(): List<String> = PerformanceStage.entries.map { stage ->
        val stats = stageStats[stage]
        "stage=${stage.name} calls=${stats?.calls ?: 0} totalMs=${stages[stage] ?: "NA"}" +
            " minMs=${stats?.minMs ?: "NA"} maxMs=${stats?.maxMs ?: "NA"}" +
            " returned=${stats?.returned ?: 0} thrown=${stats?.thrown ?: 0}" +
            " cancelled=${stats?.cancelled ?: 0} observed=${stats?.observed ?: 0}"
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
            " packPreflightMs=${duration(PerformanceStage.PACK_PREFLIGHT)} producerWallMs=${duration(PerformanceStage.PRODUCER)}" +
            " decodeActiveMs=${duration(PerformanceStage.DECODE)} resampleMs=${duration(PerformanceStage.RESAMPLE)} vadMs=${duration(PerformanceStage.VAD)}" +
            " asrPersistMs=${duration(PerformanceStage.ASR_PERSIST)} finalizeMs=${duration(PerformanceStage.FINALIZE)} cleanupMs=${duration(PerformanceStage.CLEANUP)}" +
            " sampledPssMaxKb=${sampledPss ?: "NA"} sampledThermalMax=${sampledThermal ?: "NA"} samples=$samples" +
            " pcmPeakBytes=$pcmPeak pcmRemainingBytes=$pcmRemaining fullJobRtf=$rtf" +
            " firstPlayableMs=" + (firstPlayableMs?.toString() ?: "NA") +
            " verifiedRangeWallMs=${duration(PerformanceStage.VERIFIED_RANGES)}" +
            " rangeDecodeActiveMs=${duration(PerformanceStage.RANGE_DECODE)} rangeResampleMs=${duration(PerformanceStage.RANGE_RESAMPLE)}" +
            " rangeVadMs=${duration(PerformanceStage.RANGE_VAD)} rangeAsrMs=${duration(PerformanceStage.RANGE_ASR)}" +
            " rangeTranslateMs=${duration(PerformanceStage.RANGE_TRANSLATE)} rangeCommitMs=${duration(PerformanceStage.RANGE_COMMIT)}" +
            " priorityRanges=$priorityRanges gapRanges=$gapRanges committedRangeUs=$committedRangeUs" +
            " asrInputMeasuredCalls=$asrInputMeasuredCalls" +
            " asrInputAudioUs=${if (asrInputMeasuredCalls > 0L) asrInputAudioUs.toString() else "NA"}" +
            " asrInputShortCalls=${if (asrInputMeasuredCalls > 0L) asrInputShortCalls.toString() else "NA"}" +
            " asrInputMaxUs=${if (asrInputMeasuredCalls > 0L) asrInputMaxUs.toString() else "NA"}"
    }
}
