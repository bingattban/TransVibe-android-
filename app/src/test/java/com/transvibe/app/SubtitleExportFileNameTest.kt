package com.transvibe.app

import com.transvibe.app.subtitles.SubtitleExportFileName
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleExportFileNameTest {
    @Test fun originalNameForBothFormats() {
        assertEquals("Movie.srt", SubtitleExportFileName.fromMediaTitle("Movie.mp4", false))
        assertEquals("Movie.vtt", SubtitleExportFileName.fromMediaTitle("Movie.mp4", true))
    }

    @Test fun preservesArabicSpacesDotsAndCase() {
        assertEquals("الفيلم العربي 2026.1080p.srt",
            SubtitleExportFileName.fromMediaTitle("الفيلم العربي 2026.1080p.MKV", false))
        assertEquals("Kung Fu Panda.vtt",
            SubtitleExportFileName.fromMediaTitle("Kung Fu Panda.mkv", true))
    }

    @Test fun extensionlessOrUnknownSuffixIsNotTruncated() {
        assertEquals("Movie.2026.srt", SubtitleExportFileName.fromMediaTitle("Movie.2026", false))
        assertEquals("Movie.vtt", SubtitleExportFileName.fromMediaTitle("Movie", true))
        assertEquals(".mp4.srt", SubtitleExportFileName.fromMediaTitle(".mp4", false))
    }

    @Test fun unsafeSeparatorsAndBlankNamesAreHandled() {
        assertEquals("a_b_c.srt", SubtitleExportFileName.fromMediaTitle("a/b\\c.mp4", false))
        assertEquals("video.vtt", SubtitleExportFileName.fromMediaTitle(" ", true))
        assertEquals("video.srt", SubtitleExportFileName.fromMediaTitle("..", false))
    }
}
