package com.transvibe.app.subtitles

import com.transvibe.app.domain.SubtitleCue
import java.util.Locale

/** Pure export formatting. Preserve effective text, stable cue order and
 * valid millisecond intervals; do not edit stored timestamps or transcript. */
internal object SubtitleFileFormatter {
    fun format(cues: List<SubtitleCue>, bilingual: Boolean, vtt: Boolean): String {
        require(cues.isNotEmpty()) { "SUBTITLE_EXPORT_EMPTY" }
        val separator = if (vtt) '.' else ','
        return buildString {
            if (vtt) append("WEBVTT\n\n")
            cues.sortedWith(compareBy<SubtitleCue> { it.startUs }.thenBy { it.endUs })
                .forEachIndexed { index, cue ->
                    require(cue.startUs >= 0 && cue.endUs > cue.startUs) {
                        "SUBTITLE_EXPORT_INVALID_TIME: cue "+(index + 1)
                    }
                    val startMs = cue.startUs / 1000L
                    // Flooring can collapse sub-millisecond cues. Extend only
                    // the serialized end, by at most one millisecond.
                    val endMs = maxOf(cue.endUs / 1000L, startMs + 1L)
                    val translated = clean(cue.effectiveTranslation.orEmpty())
                    val original = clean(cue.effectiveOriginal)
                    val text = if (translated.isNotBlank()) {
                        if (bilingual && original.isNotBlank()) "$translated\n$original" else translated
                    } else original
                    require(text.isNotBlank()) { "SUBTITLE_EXPORT_EMPTY_CUE: cue "+(index + 1) }
                    append(index + 1).append('\n')
                    append(formatMillis(startMs, separator)).append(" --> ")
                    append(formatMillis(endMs, separator)).append('\n')
                    append(if (vtt) escapeVtt(text) else text).append("\n\n")
                }
        }
    }

    // Empty lines delimit subtitle blocks, not text. Keep all nonblank lines.
    private fun clean(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')
            .replace("\u0000", "").split('\n').filter { it.isNotBlank() }.joinToString("\n")

    // WebVTT plain-text payload must not be parsed as tags or cue timing.
    private fun escapeVtt(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun formatMillis(ms: Long, separator: Char): String = String.format(
        Locale.US, "%02d:%02d:%02d%c%03d",
        ms / 3_600_000L, (ms % 3_600_000L) / 60_000L,
        (ms % 60_000L) / 1_000L, separator, ms % 1_000L
    )
}
