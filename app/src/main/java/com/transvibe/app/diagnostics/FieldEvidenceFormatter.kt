package com.transvibe.app.diagnostics

import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.persistence.JobEntity
import kotlinx.serialization.json.*

/** Explicit export only. Unlike runtime logs, evidence contains private subtitle text.
 * Use the reconciled machine text, not user-edit overrides or arbitrary file paths. */
internal object FieldEvidenceFormatter {
    fun format(job: JobEntity, cues: List<SubtitleCue>): String {
        require(job.state == "COMPLETED" && job.targetLanguageSetting == "ar")
        require(job.durationUs > 0L)
        require(job.jobId.take(8).matches(Regex("[0-9a-fA-F]{8}")))
        val sorted = cues.sortedWith(compareBy<SubtitleCue> { it.startUs }.thenBy { it.endUs })
        require(sorted.all { it.startUs >= 0L && it.endUs > it.startUs &&
            it.endUs <= job.durationUs && it.modelId == job.actualModelId &&
            it.engineId == job.actualEngineId })
        return buildJsonObject {
            put("schema", 1)
            put("jobToken", job.jobId.take(8))
            put("model", job.actualModelId)
            put("engine", job.actualEngineId)
            put("modelSha256", job.modelSha256?.let { JsonPrimitive(it) } ?: JsonNull)
            put("profileVersion", job.profileVersion)
            put("preprocessingVersion", job.preprocessingVersion)
            put("audioMs", job.durationUs / 1000L)
            put("source", job.sourceLanguageSetting)
            put("target", job.targetLanguageSetting)
            put("trackIndex", job.selectedAudioTrackIndex)
            put("textKind", "saved_machine_cues")
            put("cues", buildJsonArray {
                for (cue in sorted) add(buildJsonObject {
                    put("startUs", cue.startUs)
                    put("endUs", cue.endUs)
                    put("original", cue.originalText)
                    put("arabic", cue.translatedText?.let { JsonPrimitive(it) } ?: JsonNull)
                })
            })
        }.toString()
    }
}
