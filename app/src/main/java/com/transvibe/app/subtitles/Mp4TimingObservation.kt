package com.transvibe.app.subtitles

/** Container metadata observation only; cannot prove audible/visual synchronization. */
internal data class Mp4TimingObservation(
    val sourceVideoUs: Long?,
    val outputVideoUs: Long?,
    val sourceAudioUs: Long?,
    val outputAudioUs: Long?
) {
    val videoDeltaUs: Long? get() = delta(sourceVideoUs, outputVideoUs)
    val audioDeltaUs: Long? get() = delta(sourceAudioUs, outputAudioUs)
    val outputTrackDurationGapUs: Long? get() = delta(outputVideoUs, outputAudioUs)

    private fun delta(before: Long?, after: Long?): Long? =
        if (before != null && after != null && before > 0 && after > 0) after - before else null
}
