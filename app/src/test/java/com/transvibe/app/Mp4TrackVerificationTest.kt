package com.transvibe.app

import com.transvibe.app.subtitles.Mp4TrackSummary
import com.transvibe.app.subtitles.Mp4TrackVerification
import org.junit.Test

class Mp4TrackVerificationTest {
    private val av = Mp4TrackSummary(1, 1, 1, 1)
    private val silent = Mp4TrackSummary(1, 0, 1, 0)

    @Test fun acceptsVideoWithAudioAndSilentVideo() {
        Mp4TrackVerification.requireOutput(av, av)
        Mp4TrackVerification.requireOutput(silent, silent)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsAudioOnlySource() {
        Mp4TrackVerification.requireVideoSource(Mp4TrackSummary(0, 1, 0, 1))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsVideoTrackWithNoSamples() {
        Mp4TrackVerification.requireOutput(av, Mp4TrackSummary(1, 1, 0, 1))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMissingAudioSamplesWhenSourceHasAudio() {
        Mp4TrackVerification.requireOutput(av, Mp4TrackSummary(1, 1, 1, 0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsImpossibleTrackCounts() {
        Mp4TrackSummary(1, 0, 2, 0)
    }
}
