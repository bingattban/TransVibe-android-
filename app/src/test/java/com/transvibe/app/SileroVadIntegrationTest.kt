package com.transvibe.app

import com.transvibe.app.media.SileroSpeechRegions
import com.transvibe.app.media.SileroVadModelStore
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SileroVadIntegrationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun paddingMergesAndBoundsNativeRanges() {
        val regions = SileroSpeechRegions.plan(
            listOf(12000L to 18000L, 0L to 8000L, 31000L to 33000L, 50000L to 51000L),
            32000, 5_000_000L, 150L, 1000L
        )
        assertTrue(regions.isNotEmpty())
        assertEquals(5_000_000L, regions.first().startUs)
        assertEquals(7_000_000L, regions.last().endUs)
        assertTrue(regions.all { it.endUs > it.startUs && it.endUs - it.startUs <= 1_000_000L })
        assertTrue(regions.zipWithNext().all { (a,b) -> a.endUs <= b.startUs })
    }

    @Test fun silenceAndInvalidNativeRangesStayEmpty() {
        assertTrue(SileroSpeechRegions.plan(emptyList(), 16000, 0, 150, 1000).isEmpty())
        assertTrue(SileroSpeechRegions.plan(listOf(500L to 400L, 20000L to 25000L), 16000, 0, 150, 1000).isEmpty())
    }

    @Test fun checksumAndSizeRejectModifiedModelWithoutWeights() {
        val file = File(tmp.newFolder(), "fixture").apply { writeText("abc") }
        val digest = MessageDigest.getInstance("SHA-256").digest("abc".toByteArray()).joinToString("") { "%02x".format(it) }
        assertTrue(SileroVadModelStore.verifyFile(file, 3L, digest))
        assertFalse(SileroVadModelStore.verifyFile(file, 4L, digest))
        file.writeText("xyz")
        assertFalse(SileroVadModelStore.verifyFile(file, 3L, digest))
        assertFalse(SileroVadModelStore.verifyFile(file))
    }
}
