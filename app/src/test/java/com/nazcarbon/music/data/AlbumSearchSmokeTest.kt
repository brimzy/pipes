package com.nazcarbon.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class AlbumSearchSmokeTest {
    @Test fun `search by title opens a playable album without visiting an artist`() {
        assumeTrue(System.getenv("PIPES_LIVE_DISCOGRAPHY_TEST") == "1")
        val source = NewPipeMusicSource().also { it.initialize() }
        val results = source.searchAlbums("Daft Punk Random Access Memories")
        assertEquals(results.size, results.distinctBy { it.url }.size)
        val album = results.first { it.title.contains("Random Access Memories", true) }
        assertTrue(album.artistName.contains("Daft Punk", true))
        val tracks = source.loadReleaseTracks(album, album.artistName)
        assertTrue(tracks.any { it.title.contains("Get Lucky", true) })
    }
}
