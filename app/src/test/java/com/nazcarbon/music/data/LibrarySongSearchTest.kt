package com.nazcarbon.music.data

import org.junit.Assert.*
import org.junit.Test

class LibrarySongSearchTest {
    private val song = MusicTrack("spotify:new:0", "New Song", "The Artist", 123, "", "", "spotify-search:new")
    @Test fun newlySyncedSongsAppearInSearchWithoutAnOnlineResponse() {
        assertTrue(LibrarySongSearch(emptyList()).merge("song artist", emptyList()).isEmpty())
        val saved = LibrarySongSearch(listOf(MusicPlaylist("Spotify", listOf(song))))
        assertEquals(listOf(song), saved.merge(" SONG artist ", emptyList()))
        assertTrue(saved.merge("other", emptyList()).isEmpty())
    }
    @Test fun savedMatchesLeadOnlineResultsWithoutRepeatingSongsOrPollutingLinks() {
        val saved = LibrarySongSearch(listOf(MusicPlaylist("One", listOf(song)), MusicPlaylist("Two", listOf(song))))
        val online = song.copy(id = "online", pageUrl = "https://youtube.com/watch?v=abc")
        assertEquals(listOf(song, online), saved.merge("new", listOf(song, online)))
        assertEquals(listOf(online), saved.merge("https://open.spotify.com/track/2zfRapW1M3LQ6zngjaANgp", listOf(online)))
        assertTrue(saved.merge("", emptyList()).isEmpty())
    }

    @Test fun repeatedQueriesReuseTheSameLibrarySnapshot() {
        var reads = 0
        val tracks = object : AbstractList<MusicTrack>() {
            override val size = 1000
            override fun get(index: Int): MusicTrack {
                reads++
                return song.copy(id = "$index", title = "Song $index", pageUrl = "spotify-search:$index")
            }
        }
        val index = LibrarySongSearch(listOf(MusicPlaylist("Long", tracks)))
        val initialReads = reads
        for (text in listOf("s", "song", "song 9", "song 999")) {
            assertTrue(index.merge(text, emptyList()).isNotEmpty())
        }
        assertEquals(initialReads, reads)
        assertEquals("999", index.merge("999", emptyList()).single().id)
    }
}
