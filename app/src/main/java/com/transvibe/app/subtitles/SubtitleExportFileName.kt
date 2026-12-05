package com.transvibe.app.subtitles

/** Use the original media display name, not its URI, job ID, model or language.
 * Preserve the stem, including internal dots and Unicode. SAF owns collision handling. */
internal object SubtitleExportFileName {
    private val mediaExtensions = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "qt", "wmv", "asf",
        "flv", "f4v", "3gp", "3g2", "mpeg", "mpg", "mpe", "m2v", "mpv",
        "ts", "mts", "m2ts", "vob", "ogv", "rm", "rmvb", "divx", "mxf",
        "mp3", "m4a", "aac", "wav", "flac", "ogg", "oga", "opus", "amr", "wma", "aiff", "ac3"
    )

    fun fromMediaTitle(mediaTitle: String, asVtt: Boolean): String {
        // A provider-supplied display name must remain a single safe filename.
        val safe = mediaTitle.map { c ->
            if (c == '/' || c == '\\' || c.isISOControl()) '_' else c
        }.joinToString("")
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0 && safe.substring(dot + 1).lowercase(java.util.Locale.ROOT) in mediaExtensions) {
            safe.substring(0, dot)
        } else safe
        val name = stem.takeUnless { it.isBlank() || it == "." || it == ".." } ?: "video"
        return name + if (asVtt) ".vtt" else ".srt"
    }
}
