package com.transvibe.app.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Check known offline route before expensive inference. Auto-language must remain unrestricted.
 * A preflight success is not a lease; the actual pipeline rechecks before translating. */
internal object TranslationPackPreflight {
    const val FAILED_STAGE = "Translation preflight failed"
    private const val TIMEOUT_MS = 10_000L

    suspend fun check(source: String, target: String,
                      installed: suspend (String, String) -> Boolean): Result<Unit> {
        val known = source.trim().lowercase(java.util.Locale.ROOT)
        if (target != "ar" || known in setOf("", "auto", "unknown")) return Result.success(Unit)
        val plan = TranslationRoutingPolicy.planRoute(known, target)
        val pairs = when (plan.kind) {
            TranslationRouteKind.PRESERVE_ARABIC_TRANSCRIPT -> emptyList()
            TranslationRouteKind.DIRECT_EN_TO_AR -> listOf("en" to "ar")
            TranslationRouteKind.TWO_STAGE_VIA_ENGLISH -> listOf(plan.sourceLang to "en", "en" to "ar")
            TranslationRouteKind.UNSUPPORTED -> return Result.failure(
                IllegalStateException("UNSUPPORTED_LANGUAGE_ROUTE: " + known))
        }
        for ((src, dst) in pairs) {
            val pair = "$src->$dst"
            val ready = try {
                withTimeoutOrNull(TIMEOUT_MS) { installed(src, dst) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Exception) {
                return Result.failure(IllegalStateException("TRANSLATION_PACK_CHECK_FAILED: " + pair, t))
            }
            if (ready == null) return Result.failure(
                IllegalStateException("TRANSLATION_PACK_CHECK_TIMEOUT: " + pair))
            if (!ready) return Result.failure(
                IllegalStateException("TRANSLATION_PACK_MISSING: " + pair + ". Download the offline pack before starting."))
        }
        return Result.success(Unit)
    }
}
