package com.transvibe.app

import com.transvibe.app.domain.TranscriptSegment
import com.transvibe.app.media.BoundaryReconciler
import org.junit.Assert.*
import org.junit.Test

class BoundaryDuplicatePolicyTest {
    private fun seg(id: String, source: Int, start: Long, end: Long, text: String,
                    lang: String = "ar", model: String = "model", engine: String = "engine") =
        TranscriptSegment(id, source, start, end, text, lang, engineId = engine, modelId = model)

    @Test fun normalizedWhitespaceDuplicatesPreserveFirstIdentityAndRecoverTail() {
        val a = seg("a", 0, 0, 2_000_000, "مرحبا  بكم")
        val b = seg("b", 1, 1_500_000, 3_000_000, "مرحبا\u00a0بكم")
        val result = BoundaryReconciler.reconcile(listOf(a,b), 5_000_000)
        assertEquals(1, result.size)
        assertEquals("cue_a_0", result.single().cueId)
        assertEquals(listOf("a"), result.single().sourceSegmentIds)
        assertEquals(a.text, result.single().originalText)
        assertEquals(3_000_000L, result.single().endUs)
    }

    @Test fun recoveryNeverConsumesNextDistinctCue() {
        val a = seg("a", 0, 0, 2_000_000, "مرحبا بكم")
        val b = seg("b", 1, 1_500_000, 4_000_000, "مرحبا بكم")
        val c = seg("c", 1, 2_500_000, 3_000_000, "نص جديد")
        val result = BoundaryReconciler.reconcile(listOf(a,b,c), 5_000_000)
        assertEquals(2, result.size)
        assertEquals(2_500_000L, result.first().endUs)
        assertEquals("نص جديد", result.last().originalText)
        assertEquals(2_500_000L, result.last().startUs)
    }

    @Test fun genuineSingleWordRepetitionAndSameSourceRemain() {
        val a = seg("a", 0, 0, 2_000_000, "نعم")
        val b = seg("b", 1, 1_500_000, 3_000_000, "نعم")
        assertEquals(2, BoundaryReconciler.reconcile(listOf(a,b), 5_000_000).size)
        val c = a.copy(text = "مرحبا بكم")
        val d = b.copy(text = c.text, sourceIndex = c.sourceIndex)
        assertEquals(2, BoundaryReconciler.reconcile(listOf(c,d), 5_000_000).size)
    }

    @Test fun differentLanguageModelOrPartialPhraseDoNotMerge() {
        val a = seg("a", 0, 0, 2_000_000, "hello world", "en")
        val b = seg("b", 1, 1_500_000, 3_000_000, a.text, "en")
        for (other in listOf(b.copy(language = "fr"), b.copy(modelId = "other"),
            b.copy(engineId = "other"), b.copy(text = "world again"))) {
            val result = BoundaryReconciler.reconcile(listOf(a, other), 5_000_000)
            assertEquals(2, result.size)
            assertEquals(other.text, result.last().originalText)
            assertTrue(result.last().startUs >= result.first().endUs)
        }
    }

    @Test fun separatedPhrasesAndLongOverlapsAreNotAssumedDuplicates() {
        val a = seg("a", 0, 0, 3_000_000, "مرحبا بكم")
        val b = seg("b", 1, 1_000_000, 4_000_000, a.text)
        val c = seg("c", 2, 4_100_000, 5_000_000, a.text)
        assertEquals(3, BoundaryReconciler.reconcile(listOf(c,b,a), 6_000_000).size)
    }
}
