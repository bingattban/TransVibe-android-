package com.transvibe.app

import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.TranslationResult
import com.transvibe.app.translation.BoundedTranslationCache
import com.transvibe.app.translation.TranslationPipeline
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TranslationEfficiencyTest {
    private class FakeEngine : TranslationEngine {
        val calls = mutableListOf<Triple<String, String, String>>()
        var fail = false
        override suspend fun isPackInstalled(sourceLang: String, targetLang: String) = true
        override suspend fun downloadPack(sourceLang: String, targetLang: String) = Result.success(Unit)
        override suspend fun translate(segmentId: String, text: String, sourceLang: String, targetLang: String): Result<TranslationResult> {
            calls.add(Triple(sourceLang, targetLang, text))
            return if (fail) Result.failure(IllegalStateException("offline failure"))
            else Result.success(TranslationResult(segmentId, "$targetLang:$text", sourceLang, targetLang, 1L))
        }
        override fun close() {}
    }

    @Test fun twoStageDuplicateReusesBothExactResultsAndKeepsSegmentIdentity() = runTest {
        val engine = FakeEngine()
        val pipeline = TranslationPipeline(engine)
        val a = pipeline.translateSegment("one", "Bonjour", "fr")
        val b = pipeline.translateSegment("two", "Bonjour", "fr")
        assertTrue(a.isFullyComplete)
        assertTrue(b.isFullyComplete)
        assertEquals("two", b.segmentId)
        assertEquals(a.finalArabic, b.finalArabic)
        assertEquals(2, engine.calls.size)
        assertEquals(2, pipeline.cacheHits)
        assertEquals(2, pipeline.engineCalls)
    }

    @Test fun exactTextAndLanguageArePartOfKeyAndJobCacheIsIsolated() = runTest {
        val engine = FakeEngine()
        val pipeline = TranslationPipeline(engine)
        pipeline.translateSegment("a", "Hi", "en")
        pipeline.translateSegment("b", "Hi ", "en")
        pipeline.translateSegment("c", "Hi", "fr")
        pipeline.translateSegment("d", "Hi", "ar")
        assertEquals(4, engine.calls.size)
        TranslationPipeline(engine).translateSegment("e", "Hi", "en")
        assertEquals(5, engine.calls.size)
    }

    @Test fun failuresAreNotCached() = runTest {
        val engine = FakeEngine()
        val pipeline = TranslationPipeline(engine)
        engine.fail = true
        assertFalse(pipeline.translateSegment("a", "Hi", "en").isFullyComplete)
        engine.fail = false
        assertTrue(pipeline.translateSegment("b", "Hi", "en").isFullyComplete)
        assertEquals(2, engine.calls.size)
        assertEquals(0, pipeline.cacheHits)
    }

    @Test fun longTextBypassesMemoAndEvictedEntriesAreRecomputed() = runTest {
        val engine = FakeEngine()
        val pipeline = TranslationPipeline(engine)
        val longText = "x".repeat(2049)
        pipeline.translateSegment("a", longText, "en")
        pipeline.translateSegment("b", longText, "en")
        repeat(129) { pipeline.translateSegment("s$it", "text$it", "en") }
        pipeline.translateSegment("last", "text0", "en")
        assertEquals(132, engine.calls.size)
        assertEquals(0, pipeline.cacheHits)
    }

    @Test fun translatorSlotsReuseTwoRoutesAndDisposeLeastRecentlyUsed() {
        val closed = mutableListOf<String>()
        val cache = BoundedTranslationCache<String, String>(2) { closed.add(it) }
        var creations = 0
        fun use(key: String) = cache.getOrCreate(key) { creations++; key }
        repeat(50) { use("fr-en"); use("en-ar") }
        assertEquals(2, creations)
        use("fr-en")
        use("de-en")
        assertEquals(listOf("en-ar"), closed)
        assertEquals(3, creations)
        cache.clear()
        cache.clear()
        assertEquals(listOf("en-ar", "fr-en", "de-en"), closed)
    }

    @Test fun failedClientCreationDoesNotLeaveAStaleClosedEntry() {
        val closed = mutableListOf<String>()
        val cache = BoundedTranslationCache<String, String>(1) { closed.add(it) }
        cache.getOrCreate("a") { "a" }
        assertTrue(runCatching { cache.getOrCreate("b") { error("create failed") } }.isFailure)
        assertNull(cache.get("a"))
        assertNull(cache.get("b"))
        assertEquals("new-a", cache.getOrCreate("a") { "new-a" })
        cache.clear()
        assertEquals(listOf("a", "new-a"), closed)
    }
}
