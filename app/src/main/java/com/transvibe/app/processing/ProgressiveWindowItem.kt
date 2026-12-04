package com.transvibe.app.processing

import com.transvibe.app.domain.AudioSegment

/** One ordered, bounded channel carries speech and explicit end-of-window barriers.
 * A barrier is consumed only after all preceding speech has been persisted.
 */
internal sealed interface ProgressiveWindowItem : AutoCloseable {
    data class Speech(val segment: AudioSegment) : ProgressiveWindowItem {
        override fun close() = segment.close()
    }

    data class WindowEnd(val endUs: Long) : ProgressiveWindowItem {
        override fun close() = Unit
    }
}
