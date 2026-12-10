package com.aryan.reader.shared.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedAndroidImageSampleSizeTest {

    @Test
    fun `large scans are downsampled to the page target`() {
        assertEquals(2, sharedAndroidImageSampleSize(4000, 3000, 2048))
        assertEquals(2, sharedAndroidImageSampleSize(2049, 2049, 2048))
        assertEquals(1, sharedAndroidImageSampleSize(2048, 2048, 2048))
    }

    @Test
    fun `small or invalid dimensions keep full resolution`() {
        assertEquals(1, sharedAndroidImageSampleSize(640, 480, 2048))
        assertEquals(1, sharedAndroidImageSampleSize(0, 0, 2048))
    }
}
