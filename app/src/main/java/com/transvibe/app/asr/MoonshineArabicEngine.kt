package com.transvibe.app.asr

import com.transvibe.app.domain.AsrEngine
import com.transvibe.app.domain.AsrResult
import com.transvibe.app.domain.AudioSegment
import com.transvibe.app.domain.ModelDefinition
import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.domain.TranscriptSegment
import com.transvibe.app.nativebridge.SherpaNativeBridge
import com.transvibe.app.media.Timebase
import android.util.Log
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.diagnostics.RuntimeEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dedicated adapter for moonshine-base-ar.zip via pinned Sherpa-ONNX runtime.
 * Arabic ONLY. Never silently falls back to Whisper.
 */
class MoonshineArabicEngine : AsrEngine {
    override val engineId: String = "sherpa_moonshine_ar"
    private var activeModel: ModelDefinition? = null
    private var session: SherpaNativeBridge.Session? = null

    override fun supportedCapabilities(model: ModelDefinition): Set<String> = setOf("ar")

    override suspend fun open(
        model: ModelDefinition,
        installedPath: String,
        profile: ModelProfile
    ): Result<Unit> = withContext(Dispatchers.IO) {
        close()
        if (model.engineType != com.transvibe.app.domain.EngineType.SHERPA_MOONSHINE_AR || profile.modelId != model.modelId) {
            return@withContext Result.failure(IllegalArgumentException("Wrong Moonshine Arabic model/profile"))
        }
        SherpaNativeBridge.openSession(installedPath, true, profile.defaultThreads, "ar").map {
            session = it
            activeModel = model
        }
    }

    override suspend fun transcribe(
        segment: AudioSegment,
        languageHint: String?
    ): Result<AsrResult> = withContext(Dispatchers.Default) {
        val model = activeModel ?: return@withContext Result.failure(IllegalStateException("MoonshineArabicEngine not opened"))
        val recognizer = session ?: return@withContext Result.failure(IllegalStateException("Moonshine Arabic session missing"))

        if (languageHint != null && languageHint != "auto" && languageHint != "ar") {
            return@withContext Result.failure(
                IllegalArgumentException("Moonshine Base Arabic supports Arabic speech only")
            )
        }
        val startMs = System.currentTimeMillis()
        try {
            val parts = MoonshineArabicDecodePolicy.decode(
                segment.pcmSamples, segment.sampleRateHz,
                onRetry = { samples ->
                    Log.w("TransVibeASR", "ASR_MOONSHINE_AR_RETRY: samples=$samples")
                    RuntimeDiagnostics.record(RuntimeEvent.MOONSHINE_RETRY, "samples=$samples")
                }
            ) { samples ->
                recognizer.transcribe(samples, segment.sampleRateHz).getOrThrow().text
            }
            val segments = parts.mapIndexed { order, part ->
                val startUs = segment.startUs + Timebase.samplesToMicros(part.firstSample.toLong(), segment.sampleRateHz.toLong())
                val endUs = minOf(segment.endUs, segment.startUs +
                    Timebase.samplesToMicros(part.endSample.toLong(), segment.sampleRateHz.toLong()))
                check(startUs < endUs) { "ASR_MOONSHINE_AR_INVALID_TIMESTAMP" }
                TranscriptSegment(
                    segmentId = "moon_${segment.index}_$order",
                    sourceIndex = segment.index,
                    startUs = startUs,
                    endUs = endUs,
                    text = part.text,
                    language = "ar",
                    engineId = engineId,
                    modelId = model.modelId
                )
            }
            Result.success(AsrResult(
                segments = segments,
                detectedLanguage = "ar",
                inferenceDurationMs = System.currentTimeMillis() - startMs,
                engineId = engineId,
                modelId = model.modelId
            ))
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            // Do not log the raw native exception or transcript.
            Log.w("TransVibeASR", if (e.message?.startsWith("ASR_MOONSHINE_AR_EMPTY_RESULT:") == true)
                "ASR_MOONSHINE_AR_EMPTY_RESULT" else "ASR_MOONSHINE_AR_DECODE_FAILED")
            RuntimeDiagnostics.record(RuntimeEvent.MOONSHINE_FAILURE,
                "code=" + if (e.message?.startsWith("ASR_MOONSHINE_AR_EMPTY_RESULT:") == true)
                    "ASR_MOONSHINE_AR_EMPTY_RESULT" else "ASR_MOONSHINE_AR_DECODE_FAILED")
            Result.failure(e)
        }
    }

    override fun cancelActive() {}

    override fun close() {
        val old = session
        session = null
        activeModel = null
        old?.close()
    }
}
