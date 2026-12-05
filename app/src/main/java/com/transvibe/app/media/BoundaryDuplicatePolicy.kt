package com.transvibe.app.media

import com.transvibe.app.domain.TranscriptSegment

/** Conservative whole-phrase matching. Never strip a partial prefix or change
 * the persisted translation text: a source/target pair must stay intact. */
internal object BoundaryDuplicatePolicy {
    private val whitespace = Regex("[\\s\\p{Z}]+")
    private const val MAX_OVERLAP_US = 1_500_000L

    fun isDuplicate(previous: TranscriptSegment, current: TranscriptSegment, overlapUs: Long): Boolean {
        if (overlapUs !in 1L..MAX_OVERLAP_US ||
            previous.sourceIndex == current.sourceIndex ||
            previous.segmentId == current.segmentId ||
            previous.modelId != current.modelId || previous.engineId != current.engineId ||
            previous.language != current.language ||
            current.startUs < previous.startUs || current.startUs >= previous.endUs) return false
        val first = whitespace.replace(previous.text.trim(), " ")
        val second = whitespace.replace(current.text.trim(), " ")
        // A single repeated word may be real speech. Keep it instead of guessing.
        return first.isNotBlank() && first.contains(' ') && first == second
    }
}
