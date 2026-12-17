package com.nazcarbon.music.data

import org.junit.Assert.*
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import java.io.IOException

class PlaybackSourcesTest {
    private val url = "https://www.youtube.com/watch?v=abcdefghijk"
    private val song = MusicTrack("spotify:abc:1", "One & Two", "A", 120, "", "", "spotify-search:abc")

    @Test fun sharedVideoUsesOneLookupUntilExpiryOrRefresh() {
        var time = 0L
        val cache = PlaybackSources<Int> { time }
        assertEquals(1, cache.get(url) { 1 })
        assertEquals(1, cache.get("https://music.youtube.com/watch?v=abcdefghijk") { error("duplicate") })
        assertEquals(2, cache.get(url, refresh = true) { 2 })
        time += 600_000_000_000L
        assertEquals(3, cache.get(url) { 3 })
    }

    @Test fun verificationIsNotCachedAndDoesNotTriggerAnotherSpotifyMatch() {
        val cache = PlaybackSources<String>()
        var matches = 0
        val failure = runCatching {
            RecordingPlayback.resolve(song, 0, { _, _ -> matches++; song.copy(pageUrl = url) }) { _, _ ->
                cache.get(url) { throw IOException("queued", SignInConfirmNotBotException("verification")) }
                error("unreachable")
            }
        }.exceptionOrNull()
        assertTrue(failure!!.requiresYouTubeVerification())
        assertFalse(IOException("connection lost").requiresYouTubeVerification())
        assertEquals(1, matches)
        assertEquals("audio", cache.get(url) { "audio" })
    }

    @Test fun externalPlaybackUsesOnlyMusicLinks() {
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", song.copy(pageUrl = url).youtubeMusicUrl())
        assertEquals("https://music.youtube.com/search?q=One+%26+Two+A", song.youtubeMusicUrl())
    }
}
