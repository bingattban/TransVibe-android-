package com.transvibe.app

import com.transvibe.app.subtitles.Mp4PublicationPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class Mp4PublicationPolicyTest {
    @Test fun outputNameKeepsOriginalStemAndIsDistinct() {
        assertEquals("فيلم.part-translated.mp4", Mp4PublicationPolicy.filename("فيلم.part.mp4"))
        assertEquals("a_b-translated.mp4", Mp4PublicationPolicy.filename("a/b.mov"))
    }
    @Test fun acceptsNewEmptyTargetAndCompleteWrite() {
        Mp4PublicationPolicy.requireNewDestination("source", "target", 0)
        Mp4PublicationPolicy.requireComplete(1024, 1024, 1024)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsSourceAsDestination() {
        Mp4PublicationPolicy.requireNewDestination("same", "same", 0)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsExistingTarget() {
        Mp4PublicationPolicy.requireNewDestination("source", "target", 100)
    }
    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownTargetSize() {
        Mp4PublicationPolicy.requireNewDestination("source", "target", -1)
    }
    @Test(expected = IllegalStateException::class)
    fun rejectsIncompleteCopy() {
        Mp4PublicationPolicy.requireComplete(1024, 512, 512)
    }
    @Test(expected = IllegalStateException::class)
    fun rejectsProviderSizeMismatch() {
        Mp4PublicationPolicy.requireComplete(1024, 1024, 512)
    }
}
