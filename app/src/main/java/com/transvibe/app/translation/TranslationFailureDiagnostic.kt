package com.transvibe.app.translation

/** Structured, allowlisted diagnostic metadata only: never log an exception
 * message, transcript, media URI, or arbitrary language identifier. */
internal object TranslationFailureDiagnostic {
    private val knownCodes = listOf(
        "TRANSLATION_PACK_MISSING", "TRANSLATION_PACK_CHECK_FAILED",
        "TRANSLATION_PACK_CHECK_TIMEOUT", "TRANSLATION_TIMEOUT",
        "TRANSLATION_INVALID_RESULT", "TRANSLATION_ENGINE_FAILURE",
        "UNSUPPORTED_LANGUAGE_ROUTE"
    )

    fun code(message: String?): String =
        knownCodes.firstOrNull { code ->
            message?.let {
                it.startsWith("$code:") ||
                    Regex("^Stage [12] \\([a-z]{2,3}->[a-z]{2,3}\\) failed: $code:").containsMatchIn(it)
            } == true
        } ?: "TRANSLATION_FAILED"

    private fun language(value: String?): String =
        value?.takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "unknown"

    fun describe(outcome: StagedTranslationOutcome, route: TranslationRoutePlan): String =
        "code=" + code(outcome.errorMessage) +
            " source=" + language(route.sourceLang) +
            " target=" + language(route.targetLang) +
            " stage1=" + outcome.stage1Status.name +
            " stage2=" + outcome.stage2Status.name
}
