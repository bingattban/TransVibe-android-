package com.transvibe.app.media

import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.domain.TranscriptSegment

/**
 * Merges overlap-aware ASR segments into monotonic, non-overlapping cues
 * without erasing genuine repeated speech.
 */
object BoundaryReconciler {

    fun reconcile(segments: List<TranscriptSegment>, totalDurationUs: Long): List<SubtitleCue> {
        if (segments.isEmpty()) return emptyList()
        val sorted = segments
            .filter { it.text.isNotBlank() }
            .sortedWith(compareBy<TranscriptSegment> { it.startUs }.thenBy { it.endUs })

        val cues = mutableListOf<SubtitleCue>()
        var previousSegment: TranscriptSegment? = null
        for ((idx, seg) in sorted.withIndex()) {
            var startUs = Timebase.clampToDuration(seg.startUs, totalDurationUs)
            val endUs = Timebase.clampToDuration(seg.endUs, totalDurationUs)
            if (endUs <= startUs) continue

            val prev = cues.lastOrNull()
            if (prev != null && startUs < prev.endUs) {
                val overlapUs = prev.endUs - startUs
                val previous = previousSegment
                if (previous != null && BoundaryDuplicatePolicy.isDuplicate(previous, seg, overlapUs)) {
                    // Retain the first cue ID/text/translation source, but recover its
                    // otherwise lost tail only until the next distinct cue starts.
                    val nextStart = sorted.getOrNull(idx + 1)?.let {
                        Timebase.clampToDuration(it.startUs, totalDurationUs)
                    } ?: totalDurationUs
                    val safeEnd = maxOf(prev.endUs, minOf(endUs, nextStart))
                    cues[cues.lastIndex] = prev.copy(endUs = safeEnd)
                    continue
                }
                startUs = prev.endUs
                if (endUs <= startUs) continue
            }

            cues.add(
                SubtitleCue(
                    cueId = "cue_${seg.segmentId}_$idx",
                    sourceSegmentIds = listOf(seg.segmentId),
                    startUs = startUs,
                    endUs = endUs,
                    originalText = seg.text.trim(),
                    translatedText = null,
                    modelId = seg.modelId,
                    engineId = seg.engineId
                )
            )
            previousSegment = seg
        }
        return cues
    }
}
