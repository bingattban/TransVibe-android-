package com.transvibe.app.subtitles

import com.transvibe.app.domain.SubtitleCue

/** Immutable export snapshot; never observes another job's mutable UI state. */
internal class BurnInTimeline(cues: List<SubtitleCue>) {
    private val index = SavedCueIndex(cues.toList())
    fun textAt(timeUs: Long): String? = index.find(timeUs)?.let {
        it.effectiveTranslation?.takeIf(String::isNotBlank) ?: it.effectiveOriginal
    }?.takeIf(String::isNotBlank)
}

/** Resource observations, not a claim of peak memory or battery consumption. */
internal data class BurnInMeasurements(
    val elapsedMs: Long,
    val mediaDurationUs: Long,
    val heapBeforeBytes: Long,
    val heapAfterBytes: Long,
    val outputBytes: Long,
    val pssBeforeKiB: Long? = null,
    val pssAfterKiB: Long? = null,
    val timing: Mp4TimingObservation? = null
) {
    val realTimeFactor: Double
        get() = elapsedMs.toDouble() * 1000.0 / mediaDurationUs
    init {
        require(elapsedMs >= 0 && mediaDurationUs > 0 &&
            heapBeforeBytes >= 0 && heapAfterBytes >= 0 && outputBytes > 0)
        require(pssBeforeKiB == null || pssBeforeKiB > 0)
        require(pssAfterKiB == null || pssAfterKiB > 0)
    }
}
