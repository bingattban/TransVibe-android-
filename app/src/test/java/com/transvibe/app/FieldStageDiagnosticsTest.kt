package com.transvibe.app

import com.transvibe.app.diagnostics.PerformanceOutcome
import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.domain.RoutingPolicy
import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.TranslationResult
import com.transvibe.app.models.ModelCatalog
import com.transvibe.app.translation.TranslationPipeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FieldStageDiagnosticsTest {
    @Test fun twoStageTimingIncludesActualCallsAndExcludesCacheHits() = runBlocking {
        var now = 0L
        val engine = object : TranslationEngine {
            override suspend fun isPackInstalled(sourceLang: String, targetLang: String): Boolean {
                now += 2_000_000L
                return true
            }
            override suspend fun downloadPack(sourceLang: String, targetLang: String): Result<Unit> =
                error("unexpected download")
            override suspend fun translate(segmentId: String, text: String, sourceLang: String,
                                           targetLang: String): Result<TranslationResult> {
                now += if (targetLang == "en") 5_000_000L else 7_000_000L
                return Result.success(TranslationResult(segmentId, if (targetLang == "en") "hello" else "مرحبا",
                    sourceLang, targetLang, 0L))
            }
            override fun close() {}
        }
        val pipeline = TranslationPipeline(engine) { now }
        assertTrue(pipeline.translateSegment("a", "bonjour", "fr").isFullyComplete)
        assertTrue(pipeline.translateSegment("b", "bonjour", "fr").isFullyComplete)
        assertEquals(2, pipeline.engineCalls)
        assertEquals(2, pipeline.cacheHits)
        assertEquals("packChecks=2 packCheckMs=4 stage1Calls=1 stage1EngineMs=5 stage2Calls=1 stage2EngineMs=7",
            pipeline.timingFields())
    }

    @Test fun stageDurationsRemainDistinctFromTotalWallTime() = runBlocking {
        var now = 0L
        val performance = ProcessingPerformance({ now }, { null }, { null })
        performance.measure(PerformanceStage.RESAMPLE) { now += 10L }
        performance.measure(PerformanceStage.VAD) { now += 20L }
        performance.recordElapsed(PerformanceStage.DECODE, 13L)
        performance.measure(PerformanceStage.RANGE_TRANSLATE) { now += 40L }
        val summary = performance.summary(PerformanceOutcome.FAILED)
        assertTrue(summary.contains("decodeActiveMs=13"))
        assertTrue(summary.contains("resampleMs=10"))
        assertTrue(summary.contains("vadMs=20"))
        assertTrue(summary.contains("rangeTranslateMs=40"))
        assertTrue(summary.contains("wallMs=70"))
        assertTrue(summary.contains("cleanupMs=NA"))
    }

    @Test fun monolingualModelsRequireExplicitMatchingSourceForNewJobsOnly() {
        val ar = checkNotNull(ModelCatalog.findById(ModelCatalog.MOONSHINE_BASE_AR_ID))
        val en = checkNotNull(ModelCatalog.findById(ModelCatalog.MOONSHINE_TINY_EN_ID))
        val tiny = checkNotNull(ModelCatalog.findById(ModelCatalog.WHISPER_TINY_ID))
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(ar, "auto", "ar").isFailure)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(en, "auto", "ar").isFailure)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(ar, "en", "ar").isFailure)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(en, "ar", "ar").isFailure)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(ar, "ar", "ar").isSuccess)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(en, "en", "ar").isSuccess)
        assertTrue(RoutingPolicy.resolveNewJobLanguageCompatibility(tiny, "auto", "ar").isSuccess)
        assertTrue(RoutingPolicy.resolveLanguageCompatibility(ar, "auto", "ar").isSuccess)
    }
}
