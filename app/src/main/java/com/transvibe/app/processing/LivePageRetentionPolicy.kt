package com.transvibe.app.processing

/** Keep one bounded page while it remains valid and has enough look-ahead.
 * The published coverage remains the authority; cached rows alone never unlock playback. */
internal object LivePageRetentionPolicy {
    private const val REFRESH_LEAD_MS = 5_000L

    fun select(positionMs: Long, published: ProgressivePlayback,
               loaded: ProgressivePlayback?, page: LiveSubtitleRange?): LiveSubtitleRange? {
        val desired = LiveSubtitleRange.forCoverage(positionMs, published) ?: return null
        if (page == null || !ProgressiveSeekPolicy.canUsePage(published, loaded, page, positionMs)) return desired
        // Retain a valid page if the preferred page adds no useful forward coverage.
        // Near its end, refresh only when the new page actually extends the display boundary.
        if (desired.endUs <= page.endUs && desired.readEndUs <= page.readEndUs) return page
        val remainingMs = (page.endUs / 1000L - positionMs).coerceAtLeast(0L)
        return if (remainingMs > REFRESH_LEAD_MS) page else desired
    }
}
