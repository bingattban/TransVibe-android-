package com.transvibe.app

import com.transvibe.app.nativebridge.RecognizerBackend
import com.transvibe.app.nativebridge.ReusableRecognizerSession
import org.junit.Assert.*
import org.junit.Test

class ReusableRecognizerSessionTest {
    private class Backend : RecognizerBackend<String, Int, String> {
        var creates = 0
        var accepts = 0
        var decodes = 0
        var streamReleases = 0
        var recognizerReleases = 0
        var failDecode = false
        var failAccept = false
        override fun createStream(recognizer: String): Int {
            assertEquals("job-model", recognizer)
            return ++creates
        }
        override fun accept(stream: Int, samples: FloatArray, sampleRate: Int) {
            accepts++
            if (failAccept) error("accept failed")
        }
        override fun decode(recognizer: String, stream: Int): String {
            decodes++
            if (failDecode) error("decode failed")
            return "result-$stream"
        }
        override fun releaseStream(stream: Int) { streamReleases++ }
        override fun releaseRecognizer(recognizer: String) { recognizerReleases++ }
    }

    @Test fun reusesOneRecognizerAndReleasesEveryStream() {
        val backend = Backend()
        val session = ReusableRecognizerSession("job-model", backend)
        repeat(100) { n ->
            assertEquals("result-" + (n + 1), session.transcribe(FloatArray(1600), 16000))
        }
        assertEquals(100, backend.creates)
        assertEquals(100, backend.streamReleases)
        assertEquals(0, backend.recognizerReleases)
        session.close()
        session.close()
        assertEquals(1, backend.recognizerReleases)
        assertTrue(runCatching { session.transcribe(FloatArray(1600), 16000) }.isFailure)
    }

    @Test fun failedDecodeReleasesStreamAndAllowsClose() {
        val backend = Backend().apply { failDecode = true }
        val session = ReusableRecognizerSession("job-model", backend)
        assertTrue(runCatching { session.transcribe(FloatArray(1600), 16000) }.isFailure)
        assertEquals(1, backend.streamReleases)
        session.close()
        assertEquals(1, backend.recognizerReleases)
    }

    @Test fun failedAcceptReleasesStreamWithoutDecoding() {
        val backend = Backend().apply { failAccept = true }
        val session = ReusableRecognizerSession("job-model", backend)
        assertTrue(runCatching { session.transcribe(FloatArray(1600), 16000) }.isFailure)
        assertEquals(1, backend.streamReleases)
        assertEquals(0, backend.decodes)
        session.close()
        assertEquals(1, backend.recognizerReleases)
    }

    @Test fun invalidPcmNeverAllocatesNativeStream() {
        val backend = Backend()
        val session = ReusableRecognizerSession("job-model", backend)
        assertTrue(runCatching { session.transcribe(FloatArray(0), 16000) }.isFailure)
        assertTrue(runCatching { session.transcribe(FloatArray(1600), 8000) }.isFailure)
        assertEquals(0, backend.creates)
        session.close()
    }
}
