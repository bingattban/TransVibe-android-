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
            val text = rec.transcribe(segment.pcmSamples, segment.sampleRateHz).getOrElse {
                return@withContext Result.failure(it)
            }
            val parts = if (text.isBlank()) emptyList() else listOf(
                TranscriptSegment(
                    segmentId = "moon_en_" + segment.index + "_0",
                    sourceIndex = segment.index, startUs = segment.startUs, endUs = segment.endUs,
                    text = text, language = "en", engineId = engineId, modelId = active.modelId
                )
            )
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
