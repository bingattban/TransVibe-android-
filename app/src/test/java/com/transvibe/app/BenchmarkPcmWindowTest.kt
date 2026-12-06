package com.transvibe.app

import com.transvibe.app.diagnostics.collectBenchmarkPcm
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class BenchmarkPcmWindowTest {
    @Test fun stopsDecodingAfterWindowAndClosesUpstream() = runTest {
        var emitted = 0
        var closed = false
        val source = flow {
            try {
                repeat(100) {
                    emitted++
                    emit(floatArrayOf(1f, 2f, 3f))
                }
            } finally { closed = true }
        }
        val result = collectBenchmarkPcm(source, 5) { it }
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 1f, 2f), result, 0f)
        assertEquals(2, emitted)
        assertTrue(closed)
    }

    @Test fun shorterAudioIsNotPaddedWithSilence() = runTest {
        val result = collectBenchmarkPcm(flowOf(floatArrayOf(0.25f), floatArrayOf(-0.5f)), 5) { it }
        assertArrayEquals(floatArrayOf(0.25f, -0.5f), result, 0f)
    }

    @Test fun emptyAudioStaysEmpty() = runTest {
        assertTrue(collectBenchmarkPcm(flowOf(FloatArray(0)), 5) { it }.isEmpty())
    }
}
