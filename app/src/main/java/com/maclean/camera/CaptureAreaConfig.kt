package com.maclean.camera

/**
 * Phone sensors take 3:4 pictures. The preview frame, the photo and the video
 * all use exactly this shape, so nothing has to be cut away when saving.
 */
object CaptureAreaConfig {
    const val ASPECT_WIDTH = 3
    const val ASPECT_HEIGHT = 4

    /** Width divided by height. */
    const val RATIO = ASPECT_WIDTH.toFloat() / ASPECT_HEIGHT
}
