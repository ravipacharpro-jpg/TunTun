package ai.onecore.core.design.joyride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests for the small MIT utilities adapted from fundotinc/joyride. */
class JoyrideKitTest {
    @Test
    fun silenceProducesNoSpeechBands() {
        val spectrum = VoiceSpectrum(16000)
        val bands = spectrum.add(ByteArray(640)) // 20 ms of zero PCM
        assertEquals(VoiceSpectrum.BANDS, bands.size)
        assertTrue(bands.all { it == 0.0 })
    }

    @Test
    fun toneProducesAtLeastOneSpeechBand() {
        val spectrum = VoiceSpectrum(16000)
        val pcm = ByteArray(1280) // 40 ms, enough for one band update
        for (i in pcm.indices step 2) {
            val sample = (Math.sin(i * 0.08) * 12000).toInt().toShort()
            pcm[i] = (sample.toInt() and 0xff).toByte()
            pcm[i + 1] = ((sample.toInt() shr 8) and 0xff).toByte()
        }
        val bands = spectrum.add(pcm) ?: spectrum.add(ByteArray(1280))
        assertTrue(bands.any { it > 0.0 })
    }

    @Test
    fun voiceBarsSpringConvergesToTarget() {
        val bars = VoiceBars()
        val target = DoubleArray(VoiceSpectrum.BANDS) { 0.5 }
        assertTrue(bars.level(target, 100L))
        var moving = true
        var now = 100L
        while (moving && now < 5000L) {
            now += 16L
            moving = bars.advance(now)
        }
        bars.advance(now + 1000L)
        for (h in bars.heights) assertEquals(0.5f, h, 0.01f)
    }

    @Test
    fun cursorIdleAngleStaysBounded() {
        val idle = CursorIdle()
        idle.move(1000L, 300L)
        for (t in 1000L..6000L step 100L) {
            assertTrue(idle.angle(t) in -5f..5f)
        }
    }
}
