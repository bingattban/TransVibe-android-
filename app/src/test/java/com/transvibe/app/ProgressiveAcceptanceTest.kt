package com.transvibe.app

import com.transvibe.app.processing.LiveSubtitleRange
import com.transvibe.app.processing.ProgressivePlayback
import com.transvibe.app.processing.ProgressiveSeekPolicy
import org.junit.Assert.*
import org.junit.Test

class ProgressiveAcceptanceTest {
    private val published = ProgressivePlayback("job").advance(180_000_000L, true)
    private val page = LiveSubtitleRange.forPosition(60_000L, 180_000_000L)!!
    private val loaded = published.copy(readyThroughUs = page.endUs)

    @Test fun aLoadedPageCannotAuthorizeAnotherJobOrResetCoverage() {
        assertTrue(ProgressiveSeekPolicy.canUsePage(published, loaded, page, 65_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(published.copy(jobId = "other"), loaded, page, 65_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(null, loaded, page, 65_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(ProgressivePlayback("job").advance(8_000_000, true), loaded, page, 65_000))
    }

    @Test fun aPublishedPrefixDoesNotAuthorizeUnloadedOrWrongPage() {
        assertFalse(ProgressiveSeekPolicy.canUsePage(published, loaded, page, 10_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(published, null, page, 65_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(published, loaded, null, 65_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(published, loaded, page, 179_900))
    }

    @Test fun aStoppedAttemptRejectsUnreachableSeekButKeepsSavedPrefix() {
        val stopped = published.stop()
        assertTrue(ProgressiveSeekPolicy.cannotReach(stopped, 200_000))
        assertFalse(ProgressiveSeekPolicy.cannotReach(stopped, 65_000))
        assertFalse(ProgressiveSeekPolicy.cannotReach(published, 200_000))
        assertTrue(ProgressiveSeekPolicy.cannotReach(null, 0))
    }

    @Test fun stoppedPrefixCanPlayRemainingSafeTailWithoutWaitingForever() {
        val stopped = published.stop()
        assertTrue(ProgressiveSeekPolicy.canResume(stopped, 179_000, 300_000))
        assertFalse(ProgressiveSeekPolicy.canResume(stopped, 180_000, 300_000))
        assertFalse(ProgressiveSeekPolicy.canResume(published, 179_000, 300_000))
    }

    @Test fun completedJobStillRequiresMatchingLoadedPage() {
        val done = published.finish(300_000_000)
        assertFalse(ProgressiveSeekPolicy.cannotReach(done, 250_000))
        assertFalse(ProgressiveSeekPolicy.canUsePage(done, loaded, page, 250_000))
        val finalPage = LiveSubtitleRange.forPosition(250_000, done.readyThroughUs)!!
        assertTrue(ProgressiveSeekPolicy.canUsePage(done, done, finalPage, 299_999))
    }
}
