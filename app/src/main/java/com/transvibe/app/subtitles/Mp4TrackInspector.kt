package com.transvibe.app.subtitles

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object Mp4TrackInspector {
    suspend fun source(context: Context, uri: Uri): Mp4TrackSummary =
        inspect { setDataSource(context, uri, null) }

    suspend fun output(file: File): Mp4TrackSummary =
        inspect { setDataSource(file.absolutePath) }

    private suspend fun inspect(open: MediaExtractor.() -> Unit): Mp4TrackSummary =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            try {
                extractor.open()
                var video = 0
                var audio = 0
                var videoSamples = 0
                var audioSamples = 0
                var maxVideoDurationUs: Long? = null
                var maxAudioDurationUs: Long? = null
                for (track in 0 until extractor.trackCount) {
                    ensureActive()
                    val format = extractor.getTrackFormat(track)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    val isVideo = mime.startsWith("video/")
                    val isAudio = mime.startsWith("audio/")
                    if (!isVideo && !isAudio) continue
                    if (isVideo) video++ else audio++
                    val duration = if (format.containsKey(MediaFormat.KEY_DURATION))
                        format.getLong(MediaFormat.KEY_DURATION).takeIf { it > 0L } else null
                    extractor.selectTrack(track)
                    try {
                        extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                        if (extractor.sampleTrackIndex == track && extractor.sampleTime >= 0L) {
                            if (isVideo) {
                                videoSamples++
                                if (duration != null) maxVideoDurationUs = maxOf(maxVideoDurationUs ?: 0L, duration)
                            } else {
                                audioSamples++
                                if (duration != null) maxAudioDurationUs = maxOf(maxAudioDurationUs ?: 0L, duration)
                            }
                        }
                    } finally {
                        extractor.unselectTrack(track)
                    }
                }
                Mp4TrackSummary(video, audio, videoSamples, audioSamples,
                    maxVideoDurationUs, maxAudioDurationUs)
            } finally {
                extractor.release()
            }
        }
}
