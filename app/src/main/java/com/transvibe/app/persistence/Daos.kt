package com.transvibe.app.persistence

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY updatedAtMs DESC")
    fun observeAllJobs(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE jobId = :jobId LIMIT 1")
    suspend fun getJob(jobId: String): JobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: JobEntity)

    @Query("UPDATE jobs SET state = :state, lastCheckpointUs = :checkpointUs, updatedAtMs = :updatedAtMs WHERE jobId = :jobId")
    suspend fun updateProgress(jobId: String, state: String, checkpointUs: Long, updatedAtMs: Long)

    @Query("UPDATE jobs SET liveReadyThroughUs = :readyUs WHERE jobId = :jobId")
    suspend fun saveLiveCoverage(jobId: String, readyUs: Long?): Int

    @Query("DELETE FROM jobs WHERE jobId = :jobId")
    suspend fun deleteJob(jobId: String)
}

data class LiveTranscriptRow(
    @androidx.room.Embedded val segment: TranscriptSegmentEntity,
    val liveTranslation: String?
)

@Dao
interface TranscriptDao {
    @Query("SELECT * FROM transcript_segments WHERE jobId = :jobId ORDER BY startUs ASC, segmentOrder ASC")
    suspend fun getSegmentsForJob(jobId: String): List<TranscriptSegmentEntity>

    // Read a single published time range with its translations; avoid full-job joins in the live player.
    @Query("""
        SELECT s.*, t.translatedText AS liveTranslation
        FROM transcript_segments AS s
        LEFT JOIN translations AS t ON t.segmentId = s.segmentId
            AND t.jobId = s.jobId AND t.targetLanguage = :targetLang
        WHERE s.jobId = :jobId AND s.startUs < :readEndUs
            AND s.endUs > :readStartUs AND s.endUs <= :readEndUs
        ORDER BY s.startUs, s.endUs, s.sourceIndex, s.segmentOrder
        LIMIT :maxRows
    """)
    suspend fun getLiveRows(jobId: String, targetLang: String, readStartUs: Long,
                            readEndUs: Long, maxRows: Int): List<LiveTranscriptRow>

    @Query("SELECT MAX(sourceIndex) FROM transcript_segments WHERE jobId = :jobId")
    suspend fun maxSavedSourceIndex(jobId: String): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNewAsrSegments(segments: List<TranscriptSegmentEntity>)

    @Query("UPDATE jobs SET state = :state, lastCheckpointUs = :checkpointUs, updatedAtMs = :updatedAtMs WHERE jobId = :jobId")
    suspend fun advanceAsrCheckpoint(jobId: String, state: String, checkpointUs: Long, updatedAtMs: Long): Int

    // Room transaction: either the new transcript and checkpoint both commit, or neither does.
    @androidx.room.Transaction
    suspend fun commitAsrSegment(jobId: String, state: String, checkpointUs: Long,
                                 updatedAtMs: Long, segments: List<TranscriptSegmentEntity>) {
        require(segments.all { it.jobId == jobId }) { "ASR_JOB_MISMATCH" }
        if (segments.isNotEmpty()) insertNewAsrSegments(segments)
        check(advanceAsrCheckpoint(jobId, state, checkpointUs, updatedAtMs) == 1) {
            "ASR_JOB_NOT_FOUND"
        }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSegments(segments: List<TranscriptSegmentEntity>)

    @Query("SELECT * FROM translations WHERE jobId = :jobId AND targetLanguage = :targetLang")
    suspend fun getTranslationsForJob(jobId: String, targetLang: String): List<TranslationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTranslations(translations: List<TranslationEntity>)

    @Query("SELECT * FROM cue_edits WHERE jobId = :jobId")
    suspend fun getCueEditsForJob(jobId: String): List<CueEditEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCueEdit(edit: CueEditEntity)
}

@Dao
interface BenchmarkDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: BenchmarkRunEntity)

    @Query("SELECT * FROM benchmark_runs WHERE modelId = :modelId ORDER BY timestampMs DESC")
    suspend fun getRunsForModel(modelId: String): List<BenchmarkRunEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFreezeRecord(record: FreezeRecordEntity)

    @Query("SELECT * FROM freeze_records")
    suspend fun getAllFreezeRecords(): List<FreezeRecordEntity>
}
