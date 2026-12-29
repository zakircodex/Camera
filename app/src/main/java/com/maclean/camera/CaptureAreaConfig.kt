package com.maclean.camera

/**
 * The picture fills the screen from the top down to the buttons, and exactly
 * what is visible there is saved. These are the limits for its shape, given as
 * width divided by height.
 */
object CaptureAreaConfig {
    const val TALLEST_RATIO = 9f / 16f
    const val WIDEST_RATIO = 1f

    /** Below this, 16:9 video fits the picture better than 4:3. */
    const val VIDEO_SHAPE_LIMIT = 0.66f
}
