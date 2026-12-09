package com.transvibe.app

import com.transvibe.app.translation.*
import org.junit.Assert.*
import org.junit.Test

class TranslationFailureDiagnosticTest {
    @Test fun identifiesDirectAndWrappedPackFailure() {
        assertEquals("TRANSLATION_PACK_MISSING", TranslationFailureDiagnostic.code("TRANSLATION_PACK_MISSING: en->ar"))
        assertEquals("TRANSLATION_PACK_MISSING", TranslationFailureDiagnostic.code("Stage 1 (hi->en) failed: TRANSLATION_PACK_MISSING: hi->en"))
    }
    @Test fun unknownMessagesDoNotLeak() {
        assertEquals("TRANSLATION_FAILED", TranslationFailureDiagnostic.code("private transcript TRANSLATION_PACK_MISSING: hi->en"))
        assertEquals("TRANSLATION_FAILED", TranslationFailureDiagnostic.code(null))
    }
    @Test fun descriptionIncludesOnlyAllowlistedFields() {
        val outcome = StagedTranslationOutcome("secret-id", "hi", "private English", null,
            TranslationStageStatus.FAILED, TranslationStageStatus.PENDING,
            "Stage 1 (hi->en) failed: TRANSLATION_PACK_MISSING: private path")
        val route = TranslationRoutePlan("hi", "ar", TranslationRouteKind.TWO_STAGE_VIA_ENGLISH, listOf("hi","en","ar"))
        assertEquals("code=TRANSLATION_PACK_MISSING source=hi target=ar stage1=FAILED stage2=PENDING",
            TranslationFailureDiagnostic.describe(outcome, route))
    }
}
