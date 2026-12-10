package com.transvibe.app.processing

import android.net.Uri
import com.transvibe.app.diagnostics.ProcessingPerformance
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
 * Existing receipts require a validated recovery snapshot before restarting.
 * The sequential prefix stays fixed while independent ranges are added.
 * This loop never updates the sequential checkpoint or marks the job completed.
 */
internal class VerifiedRangeWorkLoop(
    private val receipts: suspend () -> List<VerifiedSubtitleRangeEntity>,
    private val boundJob: JobEntity? = null,
    private val execute: suspend (MediaTimeRange) -> Int
) {
    suspend fun run(
        job: JobEntity,
        demand: () -> PlaybackDemand?,
        recovery: RangeRecoverySnapshot? = null,
        onCommitted: suspend (RangeWork, SubtitleIntervalCoverage) -> Unit
    ): SubtitleIntervalCoverage {
        require(boundJob == null || boundJob == job) { "RANGE_EXECUTOR_JOB_MISMATCH" }
        val prefix = requireNotNull(job.liveReadyThroughUs) { "RANGE_HANDOFF_PREFIX_MISSING" }
        require(job.durationUs > 0L && prefix in 0L..job.durationUs)
        require(job.lastCheckpointUs <= prefix) { "RANGE_HANDOFF_UNVERIFIED_TAIL" }
        val saved = receipts()
        check(saved.isEmpty() || recovery != null) { "RANGE_HANDOFF_RECOVERY_REQUIRED" }
        var coverage = if (recovery == null) SubtitleIntervalCoverage.fromPrefix(prefix) else {
            check(saved.size == recovery.receipts.size &&
                saved.toSet() == recovery.receipts.toSet()) { "RANGE_RECOVERY_SNAPSHOT_CHANGED" }
            VerifiedRangeRecovery.restore(job, recovery)
        }
        val expected = saved.toMutableSet()
        // A restart cannot bypass the fairness rule.
        var allowPriority = saved.isEmpty()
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
                         dao: TranscriptDao, telemetry: ProcessingPerformance? = null): VerifiedRangeWorkLoop =
            VerifiedRangeWorkLoop({ dao.getVerifiedRanges(job.jobId) }, boundJob = job) { range ->
                val pcm = VerifiedRangePcmReader.read(decoder, uri, job.selectedAudioTrackIndex, range, telemetry)
                val index = AsrRecoveryPolicy.nextSourceIndex(dao.maxSavedSourceIndex(job.jobId))
                executor.execute(job, profile, pcm, index)
            }
    }
}
