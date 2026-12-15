package com.nazcarbon.music

import com.nazcarbon.music.data.MusicTrack
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ListeningTest {
    private fun song(i: Int) = MusicTrack("$i", "Song $i", "Artist", 120, "", "expiring", "content://music/$i")

    @Test fun bookmarksKeepOrderAndPositionWithoutPlaybackLinks() {
        val saved = Bookmark(listOf(song(2), song(1), song(2)), 1, 54321, true, 2)
        val json = saved.encode()
        assertFalse(json.contains("expiring"))
        assertEquals(saved.copy(songs = saved.songs.map { it.copy(streamUrl = "") }), Bookmark.decode(json))
        assertNull(Bookmark.decode(saved.copy(index = 3).encode()))
        assertNull(Bookmark.decode("invalid"))
    }

    @Test fun flowInterleavesPoolsWithoutRepeats() {
        val familiar = (1..30).map(::song)
        val new = (30..60).map(::song)
        val result = mix(familiar, new, .5f)
        assertEquals(24, result.distinct().size)
        assertEquals(12, result.count { it in familiar })
        assertEquals(familiar.take(24), mix(familiar, new, 0f))
        assertTrue(mix(familiar, new, 1f).none { it in familiar })
        assertEquals(new.take(24), mix(emptyList(), new, .1f))
    }

    @Test fun pulseTrainAnalysisSurvivesBufferBoundaries() {
        val scan = AudioScan()
        val rate = 8000
        var start = 0
        while (start < rate * 12) {
            val n = minOf(937, rate * 12 - start)
            val data = ByteBuffer.allocate(2*n).order(ByteOrder.LITTLE_ENDIAN)
            repeat(n) { data.putShort(if ((it + start) % 4000 < 80) 16384 else 0) }
            data.flip()
            scan.accept(data, 1, start.toLong(), rate)
            assertEquals(0, data.position())
            start += n
        }
        val result = scan.finish(start.toLong(), rate)
        assertEquals(120, result.tempo)
        assertEquals(-6.02, result.peak, .01)
        assertEquals(-23.01, result.rms, .01)
        assertEquals(result, TrackAnalysis.decode(result.encode()))
        assertEquals(0L, result.fadeTo(null, 0))
        assertTrue(result.fadeTo(result.copy(tempo = 75), 8000) < result.fadeTo(result, 8000))
        assertEquals(1000L, result.fadeTo(result, 1000))
    }

    @Test fun integratedLevelAndGainForStereoTone() {
        val meter = LoudnessMeter(48000, 2)
        repeat(48000 * 3) { i ->
            val sample = (16384 * kotlin.math.sin(i * 2 * Math.PI / 48)).toInt()
            meter.sample(0, sample)
            meter.sample(1, sample)
        }
        val level = requireNotNull(meter.integrated())
        assertEquals(-6.02, level, .1)
        val stats = TrackAnalysis(0, -9.0, -6.0, 0, 0, level)
        assertEquals(.317f, stats.normalizedVolume, .01f)
        assertEquals(1f, stats.copy(lufs = -23.0).normalizedVolume, 0f)
        assertNull(LoudnessMeter(44100, 1).integrated())
    }

    @Test fun silenceHasNoTempo() {
        val scan = AudioScan()
        scan.accept(ByteBuffer.allocate(160000), 1, 0, 8000)
        assertEquals(0, scan.finish(80000, 8000).tempo)
    }
}
