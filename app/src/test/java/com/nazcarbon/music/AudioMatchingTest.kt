package com.nazcarbon.music

import com.nazcarbon.music.data.MusicRecommendations
import com.nazcarbon.music.data.MusicTrack
import org.junit.Assert.*
import org.junit.Test

class AudioMatchingTest {
    @Test fun typoRequiresCorroboration() {
        val wanted = MusicTrack("a", "Moonlight", "Performer", 200, "", "", "")
        val typo = wanted.copy(title = "Moonlighx")
        assertTrue(MusicRecommendations.fallbackScore(wanted, typo) > 0)
        assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, typo.copy(artist = "Other")), 0.0)
        assertEquals(0.0, MusicRecommendations.fallbackScore(wanted, typo.copy(durationSeconds = 240)), 0.0)
    }
}
