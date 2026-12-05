package com.transvibe.app.processing

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.persistence.VerifiedSubtitleRangeEntity
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy

/** Validates the proposed write, not the codec itself. The future executor
 * must prove complete decoded/processed coverage (including silence). */
internal object RangeCommitPolicy {
    fun validate(job: JobEntity, startUs: Long, endUs: Long, processedThroughUs: Long,
                 segments: List<TranscriptSegmentEntity>,
                 translations: List<TranslationEntity>): VerifiedSubtitleRangeEntity {
        require(startUs >= 0L && endUs > startUs && endUs <= job.durationUs)
        require(endUs - startUs <= PriorityRangeScheduler.MAX_RANGE_US)
        require(processedThroughUs == endUs) { "RANGE_NOT_FULLY_PROCESSED" }
        require(startUs >= (job.liveReadyThroughUs ?: 0L)) { "RANGE_OVERLAPS_PREFIX" }
        require(segments.size <= LiveSubtitleRange.MAX_ROWS)
        require(segments.map { it.segmentId }.toSet().size == segments.size)
        require(segments.all {
            it.jobId == job.jobId && it.modelId == job.actualModelId &&
                it.engineId == job.actualEngineId && it.startUs >= startUs &&
                it.endUs > it.startUs && it.endUs <= endUs && it.originalText.isNotBlank()
        }) { "RANGE_SEGMENT_INVALID" }
        if (job.targetLanguageSetting == "ar") {
            val byId = translations.associateBy { it.segmentId }
            require(translations.size == segments.size && byId.size == segments.size)
            require(segments.all { segment ->
                val source = segment.detectedLanguage?.takeIf { it != "unknown" && it != "auto" }
                    ?: job.sourceLanguageSetting.takeIf { it != "unknown" && it != "auto" }
                val route = TranslationRoutingPolicy.planRoute(source, job.targetLanguageSetting)
                TranslationReusePolicy.completed(byId[segment.segmentId], segment, route,
                    TranslationReusePolicy.fingerprint(job, segment, route))
            }) { "RANGE_TRANSLATION_INVALID" }
        } else require(translations.isEmpty())
        return VerifiedSubtitleRangeEntity(job.jobId, startUs, endUs, job.targetLanguageSetting, segments.size)
    }
}
