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
    fun dcAndNyquistBinsAreNotTreatedAsComplexFrequencyPairs() {
        val fft = ByteArray(512)
        fft[0] = 127
        fft[1] = 127
        val bars = MediaFftReducer.reduce(fft)
        assertTrue(bars.all { it == 0f })
    }

    @Test
    fun lowFrequencyBinUsesAndroidRealImaginaryOffsets() {
        val fft = ByteArray(512)
        fft[2] = 120
        fft[3] = 120
        val bars = MediaFftReducer.reduce(fft)
        assertTrue(bars.first() > 0f)
        assertEquals(0f, bars.last(), 0.0001f)
    }

    @Test
    fun dominantHighFrequencyBinRaisesUpperBand() {
        val fft = ByteArray(512)
        val bin = 245
        fft[bin * 2] = 120
        fft[bin * 2 + 1] = 120
        val bars = MediaFftReducer.reduce(fft)
        assertTrue(bars.last() > 0f)
        assertEquals(0f, bars.first(), 0.0001f)
    }

    @Test
    fun malformedFftBufferProducesZeroBars() {
        val bars = MediaFftReducer.reduce(ByteArray(5))
        assertEquals(MediaFftReducer.BAR_COUNT, bars.size)
        assertTrue(bars.all { it == 0f })
    }
}
