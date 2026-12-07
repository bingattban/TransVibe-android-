package com.transvibe.app.subtitles

import com.transvibe.app.domain.SubtitleCue

/** Saved preview retains the original inclusive-end, first-match semantics.
 * Fast path is used only for valid, chronologically ordered, strictly disjoint cues.
 * Legacy or edited overlapping/unordered cues keep the original lookup behavior. */
internal class SavedCueIndex(private val cues: List<SubtitleCue>) {
    private val searchable = cues.indices.all { i ->
        val cue = cues[i]
        cue.endUs >= cue.startUs && (i == 0 || cues[i - 1].endUs < cue.startUs)
    }

    fun find(positionUs: Long): SubtitleCue? {
        if (!searchable) return cues.firstOrNull { positionUs in it.startUs..it.endUs }
        var low = 0
        var high = cues.lastIndex
        while (low <= high) {
            val mid = low + (high - low) / 2
            val cue = cues[mid]
            when {
                positionUs < cue.startUs -> high = mid - 1
                positionUs > cue.endUs -> low = mid + 1
                else -> return cue
            }
        }
        return null
    }
}
