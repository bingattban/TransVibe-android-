package com.transvibe.app

import com.transvibe.app.translation.TranslationQualityReview
import com.transvibe.app.translation.TranslationReviewHint
import com.transvibe.app.translation.TranslationReviewStats
import org.junit.Assert.*
import org.junit.Test

class TranslationQualityReviewTest {
    @Test fun validArabicAndEquivalentDigitScriptsDoNotWarn() {
        assertTrue(TranslationQualityReview.inspect("There are 12 items", "هناك ١٢ عنصراً").isEmpty())
        assertTrue(TranslationQualityReview.inspect("مرحباً", "مرحباً").isEmpty())
        assertTrue(TranslationQualityReview.inspect("2026", "٢٠٢٦").isEmpty())
    }

    @Test fun unchangedForeignTextIsFlaggedButNeverRewritten() {
        assertEquals(setOf(TranslationReviewHint.UNCHANGED_TEXT, TranslationReviewHint.NO_ARABIC_LETTERS),
            TranslationQualityReview.inspect("Hello", "Hello"))
        assertEquals(setOf(TranslationReviewHint.NO_ARABIC_LETTERS),
            TranslationQualityReview.inspect("Bonjour", "Hello"))
        assertTrue(TranslationQualityReview.inspect("Hello", "مرحباً OpenAI").isEmpty())
    }

    @Test fun missingInvisibleAndBlankTextAreRecognized() {
        for (output in listOf(null, "", "  ", "\u200B\u200F")) {
            assertEquals(setOf(TranslationReviewHint.MISSING_TEXT),
                TranslationQualityReview.inspect("Hello", output))
        }
        assertTrue(TranslationQualityReview.inspect("", null).isEmpty())
    }

    @Test fun changedMissingOrRepeatedNumbersAreFlagged() {
        // A number-only output of a foreign phrase triggers both independent hints.
        assertEquals(setOf(TranslationReviewHint.NUMBER_MISMATCH, TranslationReviewHint.NO_ARABIC_LETTERS),
            TranslationQualityReview.inspect("12 and 12", "١٢"))
        // Isolate the repeated-number check with actual Arabic letters present.
        assertEquals(setOf(TranslationReviewHint.NUMBER_MISMATCH),
            TranslationQualityReview.inspect("12 and 12", "العدد ١٢"))
        assertTrue(TranslationQualityReview.inspect("12 and 12", "١٢ و١٢").isEmpty())
        assertEquals(setOf(TranslationReviewHint.NUMBER_MISMATCH),
            TranslationQualityReview.inspect("12 items", "١٣ عنصراً"))
        assertTrue(TranslationQualityReview.inspect("12 then 34", "٣٤ ثم ١٢").isEmpty())
        assertTrue(TranslationQualityReview.inspect("12", "۱۲").isEmpty())
    }

    @Test fun countsAreRedactedAndNonexclusive() {
        val stats = TranslationReviewStats()
        stats.record("private 42", "private 42", "ar")
        stats.record("hello", null, "ar")
        stats.record("15", "١٦", "ar")
        assertEquals("reviewed=3 missingText=1 unchangedText=1 noArabicLetters=1 numberMismatch=1",
            stats.fields())
        assertFalse(stats.fields().contains("private"))
        assertFalse(stats.fields().contains("42"))
    }

    @Test fun nonArabicTargetsDoNotReceiveArabicScriptWarnings() {
        assertTrue(TranslationQualityReview.inspect("bonjour", "hello", "en").isEmpty())
    }
}
