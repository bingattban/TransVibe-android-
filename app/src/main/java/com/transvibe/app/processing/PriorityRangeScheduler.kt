package com.transvibe.app.processing

/** Half-open interval in media microseconds; silence must also be explicitly proven. */
internal data class MediaTimeRange(val startUs: Long, val endUs: Long) {
    init { require(startUs >= 0L && endUs > startUs) }
    fun contains(positionUs: Long): Boolean = positionUs >= startUs && positionUs < endUs
}

/** Immutable normalized coverage. Callers may add only fully persisted and validated intervals.
 * A distant interval never advances the contiguous prefix across a hole. */
internal class SubtitleIntervalCoverage private constructor(val ranges: List<MediaTimeRange>) {
    val contiguousThroughUs: Long
        get() = ranges.firstOrNull()?.takeIf { it.startUs == 0L }?.endUs ?: 0L

    fun add(range: MediaTimeRange): SubtitleIntervalCoverage {
        val merged = mutableListOf<MediaTimeRange>()
        for (next in (ranges + range).sortedBy { it.startUs }) {
            val last = merged.lastOrNull()
            if (last != null && next.startUs <= last.endUs) {
                merged[merged.lastIndex] = MediaTimeRange(last.startUs, maxOf(last.endUs, next.endUs))
            } else merged.add(next)
        }
        return SubtitleIntervalCoverage(merged.toList())
    }

    fun missingWithin(durationUs: Long): List<MediaTimeRange> {
        require(durationUs >= 0L)
        val missing = mutableListOf<MediaTimeRange>()
        var cursor = 0L
        for (range in ranges) {
            if (cursor >= durationUs || range.startUs >= durationUs) break
            if (range.startUs > cursor) missing.add(MediaTimeRange(cursor, range.startUs))
            cursor = maxOf(cursor, minOf(range.endUs, durationUs))
        }
        if (cursor < durationUs) missing.add(MediaTimeRange(cursor, durationUs))
        return missing
    }

    fun isComplete(durationUs: Long): Boolean = durationUs > 0L && missingWithin(durationUs).isEmpty()

    companion object {
        fun empty(): SubtitleIntervalCoverage = SubtitleIntervalCoverage(emptyList())
        fun fromPrefix(readyThroughUs: Long): SubtitleIntervalCoverage =
            if (readyThroughUs > 0L) empty().add(MediaTimeRange(0L, readyThroughUs)) else empty()
    }
}

internal enum class RangeWorkKind { PRIORITY, FILL_GAP }
internal data class RangeWork(val range: MediaTimeRange, val kind: RangeWorkKind)

/** Planning only. Neither scheduling nor decoding proves completion.
 * After a priority range, callers must give the earliest gap a turn (allowPriority=false).
 * Work remains bounded and must never overlap already proven intervals. */
internal object PriorityRangeScheduler {
    const val MAX_RANGE_US = 20_000_000L
    private const val LEAD_IN_US = 2_000_000L

    fun next(durationUs: Long, coverage: SubtitleIntervalCoverage,
             demandPositionMs: Long?, allowPriority: Boolean): RangeWork? {
        require(durationUs >= 0L)
        val gaps = coverage.missingWithin(durationUs)
        val first = gaps.firstOrNull() ?: return null
        if (allowPriority && demandPositionMs != null && durationUs > 0L) {
            val targetUs = demandPositionMs.coerceIn(0L, (durationUs - 1L) / 1000L) * 1000L
            val requestedGap = gaps.firstOrNull { it.contains(targetUs) }
            if (requestedGap != null) {
                val start = maxOf(requestedGap.startUs, targetUs - LEAD_IN_US)
                if (start > first.startUs) {
                    return RangeWork(bounded(start, requestedGap.endUs), RangeWorkKind.PRIORITY)
                }
            }
        }
        return RangeWork(bounded(first.startUs, first.endUs), RangeWorkKind.FILL_GAP)
    }

    private fun bounded(startUs: Long, gapEndUs: Long): MediaTimeRange =
        MediaTimeRange(startUs, startUs + minOf(MAX_RANGE_US, gapEndUs - startUs))

    /** Only the matching active attempt can request a far-ahead candidate. */
    fun previewPriority(durationUs: Long, published: ProgressivePlayback?,
                        demand: PlaybackDemand?): RangeWork? {
        if (durationUs <= 0L || published == null || demand == null ||
            published.jobId != demand.jobId || !published.running || published.complete ||
            !published.hasCues || demand.positionMs < 0L) return null
        val readyUs = published.readyThroughUs.coerceIn(0L, durationUs)
        val readyMs = readyUs / 1000L
        if (demand.positionMs <= readyMs || demand.positionMs - readyMs <= 30_000L) return null
        return next(durationUs, SubtitleIntervalCoverage.fromPrefix(readyUs),
            demand.positionMs, allowPriority = true)?.takeIf { it.kind == RangeWorkKind.PRIORITY }
    }
}
