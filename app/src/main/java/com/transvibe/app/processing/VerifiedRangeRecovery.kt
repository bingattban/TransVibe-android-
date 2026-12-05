package com.transvibe.app.processing

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.persistence.VerifiedSubtitleRangeEntity

/** A single database snapshot, not a claim that arbitrary stored rows prove decoded audio. */
data class RangeRecoverySnapshot(
    val job: JobEntity,
    val receipts: List<VerifiedSubtitleRangeEntity>,
    val segments: List<TranscriptSegmentEntity>,
    val translations: List<TranslationEntity>
)

/** Reconstruct only previously committed ranges, rejecting any orphan/crossing rows.
 * Caller must first check media fingerprint, track, model SHA and profile against actual input. */
internal object VerifiedRangeRecovery {
    fun restore(job: JobEntity, snapshot: RangeRecoverySnapshot): SubtitleIntervalCoverage {
        require(job == snapshot.job) { "RANGE_RECOVERY_JOB_CHANGED" }
        val prefix = requireNotNull(job.liveReadyThroughUs)
        require(job.durationUs > 0L && prefix in 0L..job.durationUs &&
            job.lastCheckpointUs in 0L..prefix) { "RANGE_RECOVERY_PREFIX_INVALID" }
        val segments = snapshot.segments.sortedBy { it.startUs }
        require(segments.map { it.segmentId }.toSet().size == segments.size)
        require(segments.all { it.jobId == job.jobId && it.startUs >= 0 &&
            it.endUs > it.startUs && it.endUs <= job.durationUs &&
            it.modelId == job.actualModelId && it.engineId == job.actualEngineId &&
            it.originalText.isNotBlank() }) { "RANGE_RECOVERY_SEGMENT_INVALID" }
        val byId = snapshot.translations.associateBy { it.segmentId }
        require(byId.size == snapshot.translations.size)
        val ids = segments.map { it.segmentId }.toHashSet()
        require(snapshot.translations.all { it.jobId == job.jobId &&
            it.targetLanguage == job.targetLanguageSetting && it.segmentId in ids }) {
            "RANGE_RECOVERY_ORPHAN_TRANSLATION"
        }
        val prefixSegments = segments.takeWhile { it.startUs < prefix }
        require(prefixSegments.all { it.endUs <= prefix }) { "RANGE_RECOVERY_CROSSING_PREFIX" }
        if (prefix > 0L) {
            require(LiveRecoveryPolicy.restore(job, job.targetLanguageSetting, job.durationUs,
                prefixSegments, prefixSegments.mapNotNull { byId[it.segmentId] }) != null) {
                "RANGE_RECOVERY_PREFIX_UNPROVEN"
            }
        }
        var index = prefixSegments.size
        var coverage = SubtitleIntervalCoverage.fromPrefix(prefix)
        var previousEnd = prefix
        for (receipt in snapshot.receipts.sortedBy { it.startUs }) {
            require(receipt.jobId == job.jobId && receipt.targetLanguage == job.targetLanguageSetting &&
                receipt.startUs >= previousEnd && receipt.endUs > receipt.startUs &&
                receipt.endUs <= job.durationUs) { "RANGE_RECOVERY_RECEIPT_INVALID" }
            val rows = mutableListOf<TranscriptSegmentEntity>()
            while (index < segments.size && segments[index].startUs < receipt.endUs) {
                val row = segments[index++]
                require(row.startUs >= receipt.startUs && row.endUs <= receipt.endUs) {
                    "RANGE_RECOVERY_UNPROVEN_ROW"
                }
                rows.add(row)
            }
            val validated = RangeCommitPolicy.validate(job, receipt.startUs, receipt.endUs,
                receipt.endUs, rows, rows.mapNotNull { byId[it.segmentId] })
            require(validated == receipt) { "RANGE_RECOVERY_RECEIPT_MISMATCH" }
            coverage = coverage.add(MediaTimeRange(receipt.startUs, receipt.endUs))
            previousEnd = receipt.endUs
        }
        require(index == segments.size) { "RANGE_RECOVERY_UNPROVEN_ROW" }
        return coverage
    }
}
