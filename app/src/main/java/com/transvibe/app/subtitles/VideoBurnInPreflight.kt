package com.transvibe.app.subtitles

import com.transvibe.app.domain.SubtitleCue

/** Pure input validation for a future verified MP4 rendering backend.
 * No file creation, command execution or implied export success. */
internal object VideoBurnInPreflight {
    fun rejection(
        requestedJobId: String,
        loadedJobId: String?,
        activeJobId: String?,
        mediaUri: String?,
        durationUs: Long,
        completed: Boolean,
        cues: List<SubtitleCue>
    ): String? {
        if (requestedJobId.isBlank() || requestedJobId != loadedJobId || requestedJobId != activeJobId)
            return "MP4_JOB_MISMATCH"
        if (mediaUri.isNullOrBlank() || durationUs <= 0L) return "MP4_MEDIA_UNAVAILABLE"
        if (!completed) return "MP4_JOB_NOT_COMPLETED"
        if (cues.isEmpty()) return "MP4_NO_SUBTITLES"
        if (cues.any { it.startUs < 0L || it.endUs <= it.startUs || it.endUs > durationUs ||
                (it.effectiveTranslation ?: it.effectiveOriginal).isBlank() })
            return "MP4_INVALID_SUBTITLES"
        return null
    }
}
