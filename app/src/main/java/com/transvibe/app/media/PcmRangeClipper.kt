package com.transvibe.app.media

import com.transvibe.app.domain.DecodedAudioFrame

/** Half-open media-time range. Keep complete interleaved sample frames, never
 * individual channel samples. The bound is at sample precision, not codec-frame precision. */
internal object PcmRangeClipper {
    fun clip(frame: DecodedAudioFrame, startUs: Long, endUs: Long? = null): DecodedAudioFrame? {
        require(startUs >= 0L && (endUs == null || endUs > startUs))
        require(frame.ptsUs >= 0L && frame.sampleRateHz > 0 && frame.channelCount > 0)
        require(frame.pcm16.size % frame.channelCount == 0) { "PCM_CHANNEL_ALIGNMENT" }
        val count = frame.pcm16.size / frame.channelCount
        if (count == 0) return null

        // Avoid overflow for distant seeks. Only multiply a duration within one PCM buffer.
        fun indexAtOrAfter(boundUs: Long): Int {
            if (boundUs <= frame.ptsUs) return 0
            val delta = boundUs - frame.ptsUs
            val rate = frame.sampleRateHz.toLong()
            val durationCeil = (count.toLong() * 1_000_000L + rate - 1L) / rate
            if (delta >= durationCeil) return count
            return ((delta * rate + 999_999L) / 1_000_000L).coerceAtMost(count.toLong()).toInt()
        }

        val first = indexAtOrAfter(startUs)
        val last = endUs?.let { indexAtOrAfter(it) } ?: count
        if (first >= last) return null
        if (first == 0 && last == count) return frame
        val offsetUs = Timebase.samplesToMicros(first.toLong(), frame.sampleRateHz.toLong())
        return frame.copy(
            ptsUs = frame.ptsUs + offsetUs,
            pcm16 = frame.pcm16.copyOfRange(first * frame.channelCount, last * frame.channelCount)
        )
    }
}
