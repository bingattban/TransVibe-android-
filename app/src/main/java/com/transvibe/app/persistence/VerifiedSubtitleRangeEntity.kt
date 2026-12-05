package com.transvibe.app.persistence

import androidx.room.Entity
import androidx.room.ForeignKey

/** Durable receipt for a single independently completed range, not an ASR checkpoint. */
@Entity(
    tableName = "verified_subtitle_ranges",
    primaryKeys = ["jobId", "startUs", "endUs"],
    foreignKeys = [ForeignKey(
        entity = JobEntity::class,
        parentColumns = ["jobId"],
        childColumns = ["jobId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class VerifiedSubtitleRangeEntity(
    val jobId: String,
    val startUs: Long,
    val endUs: Long,
    val targetLanguage: String,
    val cueCount: Int
)
