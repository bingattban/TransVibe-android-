package com.transvibe.app

import com.transvibe.app.domain.DecodedAudioFrame
import com.transvibe.app.processing.MediaTimeRange
import com.transvibe.app.processing.VerifiedRangePcmReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VerifiedRangePcmReaderTest {
    private val range = MediaTimeRange(40_000_000L, 40_020_000L)

    private fun frame(pts: Long, rate: Int = 16_000, channels: Int = 1,
                      frames: Int = 160, value: Short = 0) =
        DecodedAudioFrame(pts, rate, channels, ShortArray(frames * channels) { value })

    private fun reject(expected: String, block: suspend () -> Unit) {
        runBlocking {
            try {
                block()
                fail("Invalid range accepted")
            } catch (e: IllegalArgumentException) {
                assertEquals(expected, e.message)
            }
        }
    }

    @Test fun completeSilentRangeIsValidAudioNotEmptyDecode() {
        runBlocking {
            val result = VerifiedRangePcmReader.readFrames(range,
                flowOf(frame(range.startUs), frame(range.startUs + 10_000L)))
            assertEquals(range, result.range)
            assertEquals(range.startUs, result.firstSampleUs)
            assertEquals(320, result.samples16k.size)
            assertTrue(result.samples16k.all { it == 0f })
        }
    }

    @Test fun timestampGapAndOverlapCannotProduceEvidence() {
        reject("RANGE_PCM_DISCONTINUITY") {
            VerifiedRangePcmReader.readFrames(range,
                flowOf(frame(range.startUs), frame(range.startUs + 11_000L)))
        }
        reject("RANGE_PCM_DISCONTINUITY") {
            VerifiedRangePcmReader.readFrames(range,
                flowOf(frame(range.startUs), frame(range.startUs + 9_000L)))
        }
    }

    @Test fun missingStartAndTruncatedTailAreRejected() {
        reject("RANGE_PCM_MISSING_START") {
            VerifiedRangePcmReader.readFrames(range, flowOf(frame(range.startUs + 1_000L)))
        }
        reject("RANGE_PCM_INCOMPLETE") {
            VerifiedRangePcmReader.readFrames(range, flowOf(frame(range.startUs)))
        }
        reject("RANGE_PCM_EMPTY") {
            VerifiedRangePcmReader.readFrames(range, flowOf())
        }
    }

    @Test fun formatChangesAndMalformedStereoAreRejected() {
        reject("RANGE_PCM_FORMAT_CHANGED") {
            VerifiedRangePcmReader.readFrames(range,
                flowOf(frame(range.startUs), frame(range.startUs + 10_000L, channels = 2)))
        }
        reject("RANGE_PCM_FRAME_INVALID") {
            VerifiedRangePcmReader.readFrames(range, flowOf(
                DecodedAudioFrame(range.startUs, 16_000, 2, shortArrayOf(1))))
        }
    }

    @Test fun resamples48kStereoWithoutChangingDuration() {
        runBlocking {
            val result = VerifiedRangePcmReader.readFrames(range, flowOf(
                frame(range.startUs, 48_000, 2, 480, 8192),
                frame(range.startUs + 10_000L, 48_000, 2, 480, 8192)))
            assertEquals(320, result.samples16k.size)
            assertTrue(result.samples16k.all { it == 0.25f })
        }
    }

    @Test fun cancellationAndDecodeFailureNeverReturnEvidence() {
        runBlocking {
            try {
                VerifiedRangePcmReader.readFrames(range, flow {
                    emit(frame(range.startUs))
                    throw CancellationException("cancel")
                })
                fail("Cancelled range accepted")
            } catch (_: CancellationException) { }
            try {
                VerifiedRangePcmReader.readFrames(range, flow {
                    emit(frame(range.startUs))
                    error("decode failure")
                })
                fail("Failed decode accepted")
            } catch (e: IllegalStateException) {
                assertEquals("decode failure", e.message)
            }
        }
    }

    @Test fun exactMaximumRangeRemainsWithinPcmBudget() {
        runBlocking {
            val longRange = MediaTimeRange(1_000_000L, 21_000_000L)
            val result = VerifiedRangePcmReader.readFrames(longRange, flow {
                repeat(20) { i -> emit(frame(longRange.startUs + i * 1_000_000L, frames = 16_000)) }
            })
            assertEquals(320_000, result.samples16k.size)
        }
    }
}
