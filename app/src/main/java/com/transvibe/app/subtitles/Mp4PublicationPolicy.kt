package com.transvibe.app.subtitles

internal object Mp4PublicationPolicy {
    fun filename(mediaTitle: String): String =
        SubtitleExportFileName.fromMediaTitle(mediaTitle, asVtt = false)
            .removeSuffix(".srt") + "-translated.mp4"

    fun requireNewDestination(source: String, target: String, initialSize: Long) {
        require(source.isNotBlank() && target.isNotBlank() && source != target) {
            "MP4_SOURCE_DESTINATION_CONFLICT"
        }
        // Fail closed for unknown size, existing data or non-seekable providers.
        require(initialSize == 0L) { "MP4_DESTINATION_NOT_EMPTY_OR_UNVERIFIABLE" }
    }

    fun requireComplete(expected: Long, copied: Long, stored: Long) {
        check(expected > 0L && copied == expected && stored == expected) {
            "MP4_INCOMPLETE_PUBLICATION"
        }
    }
}
