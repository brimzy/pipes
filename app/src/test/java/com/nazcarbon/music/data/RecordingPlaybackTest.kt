package com.nazcarbon.music.data

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class RecordingPlaybackTest {
    private val song = MusicTrack("spotify:abc:42:2", "Side To Side", "Ariana Grande, Nicki Minaj",
        226, "", "", "spotify-search:abc")
    private val first = song.copy(pageUrl = "https://www.youtube.com/watch?v=psuGCpXaDMU")
    private val second = song.copy(pageUrl = "https://www.youtube.com/watch?v=c-03LZrmMvA")

    private fun match(track: MusicTrack, excluded: String?): MusicTrack {
        if (excluded == null) return if (track.pageUrl == song.pageUrl) first else track
        assertEquals(song.pageUrl, track.pageUrl)
        assertEquals(first.pageUrl, excluded)
        return second
    }

    @Test fun `already imported and previously resolved entries recover without a sync`() {
        val saved = PlaylistStore.encode(listOf(MusicPlaylist("Imported", listOf(song, first))))
        val tracks = PlaylistStore.decode(saved).single().tracks
        assertEquals(2, tracks.size)
        for (item in tracks) {
            val queued = PlaybackStreams.decode(PlaybackStreams.encode(item))!!
            val result = RecordingPlayback.resolve(queued, 2, ::match) { candidate, alternate ->
                assertFalse(alternate)
                candidate.copy(title = "Video title", artist = "Uploader", streamUrl = "new audio")
            }
            assertEquals(second.copy(streamUrl = "new audio"), result)
        }
    }

    @Test fun `failed extraction tries a second recording immediately`() {
        val tried = mutableListOf<String>()
        val result = RecordingPlayback.resolve(song, 0, ::match) { candidate, _ ->
            tried += candidate.pageUrl
            if (candidate == first) throw IOException("unavailable")
            candidate
        }
        assertEquals(listOf(first.pageUrl, second.pageUrl), tried)
        assertEquals(second, result)
    }

    @Test fun `direct videos stay on their original page and cancellation stops work`() {
        val direct = first.copy(id = first.pageUrl)
        assertNull(RecordingPlayback.searchSource(song.copy(pageUrl = "content://audio/1")))
        assertThrows(IOException::class.java) {
            RecordingPlayback.resolve(direct, 2, ::match) { _, _ -> throw IOException() }
        }
        assertThrows(CancellationException::class.java) {
            RecordingPlayback.resolve(song, 0, { _, excluded -> assertNull(excluded); first }) { _, _ ->
                throw CancellationException()
            }
        }
    }

    @Test fun `player retries change audio container before dropping bitrate`() {
        val streams = listOf("webm 160", "webm 140", "mp4 128")
        fun select(items: List<String>, alternate: Boolean) =
            RecordingPlayback.selectFormat(items, alternate) { it.substringBefore(' ') }
        assertEquals("webm 160", select(streams, false))
        assertEquals("mp4 128", select(streams, true))
        assertEquals("webm 140", select(streams.take(2), true))
        assertEquals("webm 160", select(streams.take(1), true))
        assertNull(select(emptyList(), true))
        val order = mutableListOf<Boolean>()
        var current = song
        for (attempt in 0..3) {
            current = RecordingPlayback.resolve(current, attempt, ::match) { candidate, alternate ->
                order += alternate
                candidate
            }
        }
        assertEquals(second, current)
        assertEquals(listOf(false, true, false, true), order)
    }

    @Test fun `stall recovery prefers a lighter stream and ignores unknown rates`() {
        val rates = listOf(160, 128, 64, 0, -1)
        assertEquals(64, RecordingPlayback.selectFormat(rates, true, { it }) { "opus" })
        assertEquals(160, RecordingPlayback.selectFormat(rates, false) { "opus" })
        assertEquals("aac", RecordingPlayback.selectFormat(listOf("opus", "aac"), true, { 128 }) { it })
    }
}
