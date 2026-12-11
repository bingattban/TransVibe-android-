package com.transvibe.app.translation

import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.TranslationResult
import kotlinx.coroutines.withTimeoutOrNull
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.diagnostics.RuntimeEvent

data class StagedTranslationOutcome(
    val segmentId: String,
    val sourceLang: String,
    val englishIntermediate: String?,
    val finalArabic: String?,
    val stage1Status: TranslationStageStatus,
    val stage2Status: TranslationStageStatus,
    val errorMessage: String? = null
) {
    val isFullyComplete: Boolean
        get() = errorMessage == null && !finalArabic.isNullOrBlank() &&
            (stage1Status == TranslationStageStatus.COMPLETED || stage1Status == TranslationStageStatus.NOT_REQUIRED) &&
            (stage2Status == TranslationStageStatus.COMPLETED || stage2Status == TranslationStageStatus.NOT_REQUIRED)
}

/**
 * Executes explicit 1-stage (en -> ar) or 2-stage (src -> en -> ar) translation.
 * Preserves Stage 1 English intermediate text if Stage 2 fails so retries do not repeat Stage 1 or ASR.
 */
class TranslationPipeline(private val engine: TranslationEngine, private val clockNs: () -> Long = System::nanoTime) {
    // Never download language packs silently while video processing is active.
    // Cache readiness for one sequential translation pipeline/job.
    private val readyPairs = mutableSetOf<Pair<String, String>>()
    private data class MemoKey(val source: String, val target: String, val text: String)
    private val memo = BoundedTranslationCache<MemoKey, String>(128)
    var cacheHits: Int = 0
        private set
    var engineCalls: Int = 0
        private set

    private val reviewStats = TranslationReviewStats()
    internal fun qualityFields(): String = reviewStats.fields()

    private var packCheckNs = 0L
    private var stage1Ns = 0L
    private var stage2Ns = 0L
    private var packChecks = 0
    private var stage1Calls = 0
    private var stage2Calls = 0

    // Cumulative per pipeline, including failed/cancelled work. No text or IDs.
    internal fun timingFields(): String =
        "packChecks=$packChecks packCheckMs=${packCheckNs / 1_000_000L}" +
            " stage1Calls=$stage1Calls stage1EngineMs=${stage1Ns / 1_000_000L}" +
            " stage2Calls=$stage2Calls stage2EngineMs=${stage2Ns / 1_000_000L}"

    private var diagnosticJob: String? = null
    private var diagnosticPhase = "stored_pass"
    private var diagnosticStep = 0L

    internal fun attachDiagnostics(jobId: String, phase: String) {
        require(phase in setOf("stored_pass", "progressive", "verified_ranges"))
        diagnosticJob = RuntimeDiagnostics.job(jobId)
        diagnosticPhase = phase
    }

    private suspend fun boundedTranslate(
        segmentId: String, text: String, source: String, target: String
    ): Result<TranslationResult> {
        val job = diagnosticJob ?: return translateInternal(segmentId, text, source, target)
        val step = ++diagnosticStep
        val started = clockNs()
        val previousChecks = packChecks
        val previousCalls = engineCalls
        val previousHits = cacheHits
        var status = "THROWN"
        var code = "UNKNOWN"
        try {
            val result = translateInternal(segmentId, text, source, target)
            status = if (result.isSuccess) "COMPLETED" else "FAILED"
            code = if (result.isSuccess) "NONE" else TranslationFailureDiagnostic.code(result.exceptionOrNull()?.message)
            return result
        } catch (ce: kotlinx.coroutines.CancellationException) {
            status = "CANCELLED"
            code = "CANCELLED"
            throw ce
        } finally {
            RuntimeDiagnostics.record(RuntimeEvent.TRANSLATION_STEP,
                "job=$job phase=$diagnosticPhase step=$step" +
                    " source=${RuntimeDiagnostics.language(source)} target=${RuntimeDiagnostics.language(target)}" +
                    " outcome=$status code=$code elapsedMs=${(clockNs() - started).coerceAtLeast(0L) / 1_000_000L}" +
                    " packChecks=${packChecks - previousChecks} engineCalls=${engineCalls - previousCalls}" +
                    " cacheHits=${cacheHits - previousHits}", detailedOnly = true)
        }
    }

    private suspend fun translateInternal(
        segmentId: String, text: String, source: String, target: String
    ): Result<TranslationResult> {
        val pair = source to target
        if (pair !in readyPairs) {
            val packStarted = clockNs()
            packChecks++
            val ready = try {
                withTimeoutOrNull(10_000L) { engine.isPackInstalled(source, target) }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                return Result.failure(IllegalStateException("TRANSLATION_PACK_CHECK_FAILED: ${t.message}", t))
            } finally {
                packCheckNs += (clockNs() - packStarted).coerceAtLeast(0L)
            }
            if (ready == null) {
                return Result.failure(IllegalStateException("TRANSLATION_PACK_CHECK_TIMEOUT: $source->$target"))
            }
            if (!ready) {
                return Result.failure(IllegalStateException(
                    "TRANSLATION_PACK_MISSING: $source->$target. Download the offline pack in Translation Packs first."
                ))
            }
            readyPairs.add(pair)
        }
        // Exact input and language pair only; do not normalize or concatenate cues.
        // Keep this cache inside one pipeline/job and never retain oversized text.
        val key = MemoKey(source, target, text)
        if (text.length <= 2048) {
            memo.get(key)?.let { cached ->
                cacheHits++
                return Result.success(TranslationResult(segmentId, cached, source, target, 0L))
            }
        }
        engineCalls++
        val engineStarted = clockNs()
        if (target == "en") stage1Calls++ else stage2Calls++
        return try {
            val result = withTimeoutOrNull(60_000L) { engine.translate(segmentId, text, source, target) }
                ?: Result.failure(IllegalStateException("TRANSLATION_TIMEOUT: $source->$target after 60 seconds"))
            // A TranslationEngine may return cancellation as Result.failure instead of throwing.
            // Preserve coroutine cancellation; never persist it as a translation-stage failure.
            (result.exceptionOrNull() as? kotlinx.coroutines.CancellationException)?.let { throw it }
            val translated = result.getOrNull()
            if (translated != null) {
                if (translated.segmentId != segmentId || translated.sourceLanguage != source ||
                    translated.targetLanguage != target || translated.translatedText.isBlank()) {
                    return Result.failure(IllegalStateException("TRANSLATION_INVALID_RESULT: $source->$target"))
                }
                val output = translated.translatedText
                if (text.length <= 2048 && output.length <= 2048 && output.isNotBlank()) {
                    memo.getOrCreate(key) { output }
                }
            }
            result
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("TRANSLATION_ENGINE_FAILURE: $source->$target: ${t.message}", t))
        } finally {
            val elapsed = (clockNs() - engineStarted).coerceAtLeast(0L)
            if (target == "en") stage1Ns += elapsed else stage2Ns += elapsed
        }
    }

    suspend fun translateSegment(
        segmentId: String,
        originalText: String,
        sourceLang: String?,
        targetLang: String = "ar",
        existingEnglishIntermediate: String? = null
    ): StagedTranslationOutcome {
        val plan = TranslationRoutingPolicy.planRoute(sourceLang, targetLang)
        return when (plan.kind) {
            TranslationRouteKind.UNSUPPORTED -> StagedTranslationOutcome(
                segmentId = segmentId,
                sourceLang = plan.sourceLang,
                englishIntermediate = existingEnglishIntermediate,
                finalArabic = null,
                stage1Status = TranslationStageStatus.FAILED,
                stage2Status = TranslationStageStatus.PENDING,
                errorMessage = "UNSUPPORTED_LANGUAGE_ROUTE: Cannot translate from '${plan.sourceLang}'"
            )

            TranslationRouteKind.PRESERVE_ARABIC_TRANSCRIPT -> StagedTranslationOutcome(
                segmentId = segmentId,
                sourceLang = "ar",
                englishIntermediate = null,
                finalArabic = originalText,
                stage1Status = TranslationStageStatus.NOT_REQUIRED,
                stage2Status = TranslationStageStatus.NOT_REQUIRED
            )

            TranslationRouteKind.DIRECT_EN_TO_AR -> {
                val res = boundedTranslate(segmentId, originalText, "en", "ar")
                res.fold(
                    onSuccess = { tr ->
                        StagedTranslationOutcome(
                            segmentId = segmentId,
                            sourceLang = "en",
                            englishIntermediate = originalText,
                            finalArabic = tr.translatedText,
                            stage1Status = TranslationStageStatus.NOT_REQUIRED,
                            stage2Status = TranslationStageStatus.COMPLETED
                        )
                    },
                    onFailure = { err ->
                        StagedTranslationOutcome(
                            segmentId = segmentId,
                            sourceLang = "en",
                            englishIntermediate = originalText,
                            finalArabic = null,
                            stage1Status = TranslationStageStatus.NOT_REQUIRED,
                            stage2Status = TranslationStageStatus.FAILED,
                            errorMessage = err.message
                        )
                    }
                )
            }

            TranslationRouteKind.TWO_STAGE_VIA_ENGLISH -> {
                val englishText = if (!existingEnglishIntermediate.isNullOrBlank()) {
                    existingEnglishIntermediate
                } else {
                    val stage1 = boundedTranslate("${segmentId}_s1", originalText, plan.sourceLang, "en")
                    stage1.getOrElse { err ->
                        return StagedTranslationOutcome(
                            segmentId = segmentId,
                            sourceLang = plan.sourceLang,
                            englishIntermediate = null,
                            finalArabic = null,
                            stage1Status = TranslationStageStatus.FAILED,
                            stage2Status = TranslationStageStatus.PENDING,
                            errorMessage = "Stage 1 (${plan.sourceLang}->en) failed: ${err.message}"
                        ).also { reviewStats.record(originalText, it.finalArabic, targetLang) }
                    }.translatedText
                }

                val stage2 = boundedTranslate("${segmentId}_s2", englishText, "en", "ar")
                stage2.fold(
                    onSuccess = { tr ->
                        StagedTranslationOutcome(
                            segmentId = segmentId,
                            sourceLang = plan.sourceLang,
                            englishIntermediate = englishText,
                            finalArabic = tr.translatedText,
                            stage1Status = TranslationStageStatus.COMPLETED,
                            stage2Status = TranslationStageStatus.COMPLETED
                        )
                    },
                    onFailure = { err ->
                        StagedTranslationOutcome(
                            segmentId = segmentId,
                            sourceLang = plan.sourceLang,
                            englishIntermediate = englishText,
                            finalArabic = null,
                            stage1Status = TranslationStageStatus.COMPLETED,
                            stage2Status = TranslationStageStatus.FAILED,
                            errorMessage = "Stage 2 (en->ar) failed: ${err.message}"
                        )
                    }
                )
            }
        }.also { reviewStats.record(originalText, it.finalArabic, targetLang) }
    }
}
