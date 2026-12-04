package com.transvibe.app.processing

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy

/** Never infer translated coverage from an ASR checkpoint or legacy rows. */
internal object LiveRecoveryPolicy {
    fun restore(job: JobEntity, targetLang: String, durationUs: Long,
                segments: List<TranscriptSegmentEntity>,
                translations: List<TranslationEntity>): ProgressivePlayback? {
        val ready = job.liveReadyThroughUs ?: return null
        if (job.targetLanguageSetting != targetLang || durationUs != job.durationUs ||
            ready <= 0L || ready > durationUs) return null
        val prefix = segments.filter { it.startUs < ready && it.originalText.isNotBlank() }
        if (prefix.isEmpty() || prefix.any {
                it.jobId != job.jobId || it.startUs < 0L || it.endUs <= it.startUs ||
                    it.endUs > ready || it.modelId != job.actualModelId || it.engineId != job.actualEngineId
            }) return null
        if (targetLang == "ar") {
            val byId = translations.associateBy { it.segmentId }
            if (!prefix.all { segment ->
                    val source = segment.detectedLanguage?.takeIf { it != "unknown" && it != "auto" }
                        ?: job.sourceLanguageSetting.takeIf { it != "unknown" && it != "auto" }
                    val route = TranslationRoutingPolicy.planRoute(source, targetLang)
                    TranslationReusePolicy.completed(byId[segment.segmentId], segment, route,
                        TranslationReusePolicy.fingerprint(job, segment, route))
                }) return null
        }
        return ProgressivePlayback(job.jobId, readyThroughUs = ready, hasCues = true)
    }
}
