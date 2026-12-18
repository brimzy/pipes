package com.nazcarbon.music.data

import org.junit.Assert.*
import org.junit.Test

class PlaylistStreamTest {
    private fun song(url: String) = MusicTrack(url, "Song", "Artist", 180, "", "", url)
    private val first = song("https://music.youtube.com/watch?v=aaaaaaaaaaa&list=PL123")
    private val second = song("https://youtu.be/bbbbbbbbbbb")
    private val third = song("https://www.youtube.com/watch?v=ccccccccccc")

    @Test fun importedQueueStartsAtSelectedVideoAndPreservesOrder() {
        val json = PlaylistFiles.encode(listOf(MusicPlaylist("Mix", listOf(first, second, third))), false)
        val songs = PlaylistFiles.decode(json).single().tracks.map {
            PlaybackStreams.decode(PlaybackStreams.encode(it))!!
        }
        val ordered = PlaybackOrder.sequence(songs, songs[1], false)
        assertEquals("https://www.youtube.com/embed/bbbbbbbbbbb?playsinline=1&playlist=bbbbbbbbbbb,ccccccccccc",
            YouTubeLinks.embedUrl(ordered.first(), ordered.drop(1)))
    }

    @Test fun privateAndUnrelatedSourcesNeverReachThePlayer() {
        for (other in listOf("content://music/1", "spotify-search:abc", "https://youtube.com.invalid/watch?v=abcdefghijk")) {
            assertNull(YouTubeLinks.embedUrl(song(other), listOf(first)))
            assertEquals("https://www.youtube.com/embed/aaaaaaaaaaa?playsinline=1",
                YouTubeLinks.embedUrl(first, listOf(song(other), second)))
        }
    }
}
