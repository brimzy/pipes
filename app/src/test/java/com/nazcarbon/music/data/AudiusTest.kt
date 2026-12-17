package com.nazcarbon.music.data

import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import java.net.HttpURLConnection
import java.net.URL

class AudiusTest {
    private val wanted = MusicTrack("spotify:abc:1", "Unlucky (Work in progress)", "deadmau5", 362, "", "", "spotify-search:abc")
    private val candidate = wanted.copy(id = "audius:QxamW", pageUrl = "audius:QxamW",
        title = "deadmau5 - Unlucky (Work in progress)")
    private val blocked = SignInConfirmNotBotException("blocked")

    @Test fun preservesOriginalIdentityOnFallbackAndRejectsDifferentRecordings() {
        val router = PlaybackRouter { Audius.match(it) { listOf(candidate) } }
        val track = router.resolve(wanted) { throw blocked }
        assertEquals(wanted.id, track.id)
        assertEquals(wanted.pageUrl, track.pageUrl)
        assertEquals("Audius", track.audioQuality)
        assertTrue(track.streamUrl.startsWith("https://api.audius.co/"))
        assertNull(Audius.match(wanted) { listOf(candidate.copy(durationSeconds = 390),
            candidate.copy(artist = "Other"), candidate.copy(title = "Unlucky (Work in progress) Remix")) })
        assertSame(blocked, runCatching { router.resolve(wanted.copy(artist = "Other")) { throw blocked } }.exceptionOrNull())
        assertEquals(track, router.resolve(wanted, lastAttempt = true) { error("CDN rejected") })
    }

    @Test fun localPrimaryAndCancelledRequestsDoNotContactAlternate() {
        val router = PlaybackRouter { error("Unexpected fallback") }
        val local = wanted.copy(pageUrl = "content://music/1")
        assertEquals(local.pageUrl, router.resolve(local) { error("online") }.streamUrl)
        assertSame(wanted, router.resolve(wanted) { wanted })
        assertThrows(CancellationException::class.java) { router.resolve(wanted) { throw CancellationException() } }
    }

    @Test fun skipsGatedPrivateUnavailableAndMalformedResults() {
        val row = JSONObject("""{"id":"QxamW","title":"Song","user":{"name":"Artist"},"duration":120,
            "is_stream_gated":false,"is_available":true,"is_streamable":true,"access":{"stream":true}}""")
        fun parse() = Audius.parse(JSONObject().append("data", row))
        assertEquals("audius:QxamW", parse().single().id)
        for (key in listOf("is_stream_gated", "is_unlisted", "is_delete", "is_scheduled_release")) {
            row.put(key, true)
            assertTrue(parse().isEmpty())
            row.put(key, false)
        }
        row.put("is_available", false)
        assertTrue(parse().isEmpty())
        row.put("is_available", true).put("id", "../private")
        assertTrue(parse().isEmpty())
        row.put("id", "abc").remove("access")
        assertTrue(parse().isEmpty())
    }

    @Test fun audiusTracksRoundTripWithoutPersistingStreamUrls() {
        val playlist = MusicPlaylist("Music", listOf(Audius.stream(candidate, candidate)))
        val saved = PlaylistFiles.decode(PlaylistFiles.encode(listOf(playlist), false)).single().tracks.single()
        assertEquals(candidate.pageUrl, saved.pageUrl)
        assertEquals("", saved.streamUrl)
        assertEquals("Audius", PlaybackRouter().resolve(saved) { error("YouTube") }.audioQuality)
    }

    @Test fun liveFallbackReadsAudioWhenYouTubeRequiresVerification() {
        assumeTrue(System.getenv("PIPES_LIVE_AUDIUS_TEST") == "1")
        val track = PlaybackRouter().resolve(wanted) { throw blocked }
        val connection = URL(track.streamUrl).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Range", "bytes=0-1023")
            assertTrue(connection.responseCode in 200..299)
            assertTrue(connection.contentType.orEmpty().startsWith("audio/"))
            connection.inputStream.use { assertTrue(it.read() >= 0) }
        } finally { connection.disconnect() }
    }
}
