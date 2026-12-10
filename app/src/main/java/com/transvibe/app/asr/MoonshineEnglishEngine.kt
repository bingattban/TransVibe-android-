package com.transvibe.app.asr

import com.transvibe.app.domain.AsrEngine
import com.transvibe.app.domain.AsrResult
import com.transvibe.app.domain.AudioSegment
import com.transvibe.app.domain.ModelDefinition
import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.domain.TranscriptSegment
import com.transvibe.app.models.ModelCatalog
import com.transvibe.app.nativebridge.MoonshineEnglishSession
import java.io.File
import com.transvibe.app.media.Timebase
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.diagnostics.RuntimeEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Dedicated English ASR. Never substitutes for Arabic or Whisper. */
class MoonshineEnglishEngine : AsrEngine {
    override val engineId = "sherpa_moonshine_en"
    private var session: MoonshineEnglishSession? = null
    private var model: ModelDefinition? = null

    override fun supportedCapabilities(model: ModelDefinition): Set<String> = setOf("en")

    override suspend fun open(model: ModelDefinition, installedPath: String, profile: ModelProfile): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (model.modelId != ModelCatalog.MOONSHINE_TINY_EN_ID || profile.modelId != model.modelId) {
                return@withContext Result.failure(IllegalArgumentException("Wrong Moonshine English model/profile"))
            }
            close()
            MoonshineEnglishSession.open(File(installedPath), profile.defaultThreads).map {
                session = it
                this@MoonshineEnglishEngine.model = model
            }
        }

    override suspend fun transcribe(segment: AudioSegment, languageHint: String?): Result<AsrResult> =
        withContext(Dispatchers.Default) {
            if (languageHint != null && languageHint != "auto" && languageHint != "en") {
                return@withContext Result.failure(IllegalArgumentException("Moonshine Tiny English supports English speech only"))
            }
            val rec = session ?: return@withContext Result.failure(IllegalStateException("Moonshine English not opened"))
            val active = model ?: return@withContext Result.failure(IllegalStateException("Moonshine English model missing"))
            val started = System.nanoTime()
            val decoded = try {
                MoonshineEnglishDecodePolicy.decode(segment.pcmSamples, segment.sampleRateHz,
                    onRetry = { samples ->
                        RuntimeDiagnostics.record(RuntimeEvent.MOONSHINE_RETRY,
                            "model=${active.modelId} segment=${segment.index} samples=$samples")
                    }) { samples ->
                    rec.transcribe(samples, segment.sampleRateHz).getOrThrow()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                RuntimeDiagnostics.record(RuntimeEvent.MOONSHINE_FAILURE,
                    "model=${active.modelId} segment=${segment.index} code=${RuntimeDiagnostics.failureCode(e.message)}")
                return@withContext Result.failure(e)
            }
            val parts = decoded.mapIndexed { order, part ->
                val startUs = segment.startUs + Timebase.samplesToMicros(part.firstSample.toLong(), segment.sampleRateHz.toLong())
                val endUs = minOf(segment.endUs, segment.startUs +
                    Timebase.samplesToMicros(part.endSample.toLong(), segment.sampleRateHz.toLong()))
                check(endUs > startUs) { "ASR_MOONSHINE_EN_INVALID_TIMESTAMP" }
                TranscriptSegment(
                    segmentId = "moon_en_" + segment.index + "_" + order,
                    sourceIndex = segment.index, startUs = startUs, endUs = endUs,
                    text = part.text, language = "en", engineId = engineId, modelId = active.modelId
                )
            }
            Result.success(AsrResult(segments = parts, detectedLanguage = "en",
                inferenceDurationMs = (System.nanoTime() - started) / 1_000_000L,
                engineId = engineId, modelId = active.modelId))
        }

    // Native decode cannot be interrupted mid-call; orchestration cancels between chunks.
    override fun cancelActive() {}
    override fun close() {
        val old = session
        session = null
        model = null
        old?.close()
    }
}
