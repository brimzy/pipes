package com.nazcarbon.music.data

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import kotlin.random.Random

class MusicRecommendationsTest {
    private fun song(id: String, title: String = "Song", artist: String = "Artist", duration: Long = 200) =
        MusicTrack(id, title, artist, duration, "", "", "https://www.youtube.com/watch?v=$id")

    @Test fun `matching favors original recording and artist over covers`() {
        val wanted = song("spotify", "Blinding Lights", "The Weeknd")
        val original = song("a", "Blinding Lights (Official Audio)", "The Weeknd - Topic")
        val cover = song("b", "Blinding Lights cover", "Other Artist")
        assertTrue(MusicRecommendations.matchScore(wanted, original) > 0.9)
        assertTrue(MusicRecommendations.matchScore(wanted, original) > MusicRecommendations.matchScore(wanted, cover))
    }

    @Test fun `cast credits in YouTube titles distinguish SIX recordings`() {
        listOf(
            Triple("No Way", "Adrianna Hicks", 251L),
            Triple("All You Wanna Do", "Samantha Pauly", 462L),
            Triple("Get Down", "Brittney Mack", 283L),
        ).forEach { (title, performer, duration) ->
            val wanted = song("spotify", title, "SIX, $performer", duration)
            val video = song("video", "SIX (featuring $performer) - $title", "SIX", duration + 1)
            val audio = song("audio", "$title (feat. $performer)", "SIX", duration + 1)
            assertTrue(MusicRecommendations.matchScore(wanted, video) > 0.9)
            assertTrue(MusicRecommendations.matchScore(wanted, audio) > 0.9)
            for (other in listOf("$title (Korean Version)", "$title (한국어)", "$title (Sing-A-Long)")) {
                assertEquals(0.0, MusicRecommendations.matchScore(wanted, song("other", other, "SIX", duration)), 0.0)
            }
            assertEquals(0.0, MusicRecommendations.matchScore(wanted, song("other", title, "SIX", duration - 11)), 0.0)
        }
    }

    @Test fun `Hamilton accepts an individual cast member and preserves requested variants`() {
        val wanted = song("spotify", "Alexander Hamilton", "Leslie Odom Jr., Daveed Diggs, Original Broadway Cast of Hamilton", 236)
        val lead = song("lead", wanted.title, "Leslie Odom Jr.", 237)
        assertTrue(MusicRecommendations.matchScore(wanted, lead) > 0.8)
        assertTrue(MusicRecommendations.recordingQueries(wanted).first().contains("Original Broadway Cast of Hamilton"))
        val cast = song("cast", "The Reynolds Pamphlet", "Original Broadway Cast of Hamilton", 128)
        val channel = song("video", "The Reynolds Pamphlet from HAMILTON", "Hamilton", 129)
        assertTrue(MusicRecommendations.matchScore(cast, channel) > 0.55)
        assertEquals(0.0, MusicRecommendations.matchScore(cast, channel.copy(title = "The Reynolds Pamphlet (Instrumental)")), 0.0)
        for (suffix in listOf("Instrumental", "Karaoke", "Reprise", "Korean Version")) {
            val variant = lead.copy(title = "${lead.title} ($suffix)")
            assertEquals(0.0, MusicRecommendations.matchScore(wanted, variant), 0.0)
            assertTrue(MusicRecommendations.matchScore(variant, variant) > 0.9)
        }
    }

    @Test fun `fallback recognizes stylized names and credited lyric videos`() {
        val cases = listOf(
            song("1", "agoraphobic", "CORPSE", 129) to song("v", "🌧️ 𝘢𝘨𝘰𝘳𝘢𝘱𝘩𝘰𝘣𝘪𝘤 🌧️", "CORPSE", 130),
            song("2", "TIMEBOMB", "izna", 171) to song("v", "izna 'TIMEBOMB' Lyrics (이즈나 TIMEBOMB 가사)", "Lyrics", 178),
            song("3", "Curious", "UNIS", 191) to song("v", "Curious (너만 몰라)", "UNIS", 192),
            song("4", "Gaston", "Josh Gad, Luke Evans, Ensemble - Beauty and the Beast", 265) to
                song("v", "Josh Gad & Luke Evans - Gaston (lyric video)", "Musical Waffle Lyrics", 265),
            song("5", "Last Friday Night (T.G.I.F.)", "Katy Perry", 230) to
                song("v", "Katy Perry - Last Friday Night (T.G.I.F) [Lyrics]", "Unique Sound", 231),
            song("6", "Your Fault", "Lilla Crawford, James Corden, Anna Kendrick", 117) to
                song("v", "Your Fault - Into the Woods (Original Motion Picture Soundtrack)", "Into the Woods", 118),
        )
        for ((wanted, video) in cases) {
            assertTrue(wanted.title, MusicRecommendations.fallbackScore(wanted, video) > 0)
            for (suffix in listOf("Instrumental", "Karaoke", "Korean Version", "Cover", "Reaction")) {
                assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, video.copy(title = "${video.title} ($suffix)")), 0.0)
            }
            assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, video.copy(durationSeconds = 0)), 0.0)
            assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, video.copy(durationSeconds = 700)), 0.0)
        }
    }

    @Test fun `fallback rejects a title alone or the wrong cast`() {
        val wanted = song("1", "No Way", "SIX, Adrianna Hicks", 251)
        for (title in listOf("No Way", "No Way (Korean Version)", "SIX - No Way (feat. Renée Lamb)")) {
            assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, song("v", title, "Lyrics", 251)), 0.0)
        }
    }

    @Test fun `radio excludes seed duplicates spoken content and long mixes`() {
        val seed = song("seed", "Seed")
        val candidates = listOf(seed, song("a", "Fresh song"), song("b", "Fresh song"),
            song("c", "Artist interview"), song("d", "Hour mix", duration = 3600))
        val radio = MusicRecommendations.radio(seed, candidates, Random(7))
        assertEquals(listOf("a"), radio.map { it.id })
    }

    @Test fun `radio randomizes while preserving its candidate set`() {
        val candidates = (0..19).map { song("id$it", "Song $it", "Artist $it") }
        val a = MusicRecommendations.radio(song("seed", "Seed"), candidates, Random(1))
        val b = MusicRecommendations.radio(song("seed", "Seed"), candidates, Random(2))
        assertEquals(candidates.map { it.id }.toSet(), a.map { it.id }.toSet())
        assertNotEquals(a.map { it.id }, b.map { it.id })
    }

    @Test fun `radio starts within the relevant source window across random seeds`() {
        val candidates = (0..29).map { song("id$it", "Song $it", "Artist $it") }
        repeat(100) { seed ->
            val radio = MusicRecommendations.radio(song("seed", "Seed", "Origin"), candidates, Random(seed))
            assertTrue(radio.first() in candidates.take(5))
            assertEquals(candidates.size, radio.size)
        }
    }

    @Test fun `radio avoids consecutive artists when alternatives exist`() {
        val seed = song("seed", "Seed", "Artist A")
        val candidates = (0..9).map { song("a$it", "A $it", "Artist A") } +
            (0..9).map { song("b$it", "B $it", "Artist B") }
        val radio = MusicRecommendations.radio(seed, candidates, Random(7))
        assertEquals("Artist B", radio.first().artist)
        assertTrue(radio.zipWithNext().all { (a, b) -> a.artist != b.artist })
    }

    @Test fun `discovery excludes recordings from previous pages even with new source ids`() {
        val heard = song("heard", "Fresh song (Official Audio)", "Artist - Topic")
        val fresh = song("fresh", "Another song", "Other Artist")
        val candidates = listOf(heard, song("upload", "Fresh song", "Artist"),
            song("same-url", "Different metadata").copy(pageUrl = heard.pageUrl), fresh)
        val batch = MusicRecommendations.discovery(song("seed", "Seed"), candidates, listOf(heard), Random(7))
        assertEquals(listOf(fresh), batch)
    }

    @Test fun `discovery returns empty when all candidates were already shown`() {
        val heard = song("heard", "Fresh song")
        assertTrue(MusicRecommendations.discovery(song("seed", "Seed"), listOf(heard), listOf(heard), Random(7)).isEmpty())
    }

    @Test fun `music radio parser rejects user videos and reads song metadata`() {
        fun row(type: String, id: String) = """{"playlistPanelVideoRenderer":{"videoId":"$id","title":{"runs":[{"text":"Song"}]},"longBylineText":{"runs":[{"text":"Artist • 1M views"}]},"lengthText":{"runs":[{"text":"3:25"}]},"navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":{"watchEndpointMusicConfig":{"musicVideoType":"$type"}}}}}}"""
        val data = JSONObject("""{"contents":[${row("MUSIC_VIDEO_TYPE_ATV", "song1234567")},${row("MUSIC_VIDEO_TYPE_UGC", "video123456") }]}""")
        val tracks = NewPipeMusicSource().parseMusicRadio(data)
        assertEquals(1, tracks.size)
        assertEquals("Artist", tracks.single().artist)
        assertEquals(205L, tracks.single().durationSeconds)
    }
    @Test fun `radio retains a full thirty-song batch when source has enough recordings`() {
        val candidates = (0 until 70).map { song("id$it", "Song $it", "Artist $it") }
        val radio = MusicRecommendations.radio(song("seed", "Seed"), candidates, Random(3))
        assertEquals(30, radio.size)
        assertEquals(30, radio.map { it.pageUrl }.distinct().size)
    }

    @Test fun `radio parses songs when source omits optional music type metadata`() {
        val response = JSONObject("""{"contents":[{"playlistPanelVideoRenderer":{
            "videoId":"0yJ2kIH-Zpk","title":{"runs":[{"text":"Song"}]},
            "longBylineText":{"runs":[{"text":"Artist"}]},"lengthText":{"runs":[{"text":"3:25"}]}
        }}]}""")
        assertEquals(205L, NewPipeMusicSource().parseMusicRadio(response).single().durationSeconds)
    }

    @Test fun `exhausted source mixes can reuse older related songs without duplicating upcoming entries`() {
        val seed = song("seed", "Current")
        val queued = song("queued", "Already next")
        val recent = song("recent", "Just heard")
        val older = song("older", "Older related song")
        val result = MusicRecommendations.continuation(seed, listOf(seed, queued, recent, older), listOf(seed, queued), listOf(recent))
        assertEquals(listOf(older), result)
    }

    @Test fun `a small radio catalog keeps playing when every related recording was recently heard`() {
        val seed = song("seed", "Current")
        val heard = song("heard", "Related song")
        assertEquals(listOf(heard), MusicRecommendations.continuation(seed, listOf(seed, heard), listOf(seed), listOf(heard)))
    }

    @Test fun `continuation never repeats the current song or an already queued recording`() {
        val seed = song("seed", "Current")
        val queued = song("queued", "Already next")
        assertTrue(MusicRecommendations.continuation(seed, listOf(seed, queued), listOf(seed, queued), emptyList()).isEmpty())
    }

}
