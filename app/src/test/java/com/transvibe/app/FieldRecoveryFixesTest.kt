package com.transvibe.app

import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.models.MoonshineArabicAssets
import com.transvibe.app.processing.WhisperSpeechBatching
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

class FieldRecoveryFixesTest {
    @Test fun nearbyShortWhisperRegionsAreGroupedWithoutCompressingTime() {
        val regions = listOf(SpeechRegion(0L, 700_000L, .9f),
            SpeechRegion(1_000_000L, 2_000_000L, .8f),
            SpeechRegion(2_500_000L, 4_000_000L, .7f),
            SpeechRegion(8_000_000L, 9_000_000L, .9f))
        val grouped = WhisperSpeechBatching.group("whisper-base", regions, 20_000L)
        assertEquals(2, grouped.size)
        assertEquals(0L, grouped[0].startUs)
        assertEquals(4_000_000L, grouped[0].endUs)
        assertEquals(regions.last(), grouped.last())
        assertEquals(regions, WhisperSpeechBatching.group("sensevoice-small-int8", regions, 20_000L))
        // Shared RMS segmentation changed for every ASR model; old checkpoints
        // must not be resumed under the new preprocessing contract.
        assertEquals(4, WhisperSpeechBatching.preprocessingVersion("whisper-base"))
        assertEquals(4, WhisperSpeechBatching.preprocessingVersion("whisper-small"))
        assertEquals(3, WhisperSpeechBatching.preprocessingVersion("whisper-tiny"))
        assertEquals(3, WhisperSpeechBatching.preprocessingVersion("whisper-medium"))
        assertEquals(2, WhisperSpeechBatching.preprocessingVersion("sensevoice-small-int8"))
    }

    @Test fun batchingRespectsModelCapAndNeverDropsRegions() {
        val regions = listOf(SpeechRegion(0L, 3_000_000L, .9f),
            SpeechRegion(3_100_000L, 6_000_000L, .9f))
        assertEquals(regions, WhisperSpeechBatching.group("whisper-tiny", regions, 5_000L))
    }

    @Test fun mergedOrtLayoutAndLegacyLayoutAreValidatedWithSameResolver() {
        val root = Files.createTempDirectory("moon-assets").toFile()
        try {
            val dir = root.resolve("model").apply { mkdirs() }
            fun asset(name: String) = dir.resolve(name).apply { writeText("fixture") }
            asset("tokens.txt")
            asset("encoder_model.ort")
            val decoder = asset("decoder_model_merged.ort")
            assertEquals(decoder, MoonshineArabicAssets.resolve(root).getOrThrow().merged)
            decoder.delete()
            assertTrue(MoonshineArabicAssets.resolve(root).isFailure)
            asset("preprocess.onnx")
            asset("uncached_decode.onnx")
            val cached = asset("cached_decode.onnx")
            assertEquals(cached, MoonshineArabicAssets.resolve(root).getOrThrow().cached)
            cached.writeText("")
            assertTrue(MoonshineArabicAssets.resolve(root).isFailure)
        } finally { root.deleteRecursively() }
    }

    @Test fun duplicateOrCrossDirectoryAssetsAreRejected() {
        val root = Files.createTempDirectory("moon-assets-ambiguous").toFile()
        try {
            root.resolve("tokens.txt").writeText("fixture")
            root.resolve("encoder_model.ort").writeText("fixture")
            val child = root.resolve("other").apply { mkdirs() }
            child.resolve("decoder_model_merged.ort").writeText("fixture")
            assertTrue(MoonshineArabicAssets.resolve(root).isFailure)
            root.resolve("decoder_model_merged.ort").writeText("fixture")
            assertTrue(MoonshineArabicAssets.resolve(root).isFailure)
        } finally { root.deleteRecursively() }
    }
}
