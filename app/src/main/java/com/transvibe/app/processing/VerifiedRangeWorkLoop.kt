package com.transvibe.app.processing

import android.net.Uri
import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.media.MediaCodecAudioDecoder
import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptDao
import com.transvibe.app.persistence.VerifiedSubtitleRangeEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Executes one bounded range at a time. The caller owns the job, the open engines
 * and translation leases exclusively. Do not run alongside the sequential producer.
 *
 * A fresh handoff accepts only the already published prefix and an empty receipt
 * table. Resuming independent receipts requires a separate recovery protocol.
 * This loop never updates the sequential checkpoint or marks the job completed.
 */
internal class VerifiedRangeWorkLoop(
    private val receipts: suspend () -> List<VerifiedSubtitleRangeEntity>,
    private val execute: suspend (MediaTimeRange) -> Int
) {
    suspend fun run(
        job: JobEntity,
        demand: () -> PlaybackDemand?,
        onCommitted: suspend (RangeWork, SubtitleIntervalCoverage) -> Unit
    ): SubtitleIntervalCoverage {
        val prefix = requireNotNull(job.liveReadyThroughUs) { "RANGE_HANDOFF_PREFIX_MISSING" }
        require(job.durationUs > 0L && prefix in 0L..job.durationUs)
        require(job.lastCheckpointUs <= prefix) { "RANGE_HANDOFF_UNVERIFIED_TAIL" }
        check(receipts().isEmpty()) { "RANGE_HANDOFF_RECOVERY_REQUIRED" }
        var coverage = SubtitleIntervalCoverage.fromPrefix(prefix)
        val expected = mutableSetOf<VerifiedSubtitleRangeEntity>()
        var allowPriority = true
        while (true) {
            currentCoroutineContext().ensureActive()
            val position = demand()?.takeIf { it.jobId == job.jobId && it.positionMs >= 0L }?.positionMs
            val work = PriorityRangeScheduler.next(job.durationUs, coverage, position, allowPriority)
                ?: break
            val count = execute(work.range)
            require(count in 0..LiveSubtitleRange.MAX_ROWS)
            currentCoroutineContext().ensureActive()
            val receipt = VerifiedSubtitleRangeEntity(job.jobId, work.range.startUs,
                work.range.endUs, job.targetLanguageSetting, count)
            val actual = receipts()
            check(actual.size == expected.size + 1 &&
                actual.toSet() == expected + receipt) { "RANGE_RECEIPT_MISMATCH" }
            expected.add(receipt)
            coverage = coverage.add(work.range)
            // A priority range is always followed by the earliest outstanding gap.
            allowPriority = work.kind != RangeWorkKind.PRIORITY
            onCommitted(work, coverage)
        }
        check(coverage.isComplete(job.durationUs)) { "RANGE_COVERAGE_INCOMPLETE" }
        return coverage
    }

    companion object {
        /** Real decoder + engine executor + durable Room receipts; no second model is opened. */
        fun withExecutor(job: JobEntity, profile: ModelProfile, uri: Uri,
                         decoder: MediaCodecAudioDecoder, executor: VerifiedRangeExecutor,
                         dao: TranscriptDao): VerifiedRangeWorkLoop =
            VerifiedRangeWorkLoop({ dao.getVerifiedRanges(job.jobId) }) { range ->
                val pcm = VerifiedRangePcmReader.read(decoder, uri, job.selectedAudioTrackIndex, range)
                val index = AsrRecoveryPolicy.nextSourceIndex(dao.maxSavedSourceIndex(job.jobId))
                executor.execute(job, profile, pcm, index)
            }
    }
}
