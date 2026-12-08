package com.transvibe.app.subtitles

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlaySettings

/**
 * Let Android shape Arabic and mixed-direction runs in logical text order.
 * Cache only the current cue; do not accumulate one bitmap per subtitle.
 */
@UnstableApi
internal class BidiSubtitleBitmapOverlay(private val timeline: BurnInTimeline) : BitmapOverlay() {
    private var bounds: BurnInLayoutBounds? = null
    private var lastText: String? = null
    private var lastBitmap: Bitmap? = null
    private val transparent by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
    private val visible = OverlaySettings.Builder().setBackgroundFrameAnchor(0f, -0.48f).build()
    private val hidden = OverlaySettings.Builder().setAlphaScale(0f).build()

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        bounds = BurnInLayoutBounds.forFrame(videoSize.width, videoSize.height)
        lastText = null
        lastBitmap = null
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val text = timeline.textAt(presentationTimeUs) ?: return transparent
        if (text == lastText) lastBitmap?.let { return it }
        val frame = checkNotNull(bounds) { "MP4_OVERLAY_NOT_CONFIGURED" }
        val innerWidth = frame.widthPx - 2 * frame.paddingPx
        val innerHeight = frame.maxHeightPx - 2 * frame.paddingPx
        check(innerWidth > 0 && innerHeight > 0) { "MP4_OVERLAY_FRAME_TOO_SMALL" }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT
        }
        var fitted: StaticLayout? = null
        for (size in frame.preferredTextPx downTo frame.minimumTextPx) {
            paint.textSize = size.toFloat()
            val candidate = StaticLayout.Builder.obtain(text, 0, text.length, paint, innerWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                .setIncludePad(true)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .build()
            if (candidate.height <= innerHeight &&
                (0 until candidate.lineCount).all { candidate.getLineWidth(it) <= innerWidth + 1f }) {
                fitted = candidate
                break
            }
        }
        // No ellipsis, substring or silent loss of text when it cannot fit.
        val layout = checkNotNull(fitted) { "MP4_SUBTITLE_DOES_NOT_FIT" }
        val bitmap = Bitmap.createBitmap(frame.widthPx, layout.height + 2 * frame.paddingPx,
            Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.argb(200, 0, 0, 0))
        canvas.translate(frame.paddingPx.toFloat(), frame.paddingPx.toFloat())
        layout.draw(canvas)
        lastText = text
        lastBitmap = bitmap
        return bitmap
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (timeline.textAt(presentationTimeUs) == null) hidden else visible
}
