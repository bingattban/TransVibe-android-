package com.transvibe.app.asr

import com.transvibe.app.nativebridge.NativeWhisperSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Tiny-only candidate: retry a disputed automatic language with two independent
 * automatic decodes. Never relabel old text or force a guessed language.
 * A failed or disagreeing retry retains the original result for normal recovery. */
internal object WhisperAutoLanguageRecovery {
    suspend fun recover(
        samples: FloatArray, sampleRateHz: Int, languageHint: String?,
        supported: Set<String>, original: Array<NativeWhisperSegment>,
        onRetry: (Boolean) -> Unit = {},
        recognizeAuto: (FloatArray) -> Array<NativeWhisperSegment>
    ): Array<NativeWhisperSegment> {
        if (languageHint != null && languageHint != "auto") return original
        if (sampleRateHz != 16_000 || samples.size !in 128_000..320_000) return original
        val allowed = supported - "auto"
        val originalLanguages = original.filter { it.text.isNotBlank() }.map { it.detectedLanguage }.toSet()
        if (originalLanguages.size != 1 || originalLanguages.single() in allowed) return original
        // Split on a whole-millisecond boundary, keeping all original samples.
        val mid = (samples.size / 32) * 16
        val chunks = listOf(0 to mid, mid to samples.size)
        val recovered = mutableListOf<NativeWhisperSegment>()
        for ((first, end) in chunks) {
            currentCoroutineContext().ensureActive()
            val result = try {
                recognizeAuto(samples.copyOfRange(first, end))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                onRetry(false)
                return original
            }
            currentCoroutineContext().ensureActive()
            val durationMs = (end - first).toLong() / 16L
            if (result.isEmpty() || result.any {
                    it.text.isBlank() || it.detectedLanguage !in allowed ||
                    it.startMs < 0L || it.endMs <= it.startMs || it.endMs > durationMs
                }) {
                onRetry(false)
                return original
            }
            val offsetMs = first.toLong() / 16L
            recovered.addAll(result.map { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) })
        }
        if (recovered.map { it.detectedLanguage }.toSet().size != 1) {
            onRetry(false)
            return original
        }
        onRetry(true)
        return recovered.toTypedArray()
    }
}
