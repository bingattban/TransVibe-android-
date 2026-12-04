package com.transvibe.app

import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.subtitles.SubtitleFileFormatter
import org.junit.Assert.*
import org.junit.Test

class SubtitleFileFormatterTest {
    private fun cue(id: String = "1", start: Long = 0, end: Long = 1_000_000,
                    text: String = "Hello", translated: String? = "مرحبا") =
        SubtitleCue(id, listOf(id), start, end, text, translated, modelId = "m", engineId = "e")

    @Test fun srtKeepsEditsAndBilingualOrder() {
        val edited = cue().copy(userEditedOriginal = "Edited", userEditedTranslation = "أهلاً")
        assertEquals("1\n00:00:00,000 --> 00:00:01,000\nأهلاً\nEdited\n\n",
            SubtitleFileFormatter.format(listOf(edited), true, false))
    }

    @Test fun vttEscapesPlainTextAndKeepsUnicode() {
        val row = cue(translated = "العربية <tag> & -->")
        assertEquals("WEBVTT\n\n1\n00:00:00.000 --> 00:00:01.000\nالعربية &lt;tag&gt; &amp; --&gt;\n\n",
            SubtitleFileFormatter.format(listOf(row), false, true))
    }

    @Test fun multilinePayloadCannotInsertEmptyBlocks() {
        val row = cue(translated = "سطر أول\r\n\r\n \rسطر ثان\u0000")
        assertTrue(SubtitleFileFormatter.format(listOf(row), false, false).endsWith("سطر أول\nسطر ثان\n\n"))
    }

    @Test fun sortsAndRenumbersWithoutMutatingInput() {
        val late = cue("late", 2_000_000, 3_000_000, translated = "late")
        val early = cue("early", 0, 1_000_000, translated = "early")
        val input = listOf(late, early)
        val out = SubtitleFileFormatter.format(input, false, false)
        assertTrue(out.indexOf("early") < out.indexOf("late"))
        assertTrue(out.contains("\n\n2\n00:00:02,000"))
        assertEquals(late, input[0])
    }

    @Test fun tinyPositiveDurationDoesNotCollapseToZero() {
        val row = cue(start = 1001, end = 1999)
        assertTrue(SubtitleFileFormatter.format(listOf(row), false, false)
            .contains("00:00:00,001 --> 00:00:00,002"))
    }

    @Test fun invalidIntervalsAndEmptyCuesAreRejected() {
        for (row in listOf(cue(start = -1), cue(start = 5, end = 5), cue(start = 5, end = 4),
            cue(text = " ", translated = ""))) {
            assertTrue(runCatching { SubtitleFileFormatter.format(listOf(row), false, false) }.isFailure)
        }
        assertTrue(runCatching { SubtitleFileFormatter.format(emptyList(), false, true) }.isFailure)
    }

    @Test fun missingTranslationFallsBackToEditedOriginal() {
        val row = cue(translated = null).copy(userEditedOriginal = "Corrected")
        assertTrue(SubtitleFileFormatter.format(listOf(row), true, true).endsWith("Corrected\n\n"))
    }

    @Test fun longVideosKeepHoursAndMillisecondPrecision() {
        val row = cue(start = 360_000_123_000L, end = 360_001_456_000L)
        assertTrue(SubtitleFileFormatter.format(listOf(row), false, true)
            .contains("100:00:00.123 --> 100:00:01.456"))
    }
}
