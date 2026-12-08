package com.transvibe.app.subtitles

/** Bound texture allocation and reserve safe margins in the encoded video frame. */
internal data class BurnInLayoutBounds(
    val widthPx: Int, val maxHeightPx: Int, val paddingPx: Int,
    val preferredTextPx: Int, val minimumTextPx: Int
) {
    companion object {
        fun forFrame(width: Int, height: Int): BurnInLayoutBounds {
            require(width >= 32 && height >= 32) { "MP4_FRAME_TOO_SMALL" }
            val w = (width.toLong() * 9 / 10).coerceAtMost(1920L).toInt()
            val h = (height.toLong() * 42 / 100).coerceAtMost(720L).toInt()
            val shortSide = minOf(width, height)
            val padding = (shortSide / 80).coerceIn(2, 24)
            val preferred = (shortSide / 18).coerceIn(8, 80)
            val minimum = (preferred * 2 / 3).coerceAtLeast(6)
            return BurnInLayoutBounds(w, h, padding, preferred, minimum)
        }
    }
}
