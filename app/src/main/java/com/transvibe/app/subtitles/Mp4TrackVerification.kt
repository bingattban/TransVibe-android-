package com.transvibe.app.subtitles

/** Metadata and first-sample checks, not a full decode or visual acceptance. */
internal data class Mp4TrackSummary(
    val videoTracks: Int,
    val audioTracks: Int,
    val videoTracksWithSamples: Int,
    val audioTracksWithSamples: Int,
    val maxVideoDurationUs: Long? = null,
    val maxAudioDurationUs: Long? = null
) {
    init {
        require(videoTracks >= 0 && audioTracks >= 0)
        require(videoTracksWithSamples in 0..videoTracks)
        require(audioTracksWithSamples in 0..audioTracks)
        require(maxVideoDurationUs == null || maxVideoDurationUs > 0L)
        require(maxAudioDurationUs == null || maxAudioDurationUs > 0L)
    }
}

internal object Mp4TrackVerification {
    fun requireVideoSource(source: Mp4TrackSummary) {
        require(source.videoTracksWithSamples > 0) { "MP4_SOURCE_HAS_NO_VIDEO_SAMPLE" }
    }

    fun requireOutput(source: Mp4TrackSummary, output: Mp4TrackSummary) {
        requireVideoSource(source)
        check(output.videoTracksWithSamples > 0) { "MP4_OUTPUT_HAS_NO_VIDEO_SAMPLE" }
        if (source.audioTracksWithSamples > 0) {
            check(output.audioTracksWithSamples > 0) { "MP4_OUTPUT_MISSING_AUDIO" }
        }
    }
}
