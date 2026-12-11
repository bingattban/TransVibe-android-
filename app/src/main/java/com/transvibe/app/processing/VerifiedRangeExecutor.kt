package com.transvibe.app.processing

import com.transvibe.app.domain.AsrEngine
import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.diagnostics.RuntimeDiagnostics
import com.transvibe.app.diagnostics.RuntimeEvent
import com.transvibe.app.domain.AudioSegment
import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.domain.VadEngine
import com.transvibe.app.media.SileroVadEngine
import com.transvibe.app.media.Timebase
import com.transvibe.app.media.VadWindowResult
import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptDao
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.translation.TranslationPipeline
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy
import com.transvibe.app.translation.TranslationSourceSelection
import com.transvibe.app.translation.TranslationFailureDiagnostic
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Process exactly one verified range using caller-owned, already-open engines.
 * The caller must hold the job operation gate and all acquired pack leases until
 * this call returns. No concurrent ASR, engine lifecycle or playback mutations. */
internal class VerifiedRangeExecutor(
    private val asr: AsrEngine,
    private val vad: VadEngine,
    private val pipeline: TranslationPipeline,
    private val acquirePack: suspend (String) -> Unit,
    private val nowMs: () -> Long,
    private val telemetry: ProcessingPerformance? = null,
    private val commit: suspend (JobEntity, MediaTimeRange, List<TranscriptSegmentEntity>, List<TranslationEntity>) -> Unit
) {
    private suspend fun <T> measured(stage: PerformanceStage, block: suspend () -> T): T =
        if (telemetry == null) block() else telemetry.measure(stage, block)

    suspend fun execute(job: JobEntity, profile: ModelProfile, pcm: VerifiedRangePcm,
                        firstSourceIndex: Int): Int {
        val range = pcm.range
        require(profile.modelId == job.actualModelId && profile.profileVersion == job.profileVersion)
        require(asr.engineId == job.actualEngineId && firstSourceIndex >= 0)
        require(pcm.samples16k.isNotEmpty() && pcm.samples16k.size <= ProcessingResourcePolicy.MAX_WINDOW_SAMPLES)
        require(pcm.firstSampleUs >= range.startUs && pcm.firstSampleUs < range.endUs)
        val admission = measured(PerformanceStage.RANGE_VAD) {
            val detected = if (vad is SileroVadEngine) {
                vad.detectWithSource(pcm.samples16k, pcm.firstSampleUs, profile)
            } else VadWindowResult(vad.detectSpeechRegions(pcm.samples16k, pcm.firstSampleUs, profile), false)
            SpeechWindowAdmission.plan(pcm.samples16k, pcm.firstSampleUs, profile.maxChunkDurationMs, detected).also { decision ->
                RuntimeDiagnostics.record(RuntimeEvent.VAD_WINDOW,
                    "job=${RuntimeDiagnostics.job(job.jobId)} phase=verified_ranges startUs=${pcm.firstSampleUs}" +
                        " samples=${pcm.samples16k.size} native=${detected.verifiedNative}" +
                        " reason=${decision.reason.name} regions=${decision.regions.size}", detailedOnly = true)
            }
        }
        // Do not certify a negative heuristic or empty ASR as a proven silent range.
        // Until device tests validate VAD negatives, only digital silence may commit zero rows.
        if (admission.regions.isEmpty()) {
            require(pcm.samples16k.all { it == 0f }) { "RANGE_SILENCE_UNVERIFIED" }
        }
        val segments = mutableListOf<TranscriptSegmentEntity>()
        var index = firstSourceIndex
        val maxSamples = Timebase.microsToSamples(profile.maxChunkDurationMs * 1000L)
            .coerceIn(1L, ProcessingResourcePolicy.MAX_WINDOW_SAMPLES.toLong()).toInt()
        for (region in WhisperSpeechBatching.group(profile.modelId, admission.regions, profile.maxChunkDurationMs, job.sourceLanguageSetting)) {
            val first = Timebase.microsToSamples(region.startUs - pcm.firstSampleUs).toInt()
                .coerceIn(0, pcm.samples16k.size)
            val last = Timebase.microsToSamples(region.endUs - pcm.firstSampleUs).toInt()
                .coerceIn(first, pcm.samples16k.size)
            require(last > first) { "RANGE_EMPTY_SPEECH_SLICE" }
            var offset = first
            while (offset < last) {
                currentCoroutineContext().ensureActive()
                val end = minOf(last, offset + maxSamples)
                val startUs = pcm.firstSampleUs + Timebase.samplesToMicros(offset.toLong())
                val endUs = minOf(range.endUs, pcm.firstSampleUs + Timebase.samplesToMicros(end.toLong()))
                require(index < Int.MAX_VALUE && endUs > startUs)
                val audio = AudioSegment(index, startUs, endUs,
                    pcmSamples = pcm.samples16k.copyOfRange(offset, end), vadConfidence = region.confidence)
                RuntimeDiagnostics.record(RuntimeEvent.ASR_INPUT,
                    "job=${RuntimeDiagnostics.job(job.jobId)} phase=verified_ranges segment=$index" +
                        " startUs=$startUs endUs=$endUs samples=${end - offset}" +
                        " source=${RuntimeDiagnostics.language(job.sourceLanguageSetting)}", detailedOnly = true)
                val result = try {
                    measured(PerformanceStage.RANGE_ASR) { asr.transcribe(audio, job.sourceLanguageSetting).getOrThrow() }
                } finally { audio.close() }
                require(result.engineId == job.actualEngineId && result.modelId == job.actualModelId)
                val words = result.segments.filter { it.text.isNotBlank() }
                RuntimeDiagnostics.record(RuntimeEvent.ASR_RESULT,
                    "job=${RuntimeDiagnostics.job(job.jobId)} phase=verified_ranges segment=$index" +
                        " audioMs=${(endUs - startUs) / 1000L} results=${words.size}" +
                        " inferenceMs=${result.inferenceDurationMs} detected=${RuntimeDiagnostics.language(result.detectedLanguage)}",
                    detailedOnly = true)
                require(words.isNotEmpty()) { "RANGE_ASR_EMPTY" }
                require(words.size <= LiveSubtitleRange.MAX_ROWS - segments.size) { "RANGE_ROW_LIMIT" }
                words.forEachIndexed { order, word ->
                    require(word.startUs >= range.startUs && word.endUs <= range.endUs &&
                        word.endUs > word.startUs && word.engineId == job.actualEngineId &&
                        word.modelId == job.actualModelId) { "RANGE_ASR_TIMESTAMP" }
                    segments.add(TranscriptSegmentEntity(
                        job.jobId + "_" + index + "_" + order, job.jobId, index, order,
                        word.startUs, word.endUs, word.text, word.language, word.engineId, word.modelId))
                }
                index++
                offset = end
            }
        }
        val translations = mutableListOf<TranslationEntity>()
        if (job.targetLanguageSetting == "ar") {
            for (segment in segments) {
                currentCoroutineContext().ensureActive()
                val source = TranslationSourceSelection.resolve(job.sourceLanguageSetting, segment.detectedLanguage)
                val route = TranslationRoutingPolicy.planRoute(source, job.targetLanguageSetting)
                route.requiredPacks.forEach { acquirePack(it) }
                val outcome = measured(PerformanceStage.RANGE_TRANSLATE) {
                    pipeline.translateSegment(segment.segmentId, segment.originalText,
                        source, job.targetLanguageSetting)
                }
                check(outcome.isFullyComplete && outcome.segmentId == segment.segmentId) {
                    "RANGE_TRANSLATION_FAILED: " + TranslationFailureDiagnostic.describe(outcome, route)
                }
                translations.add(TranslationEntity(segment.segmentId, job.jobId, outcome.sourceLang,
                    job.targetLanguageSetting, outcome.englishIntermediate, outcome.finalArabic,
                    outcome.stage1Status.name, outcome.stage2Status.name, nowMs(),
                    TranslationReusePolicy.fingerprint(job, segment, route)))
            }
        }
        RangeCommitPolicy.validate(job, range.startUs, range.endUs, range.endUs, segments, translations)
        currentCoroutineContext().ensureActive()
        measured(PerformanceStage.RANGE_COMMIT) { commit(job, range, segments.toList(), translations.toList()) }
        RuntimeDiagnostics.record(RuntimeEvent.RANGE_COMMITTED,
            "job=${RuntimeDiagnostics.job(job.jobId)} startUs=${range.startUs} endUs=${range.endUs}" +
                " segments=${segments.size} translations=${translations.size}", detailedOnly = true)
        return segments.size
    }

    companion object {
        /** The real Room transaction is the sole persistence path; no progress watermark is updated. */
        fun withDao(asr: AsrEngine, vad: VadEngine, pipeline: TranslationPipeline,
                    acquirePack: suspend (String) -> Unit, nowMs: () -> Long,
                    dao: TranscriptDao, telemetry: ProcessingPerformance? = null): VerifiedRangeExecutor =
            VerifiedRangeExecutor(asr, vad, pipeline, acquirePack, nowMs, telemetry) { job, range, segments, translations ->
                dao.commitVerifiedRange(job.jobId, range.startUs, range.endUs, range.endUs, segments, translations)
            }
    }
}
