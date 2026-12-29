package com.example.dynamicglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFftReducerTest {
    @Test
    fun silenceProducesZeroBars() {
        val bars = MediaFftReducer.reduce(ByteArray(512))
        assertEquals(MediaFftReducer.BAR_COUNT, bars.size)
        assertTrue(bars.all { it == 0f })
    }

    @Test
    fun outputIsBoundedAndHasRequestedCount() {
        val fft = ByteArray(512) { index -> if (index % 3 == 0) 120.toByte() else (-80).toByte() }
        val bars = MediaFftReducer.reduce(fft, 7)
        assertEquals(7, bars.size)
        assertTrue(bars.all { it in 0f..1f })
    }

    @Test
    fun dominantHighFrequencyBinRaisesUpperBand() {
        val fft = ByteArray(512)
        val bin = 180
        fft[bin * 2 - 1] = 120
        fft[bin * 2] = 120
        val bars = MediaFftReducer.reduce(fft)
        assertTrue(bars.last() > 0f)
        assertEquals(0f, bars.first(), 0.0001f)
    }
}
