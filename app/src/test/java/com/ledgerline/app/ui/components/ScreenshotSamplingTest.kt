package com.ledgerline.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Thumbnail downsampling must bound the longest edge: a wide-but-short
 * capture must not decode at full size just because its short edge is small.
 */
class ScreenshotSamplingTest {

    @Test
    fun `wide but short image still downsamples`() {
        // 4000x800 at a 512 target: halves twice (1000x200), not zero times.
        assertEquals(4, sampleSizeFor(4000, 800, 512))
    }

    @Test
    fun `tall but narrow image still downsamples`() {
        assertEquals(4, sampleSizeFor(800, 4000, 512))
    }

    @Test
    fun `typical phone screenshot`() {
        // 4032x3024 -> 1008x756 at sample 4 (longest edge just under 2x target).
        assertEquals(4, sampleSizeFor(4032, 3024, 512))
    }

    @Test
    fun `square image behaves as before`() {
        assertEquals(2, sampleSizeFor(2000, 2000, 512))
    }

    @Test
    fun `already small images are untouched`() {
        assertEquals(1, sampleSizeFor(512, 512, 512))
        assertEquals(1, sampleSizeFor(100, 100, 512))
        assertEquals(1, sampleSizeFor(300, 200, 512))
    }

    @Test
    fun `huge images cap at 64`() {
        assertEquals(64, sampleSizeFor(20000, 20000, 100))
    }

    @Test
    fun `degenerate inputs stay at 1`() {
        assertEquals(1, sampleSizeFor(0, 100, 512))
        assertEquals(1, sampleSizeFor(100, 0, 512))
        assertEquals(1, sampleSizeFor(4000, 800, 0))
    }
}
