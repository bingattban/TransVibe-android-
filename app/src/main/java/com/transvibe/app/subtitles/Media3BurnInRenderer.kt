package com.transvibe.app.subtitles

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import com.transvibe.app.domain.SubtitleCue
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Candidate on-device renderer. Not exposed to production UI until real-device
 * codec, subtitle layout, audio retention and SAF publication are verified.
 * Caller owns the returned cache file and must delete it after publication.
 */
@UnstableApi
internal class Media3BurnInRenderer(context: Context) {
    private val app = context.applicationContext
    private val lock = Mutex()

    data class Output(val file: File, val measurements: BurnInMeasurements)

    suspend fun render(uri: Uri, durationUs: Long, cues: List<SubtitleCue>): Output =
        lock.withLock {
            val snapshot = cues.toList()
            require(uri.scheme in setOf("content", "file")) { "MP4_LOCAL_MEDIA_REQUIRED" }
            require(VideoBurnInPreflight.rejection("render", "render", "render",
                uri.toString(), durationUs, true, snapshot) == null) { "MP4_INVALID_INPUT" }
            val sourceTracks = Mp4TrackInspector.source(app, uri)
            Mp4TrackVerification.requireVideoSource(sourceTracks)
            val timeline = BurnInTimeline(snapshot)
            val temp = File.createTempFile("burn-in-", ".mp4", app.cacheDir)
            var keep = false
            try {
                val start = SystemClock.elapsedRealtime()
                val before = usedHeap()
                val pssBefore = withContext(Dispatchers.IO) { processPssKiB() }
                withContext(Dispatchers.Main.immediate) {
                    val visible = OverlaySettings.Builder()
                        .setBackgroundFrameAnchor(0f, -0.75f).build()
                    val hidden = OverlaySettings.Builder().setAlphaScale(0f).build()
                    val overlay = object : TextOverlay() {
                        private var lastText: String? = null
                        private var lastSpan: SpannableString? = null
                        override fun getText(presentationTimeUs: Long): SpannableString {
                            val text = timeline.textAt(presentationTimeUs)
                            if (lastSpan != null && text == lastText) return checkNotNull(lastSpan)
                            return SpannableString(text ?: " ").apply {
                                setSpan(AbsoluteSizeSpan(32), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                setSpan(ForegroundColorSpan(Color.WHITE), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                setSpan(BackgroundColorSpan(Color.BLACK), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }.also { lastText = text; lastSpan = it }
                        }
                        override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
                            if (timeline.textAt(presentationTimeUs) == null) hidden else visible
                    }
                    val edited = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                        .setEffects(Effects(emptyList(), listOf(OverlayEffect(ImmutableList.of<TextureOverlay>(overlay)))))
                        .build()
                    var transformer: Transformer? = null
                    var completed = false
                    try {
                        suspendCancellableCoroutine<Unit> { continuation ->
                            val listener = object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    if (continuation.isActive) continuation.resume(Unit)
                                }
                                override fun onError(composition: Composition, exportResult: ExportResult,
                                                     exportException: ExportException) {
                                    if (continuation.isActive) continuation.resumeWithException(exportException)
                                }
                            }
                            transformer = Transformer.Builder(app)
                                .setVideoMimeType(MimeTypes.VIDEO_H264)
                                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                                .addListener(listener).build()
                            // Transformer owns the output path; do not pre-create the muxer file.
                            check(temp.delete()) { "MP4_TEMP_PATH_UNAVAILABLE" }
                            checkNotNull(transformer).start(edited, temp.absolutePath)
                        }
                        completed = true
                    } finally {
                        // Same application looper as start; also covers coroutine cancellation.
                        if (!completed) transformer?.cancel()
                    }
                }
                check(temp.isFile && temp.length() > 0L) { "MP4_EMPTY_OUTPUT" }
                val outputTracks = Mp4TrackInspector.output(temp)
                Mp4TrackVerification.requireOutput(sourceTracks, outputTracks)
                val timing = Mp4TimingObservation(sourceTracks.maxVideoDurationUs,
                    outputTracks.maxVideoDurationUs, sourceTracks.maxAudioDurationUs,
                    outputTracks.maxAudioDurationUs)
                val pssAfter = withContext(Dispatchers.IO) { processPssKiB() }
                val result = Output(temp, BurnInMeasurements(
                    SystemClock.elapsedRealtime() - start, durationUs,
                    before, usedHeap(), temp.length(),
                    pssBeforeKiB = pssBefore, pssAfterKiB = pssAfter, timing = timing
                ))
                keep = true
                result
            } finally {
                if (!keep) temp.delete()
            }
        }

    private fun processPssKiB(): Long? =
        runCatching { android.os.Debug.getPss() }.getOrNull()?.takeIf { it > 0L }

    private fun usedHeap(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
}
