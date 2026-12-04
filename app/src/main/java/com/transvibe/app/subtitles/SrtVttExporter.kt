package com.transvibe.app.subtitles

import android.content.Context
import android.net.Uri
import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.domain.SubtitleExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SrtVttExporter(private val context: Context) : SubtitleExporter {

    override fun formatSrt(cues: List<SubtitleCue>, bilingual: Boolean): String =
        SubtitleFileFormatter.format(cues, bilingual, vtt = false)

    override fun formatVtt(cues: List<SubtitleCue>, bilingual: Boolean): String =
        SubtitleFileFormatter.format(cues, bilingual, vtt = true)

    override suspend fun exportToSaf(uri: Uri, content: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // Encode once; the SAF provider controls write atomicity.
            val bytes = content.toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri, "wt")?.use { os ->
                os.write(bytes)
                os.flush()
            } ?: return@withContext Result.failure(IllegalStateException("Cannot open SAF output stream"))
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        fun formatTimestamp(timeUs: Long, msSeparator: Char): String =
            SubtitleFileFormatter.formatMillis((timeUs / 1000L).coerceAtLeast(0L), msSeparator)
    }
}
