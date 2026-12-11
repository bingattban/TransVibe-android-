package com.transvibe.app

import com.transvibe.app.diagnostics.RuntimeLogStore
import com.transvibe.app.diagnostics.RuntimeEvent
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RuntimeLogStoreTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun persistsAndRotatesWithinBound() {
        val dir = folder.newFolder()
        val store = RuntimeLogStore(dir, 1024) { 123L }
        repeat(120) { store.append(RuntimeEvent.ASR_RESULT, "segment=$it results=1") }
        val reopened = RuntimeLogStore(dir, 1024)
        assertTrue(reopened.snapshot().contains("segment=119"))
        assertTrue(reopened.historyTruncated())
        assertFalse(reopened.snapshot().contains("segment=0 "))
        assertTrue(dir.listFiles()!!.filter { it.extension == "txt" }.sumOf { it.length() } <= 2048)
    }
    @Test fun clearResetsHistoryLossMarker() {
        val dir = folder.newFolder()
        val store = RuntimeLogStore(dir, 1024)
        repeat(150) { store.append(RuntimeEvent.ASR_RESULT, "segment=$it results=1") }
        assertTrue(store.historyTruncated())
        store.clear()
        assertFalse(RuntimeLogStore(dir, 1024).historyTruncated())
        assertEquals("", store.snapshot())
    }
    @Test fun detailPreferenceSurvivesReopenAndClear() {
        val dir = folder.newFolder()
        val store = RuntimeLogStore(dir)
        store.append(RuntimeEvent.ASR_INPUT, "samples=16000", true)
        assertEquals("", store.snapshot())
        store.setDetailed(true)
        store.append(RuntimeEvent.ASR_INPUT, "samples=16000", true)
        val reopened = RuntimeLogStore(dir)
        assertTrue(reopened.detailed())
        assertTrue(reopened.snapshot().contains("samples=16000"))
        reopened.clear()
        assertEquals("", reopened.snapshot())
        assertTrue(reopened.detailed())
        reopened.setDetailed(false)
        assertFalse(RuntimeLogStore(dir).detailed())
    }
    @Test fun rejectsRawPayloadsAndMultilineInjection() {
        val store = RuntimeLogStore(folder.newFolder())
        for (payload in listOf("raw transcript", "path=/private/video.mp4", "message=hello\nworld", "x=" + "a".repeat(100))) {
            try {
                store.append(RuntimeEvent.PROCESS_FAILURE, payload)
                fail("accepted unsafe fields")
            } catch (_: IllegalArgumentException) {}
        }
        assertEquals("", store.snapshot())
    }
    @Test fun basicErrorsRemainEnabledWhenDetailDisabled() {
        val store = RuntimeLogStore(folder.newFolder())
        store.append(RuntimeEvent.TRANSLATION_FAILURE, "code=TRANSLATION_PACK_MISSING source=hi target=ar")
        assertTrue(store.snapshot().contains("TRANSLATION_PACK_MISSING"))
    }
}
