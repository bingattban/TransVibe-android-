package com.transvibe.app.translation

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import java.security.MessageDigest

/** Local provenance only. Never log the input or its digest. Old rows lacking
 * a digest remain readable, but cannot skip a fresh translation. */
internal object TranslationReusePolicy {
    fun fingerprint(job: JobEntity?, segment: TranscriptSegmentEntity, route: TranslationRoutePlan): String? {
        if (job == null || job.jobId != segment.jobId || segment.modelId != job.actualModelId ||
            segment.engineId != job.actualEngineId || job.modelSha256.isNullOrBlank() ||
            route.kind == TranslationRouteKind.UNSUPPORTED) return null
        val digest = MessageDigest.getInstance("SHA-256")
        // Length framing prevents ambiguous concatenation. Bump the policy
        // identifier whenever the translation route/output semantics change.
        for (part in listOf("translation-v1", job.jobId, job.mediaFingerprint,
            job.selectedAudioTrackIndex.toString(), job.actualModelId, job.modelSha256.orEmpty(),
            job.preprocessingVersion.toString(), job.profileVersion.toString(),
            job.sourceLanguageSetting, segment.segmentId, segment.engineId, segment.modelId,
            segment.startUs.toString(), segment.endUs.toString(), segment.originalText,
            route.sourceLang, route.targetLang, route.kind.name)) {
            val bytes = part.toByteArray(Charsets.UTF_8)
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun matches(row: TranslationEntity?, segment: TranscriptSegmentEntity,
                        route: TranslationRoutePlan, fingerprint: String?): Boolean =
        row != null && fingerprint != null && row.inputFingerprint == fingerprint &&
            row.jobId == segment.jobId && row.segmentId == segment.segmentId &&
            row.sourceLanguage == route.sourceLang && row.targetLanguage == route.targetLang

    fun completed(row: TranslationEntity?, segment: TranscriptSegmentEntity,
                  route: TranslationRoutePlan, fingerprint: String?): Boolean {
        if (!matches(row, segment, route, fingerprint) || row == null || row.translatedText.isNullOrBlank()) return false
        val notRequired = TranslationStageStatus.NOT_REQUIRED.name
        val done = TranslationStageStatus.COMPLETED.name
        return when (route.kind) {
            TranslationRouteKind.PRESERVE_ARABIC_TRANSCRIPT ->
                row.stage1Status == notRequired && row.stage2Status == notRequired &&
                    row.translatedText == segment.originalText
            TranslationRouteKind.DIRECT_EN_TO_AR ->
                row.stage1Status == notRequired && row.stage2Status == done &&
                    row.englishIntermediateText == segment.originalText
            TranslationRouteKind.TWO_STAGE_VIA_ENGLISH ->
                row.stage1Status == done && row.stage2Status == done &&
                    !row.englishIntermediateText.isNullOrBlank()
            TranslationRouteKind.UNSUPPORTED -> false
        }
    }

    fun intermediate(row: TranslationEntity?, segment: TranscriptSegmentEntity,
                     route: TranslationRoutePlan, fingerprint: String?): String? {
        if (!matches(row, segment, route, fingerprint) || row == null ||
            route.kind != TranslationRouteKind.TWO_STAGE_VIA_ENGLISH ||
            row.stage1Status != TranslationStageStatus.COMPLETED.name) return null
        return row.englishIntermediateText?.takeIf { it.isNotBlank() }
    }
}
