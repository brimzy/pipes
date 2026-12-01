package com.nazcarbon.music.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFilesTest {
    private val video = "https://www.youtube.com/watch?v=abcdefghijk"
    private val online = MusicTrack(video, "Rain", "Pipes", 180, "", "https://stream.invalid/token", video)

    @Test fun backupRestoresSongOrderAndSpotifySyncWithoutDevicePaths() {
        val local = online.copy(id = "content://media/audio/1", title = "Local", pageUrl = "content://media/audio/1")
        val spotify = online.copy(id = "spotify:abc:0", pageUrl = "spotify-search:abc")
        val source = "0123456789012345678901"
        val album = MusicPlaylist(
            "Mix", listOf(local, online, spotify), isAlbum = true, artworkUri = "file:///private/cover.gif",
            spotifyPlaylistId = source, spotifyTrackIds = listOf(spotify.id), lastSpotifySync = 123,
        )

        val json = PlaylistFiles.encode(listOf(album), backup = true)
        val restored = PlaylistFiles.decode(json).single()
        assertTrue(restored.isAlbum)
        assertEquals(listOf(local.title, online.title, spotify.title), restored.tracks.map { it.title })
        assertEquals(180L, restored.tracks.first().durationSeconds)
        assertTrue(PlaylistFiles.needsAudio(restored.tracks.first()))
        assertEquals(source, restored.spotifyPlaylistId)
        assertEquals(listOf(spotify.id), restored.spotifyTrackIds)
        assertFalse(json.contains("content://"))
        assertFalse(json.contains("file:///"))
        assertFalse(json.contains("stream.invalid"))

        val shared = PlaylistFiles.decode(PlaylistFiles.encode(listOf(album), backup = false)).single()
        assertEquals("", shared.spotifyPlaylistId)
        assertTrue(shared.spotifyTrackIds.isEmpty())
        assertEquals(restored.tracks, shared.tracks)
    }

    @Test fun restoreKeepsExistingCollectionsAndSkipsRepeatImports() {
        val existing = MusicPlaylist("Mix", emptyList())
        val incoming = existing.copy(name = "mix", tracks = listOf(online))

        val added = PlaylistFiles.newCollections(listOf(existing), listOf(incoming))
        assertEquals(listOf("mix (2)"), added.map { it.name })
        assertTrue(PlaylistFiles.newCollections(listOf(existing) + added, listOf(incoming)).isEmpty())
    }

    @Test fun rejectsUnknownVersionsAndDeviceUrisFromImportedFiles() {
        val json = PlaylistFiles.encode(listOf(MusicPlaylist("Mix", listOf(online))), backup = false)
        assertThrows(IllegalArgumentException::class.java) {
            PlaylistFiles.decode(json.replace("\"version\":1", "\"version\":2"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PlaylistFiles.decode(json.replace(video, "content://media/audio/1"))
        }
    }
}
