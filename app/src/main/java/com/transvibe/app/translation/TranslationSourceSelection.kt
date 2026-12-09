package com.transvibe.app.translation

import java.util.Locale

/** Explicit user selection is authoritative. Auto uses the observed per-segment
 * language; unknown and unsupported languages must never be guessed as English. */
internal object TranslationSourceSelection {
    fun resolve(sourceSetting: String, detectedLanguage: String?): String? {
        fun normalized(value: String?): String? =
            value?.trim()?.lowercase(Locale.ROOT)?.takeUnless {
                it.isBlank() || it == "auto" || it == "unknown"
            }
        return normalized(sourceSetting) ?: normalized(detectedLanguage)
    }
}
