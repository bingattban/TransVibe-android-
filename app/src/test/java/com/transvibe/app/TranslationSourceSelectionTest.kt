package com.transvibe.app

import com.transvibe.app.translation.TranslationSourceSelection
import org.junit.Assert.*
import org.junit.Test

class TranslationSourceSelectionTest {
    @Test fun explicitEnglishOverridesSpuriousHindi() {
        assertEquals("en", TranslationSourceSelection.resolve(" EN ", "hi"))
    }
    @Test fun explicitArabicOverridesDetectedEnglish() {
        assertEquals("ar", TranslationSourceSelection.resolve("ar", "en"))
    }
    @Test fun autoPreservesMultilingualSegments() {
        assertEquals("hi", TranslationSourceSelection.resolve("auto", "hi"))
        assertEquals("en", TranslationSourceSelection.resolve("auto", "en"))
    }
    @Test fun unknownIsNotEnglish() {
        assertNull(TranslationSourceSelection.resolve("auto", "unknown"))
        assertNull(TranslationSourceSelection.resolve("unknown", null))
    }
    @Test fun unsupportedExplicitSelectionDoesNotSilentlyFallback() {
        assertEquals("zz", TranslationSourceSelection.resolve("zz", "en"))
    }
}
