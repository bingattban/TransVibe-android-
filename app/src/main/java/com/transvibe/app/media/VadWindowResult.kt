package com.transvibe.app.media

import com.transvibe.app.domain.SpeechRegion

/** A successful native empty result is distinct from an unavailable/failed VAD. */
data class VadWindowResult(
    val regions: List<SpeechRegion>,
    val verifiedNative: Boolean
)
