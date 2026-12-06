package com.transvibe.app.diagnostics

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.takeWhile

/** Collect only the required mono 16 kHz samples, without decoding an entire movie
 * or boxing each sample. Ending collection cancels upstream and releases the decoder. */
internal suspend fun <T> collectBenchmarkPcm(
    frames: Flow<T>, maxSamples: Int = 16_000 * 30, resample: (T) -> FloatArray
): FloatArray {
    require(maxSamples in 1..480_000)
    val buffer = FloatArray(maxSamples)
    var count = 0
    frames.takeWhile { frame ->
        val samples = resample(frame)
        val n = minOf(samples.size, buffer.size - count)
        samples.copyInto(buffer, count, 0, n)
        count += n
        count < buffer.size
    }.collect()
    return if (count == buffer.size) buffer else buffer.copyOf(count)
}
