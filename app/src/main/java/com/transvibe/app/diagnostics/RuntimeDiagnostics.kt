package com.transvibe.app.diagnostics

import android.app.Application
import android.util.Log
import com.transvibe.app.BuildConfig
import com.transvibe.app.translation.TranslationFailureDiagnostic
import java.io.File

/** Never forward logcat, Throwable.message, media paths, transcript text or PCM.
 * Logging failure must not break processing. */
internal object RuntimeDiagnostics {
    @Volatile private var store: RuntimeLogStore? = null
    @Volatile private var writeFailed = false

    fun initialize(app: Application) {
        store = RuntimeLogStore(File(app.noBackupFilesDir, "runtime-diagnostics"))
    }

    fun record(event: RuntimeEvent, fields: String = "", detailedOnly: Boolean = false) {
        try {
            store?.append(event, fields, detailedOnly)
        } catch (_: Exception) {
            writeFailed = true
            Log.w("TransVibeDiagnostics", "Local diagnostic write failed")
        }
    }

    private fun requireStore(): RuntimeLogStore = checkNotNull(store) { "Diagnostics unavailable" }
    fun detailed(): Boolean = requireStore().detailed()
    fun setDetailed(enabled: Boolean) = requireStore().setDetailed(enabled)
    fun clear() {
        requireStore().clear()
        writeFailed = false
    }
    fun snapshot(): String {
        val log = requireStore().snapshot()
        if (log.isBlank() && !writeFailed) return ""
        return buildString {
            appendLine("TransVibe runtime diagnostics (redacted)")
            appendLine("Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) [${BuildConfig.VARIANT_LABEL}]")
            appendLine("Times: Unix milliseconds UTC")
            appendLine("Detailed logging now: ${requireStore().detailed()}")
            appendLine("Retention: bounded rolling history; export after each attempt.")
            if (requireStore().historyTruncated()) appendLine("WARNING: Older diagnostic events were discarded by retention.")
            if (writeFailed) appendLine("WARNING: Some local diagnostic writes failed.")
            append(log)
        }
    }

    // Only recognized codes, never arbitrary exception messages, enter the log.
    fun failureCode(message: String?): String {
        val translation = TranslationFailureDiagnostic.code(message)
        if (translation != "TRANSLATION_FAILED") return translation
        val codes = listOf("MODEL_NOT_INSTALLED", "NATIVE_LIBRARY_NOT_FOUND", "AUDIO_NO_PCM",
            "VAD_NO_SPEECH", "ASR_NO_TRANSCRIPT", "ASR_INVALID_PCM", "MOONSHINE_SOURCE_REQUIRED", "ASR_MOONSHINE_AR_EMPTY_RESULT",
            "ASR_MOONSHINE_AR_INVALID_PCM", "ASR_MOONSHINE_AR_INVALID_TIMESTAMP", "ASR_MOONSHINE_EN_EMPTY_RESULT",
            "ASR_MOONSHINE_EN_INVALID_PCM", "ASR_MOONSHINE_EN_INVALID_TIMESTAMP", "RANGE_TRANSLATION_FAILED")
        return codes.firstOrNull { message == it || message?.startsWith("$it:") == true }
            ?: "UNKNOWN"
    }

    fun language(value: String?): String = value?.takeIf { it.matches(Regex("[a-z]{2,3}|auto")) } ?: "unknown"
    fun job(value: String): String = value.take(8).takeIf { it.matches(Regex("[0-9a-fA-F]{8}")) } ?: "unknown"
}
