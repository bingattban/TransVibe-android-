package com.transvibe.app.translation

/** Review hints, not a language detector or a semantic accuracy score.
 * Never rewrite user text, substitute a language, or block valid names/numbers. */
internal enum class TranslationReviewHint {
    MISSING_TEXT, UNCHANGED_TEXT, NO_ARABIC_LETTERS, NUMBER_MISMATCH
}

internal object TranslationQualityReview {
    private fun hasLetters(text: String): Boolean = text.codePoints().anyMatch { Character.isLetter(it) }
    private fun hasArabicLetters(text: String): Boolean = text.codePoints().anyMatch {
        Character.isLetter(it) && Character.UnicodeScript.of(it) == Character.UnicodeScript.ARABIC
    }

    // Preserve digit runs, including repetitions. Arabic-Indic and Latin digits
    // compare equally. Grouped numbers, spelled-out numbers and dates may need review.
    private fun numbers(text: String): Map<String, Int> =
        Regex("[\\p{Nd}]+").findAll(text).map { match ->
            match.value.codePoints().toArray().joinToString("") { Character.digit(it, 10).toString() }
        }.groupingBy { it }.eachCount()

    fun inspect(original: String, translated: String?, target: String = "ar"): Set<TranslationReviewHint> {
        if (original.isBlank()) return emptySet()
        if (translated.isNullOrBlank() || translated.codePoints().noneMatch {
                !Character.isWhitespace(it) && !Character.isSpaceChar(it) &&
                    Character.getType(it) != Character.FORMAT.toInt() &&
                    Character.getType(it) != Character.CONTROL.toInt()
            }) return setOf(TranslationReviewHint.MISSING_TEXT)
        return buildSet {
            if (target == "ar" && hasLetters(original) && !hasArabicLetters(original)) {
                if (original.trim() == translated.trim()) add(TranslationReviewHint.UNCHANGED_TEXT)
                if (!hasArabicLetters(translated)) add(TranslationReviewHint.NO_ARABIC_LETTERS)
            }
            val sourceNumbers = numbers(original)
            if (sourceNumbers.isNotEmpty() && sourceNumbers != numbers(translated)) {
                add(TranslationReviewHint.NUMBER_MISMATCH)
            }
        }
    }
}

/** Count only review categories, never text, IDs or individual numeric values. */
internal class TranslationReviewStats {
    private val counts = mutableMapOf<TranslationReviewHint, Int>()
    private var reviewed = 0

    fun record(original: String, translated: String?, target: String) {
        reviewed++
        TranslationQualityReview.inspect(original, translated, target).forEach {
            counts[it] = (counts[it] ?: 0) + 1
        }
    }

    fun fields(): String = "reviewed=$reviewed" +
        " missingText=${counts[TranslationReviewHint.MISSING_TEXT] ?: 0}" +
        " unchangedText=${counts[TranslationReviewHint.UNCHANGED_TEXT] ?: 0}" +
        " noArabicLetters=${counts[TranslationReviewHint.NO_ARABIC_LETTERS] ?: 0}" +
        " numberMismatch=${counts[TranslationReviewHint.NUMBER_MISMATCH] ?: 0}"
}
