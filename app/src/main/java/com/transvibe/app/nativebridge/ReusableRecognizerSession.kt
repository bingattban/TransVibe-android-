package com.transvibe.app.nativebridge

/** One recognizer per job, one stream per segment. A failed decode must still
 * release its stream. Close serializes against decode and is idempotent. */
internal interface RecognizerBackend<R : Any, S : Any, T> {
    fun createStream(recognizer: R): S
    fun accept(stream: S, samples: FloatArray, sampleRate: Int)
    fun decode(recognizer: R, stream: S): T
    fun releaseStream(stream: S)
    fun releaseRecognizer(recognizer: R)
}

internal class ReusableRecognizerSession<R : Any, S : Any, T>(
    recognizer: R,
    private val backend: RecognizerBackend<R, S, T>
) : AutoCloseable {
    private var active: R? = recognizer

    @Synchronized
    fun transcribe(samples: FloatArray, sampleRate: Int): T {
        require(samples.isNotEmpty() && sampleRate == 16_000)
        val rec = checkNotNull(active) { "Recognizer session closed" }
        val stream = backend.createStream(rec)
        try {
            backend.accept(stream, samples, sampleRate)
            return backend.decode(rec, stream)
        } finally {
            backend.releaseStream(stream)
        }
    }

    @Synchronized
    override fun close() {
        val rec = active ?: return
        active = null
        backend.releaseRecognizer(rec)
    }
}
