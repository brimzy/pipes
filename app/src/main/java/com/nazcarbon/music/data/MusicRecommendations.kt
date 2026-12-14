package com.nazcarbon.music.data

import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

object MusicRecommendations {
    private val noise = Regex("\\b(podcast|interview|reaction|tutorial|gameplay|review|explained|documentary|compilation|full album|full concert|playlist|hour mix)\\b", RegexOption.IGNORE_CASE)
    private val variants = Regex("\\b(live|cover|karaoke|nightcore|sped up|slowed|remix)\\b", RegexOption.IGNORE_CASE)
    private fun tokens(value: String): Set<String> = value.lowercase()
        .replace(Regex("\\b(official|audio|video|lyrics|lyric|topic|music)\\b"), " ")
        .split(Regex("[^\\p{L}\\p{N}]+" )).filter { it.isNotBlank() }.toSet()
    private fun similarity(a: Set<String>, b: Set<String>): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0 else a.intersect(b).size.toDouble() / a.union(b).size

    private val alternateRecording = Regex(
        "\\b(instrumentals?|karaoke|backing track|minus one|no vocals?|piano version|reprise|sing[- ]a[- ]long|korean (version|cast|recording)|한국어|한국판)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val hangul = Regex("[가-힣]")

    private fun credits(track: MusicTrack) = track.artist.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    internal fun recordingQueries(track: MusicTrack): List<String> {
        val artists = credits(track)
        val cast = artists.firstOrNull { it.contains("cast of ", true) }
        val lead = artists.firstOrNull().orEmpty()
        return listOf(
            listOfNotNull(track.title, lead, cast ?: artists.getOrNull(1)).distinct().joinToString(" "),
            "${track.title} $lead",
        ).distinct()
    }

    // Only consider these when a normal artist/title match is unavailable.
    private val videoLabels = Regex("\\b(official|audio|video|lyrics|lyric|topic|music|only|explicit|hd)\\b")
    private val localizedCredit = Regex("\\([가-힣 ]+\\)")
    private val punctuation = Regex("[^\\p{L}\\p{N}]+")
    private fun words(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
        .lowercase().replace(punctuation, " ").trim()

    // Preserve letters in non-Latin scripts, including their meaningful combining marks.
    private val latinAccents = Regex("(?<=[\\p{IsLatin}])\\p{M}+")
    private fun folded(value: String) = java.text.Normalizer.normalize(
        java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD).replace(latinAccents, ""),
        java.text.Normalizer.Form.NFC,
    )

    private fun closeName(a: String, b: String): Boolean {
        if (a.length !in 4..128 || b.length !in 4..128) return false
        val x = folded(a)
        val y = folded(b)
        if (x == y) return true
        if (minOf(x.length, y.length) < 7 || abs(x.length - y.length) > 1) return false
        val short = if (x.length <= y.length) x else y
        val long = if (x.length <= y.length) y else x
        val i = short.commonPrefixWith(long).length
        if (short.length < long.length) return long[i].isLetter() && long.removeRange(i, i + 1) == short
        if (!short[i].isLetter() || !long[i].isLetter()) return false
        return short.substring(i + 1) == long.substring(i + 1) ||
            (i + 1 < short.length && short[i] == long[i + 1] && short[i + 1] == long[i] &&
                short.substring(i + 2) == long.substring(i + 2))
    }

    internal fun fallbackScore(wanted: MusicTrack, candidate: MusicTrack): Double {
        if (wanted.durationSeconds <= 0 || candidate.durationSeconds <= 0) return 0.0
        val source = "${wanted.title} ${wanted.artist}"
        val result = "${candidate.title} ${candidate.artist}"
        if (noise.containsMatchIn(candidate.title) ||
            (alternateRecording.findAll(result) + variants.findAll(result)).any { !source.contains(it.value, true) }) return 0.0
        val title = words(wanted.title)
        val lead = words(wanted.artist.substringBefore(','))
        if (title.isEmpty() || lead.isEmpty()) return 0.0
        val raw = words(candidate.title)
        val uploader = words(candidate.artist)
        val channel = uploader.replace(" ", "").removeSuffix("topic").removeSuffix("vevo").removeSuffix("music")
        val artists = credits(wanted).map(::words).filter { it.isNotEmpty() }
        val artistChannel = channel.isNotEmpty() && artists.any { it.replace(" ", "") == channel }
        val delta = candidate.durationSeconds - wanted.durationSeconds
        val clean = words(raw.replace(videoLabels, " "))
        val credited = clean == "$lead $title" || clean == "$title $lead"
        val base = words(wanted.title.substringBefore(" (feat."))
        val cast = artists.filterNot { it.startsWith("ensemble ") }
        val billing = cast.joinToString(" ")
        val creditedCast = cast.size >= 2 && (clean == "$billing $base" || clean == "$base $billing")
        val soloist = lead.substringBefore(" from ")
        val soloVideo = soloist != lead && raw.startsWith("$soloist from ") &&
            uploader.endsWith(" $soloist") && " $title " in " $raw "
        val allCredited = artists.size >= 2 && artists.all { " $it " in " $clean " } &&
            (clean.startsWith("$base ") || clean.endsWith(" $base"))
        val localized = words(candidate.title.replace(localizedCredit, " "))
        val lyricVideo = localized.startsWith("$lead $title lyrics ") ||
            localized.startsWith("$lead $title color coded lyrics")
        val namedVersion = title.endsWith(" $lead version") &&
            words(candidate.title.substringBefore('(')) == title.removeSuffix(" $lead version")
        val soundtrack = raw.startsWith("$title from ")
        val ensemble = wanted.artist.substringAfter("Ensemble - ", "")
        val filmSoundtrack = artists.size >= 3 && uploader.isNotBlank() &&
            raw.startsWith("$title $uploader original motion picture soundtrack")
        val sameShow = ensemble.isNotBlank() && raw.startsWith("$title from ${words(ensemble)} ")
        return when {
            artistChannel && artists.size == 1 && (localized == title || namedVersion) && abs(delta) <= 2 -> 0.79
            artists.size == 1 && abs(delta) <= 1 &&
                ((artistChannel && closeName(title, clean)) ||
                    (title == clean && closeName(lead, uploader))) -> 0.63
            lyricVideo && artists.size == 1 && abs(delta) <= 8 -> 0.69 - abs(delta) * 0.01
            soloVideo && abs(delta) <= 5 -> 0.78
            creditedCast && abs(delta) <= 3 -> 0.76
            artistChannel && (clean == title || credited || soundtrack) && abs(delta) <= 5 -> 0.78
            filmSoundtrack && abs(delta) <= 1 -> 0.66
            sameShow && candidate.artist.endsWith("VEVO", true) && abs(delta) <= 5 -> 0.75
            // Official videos may include extra cast credits and an intro or outro.
            artistChannel && title.split(' ').size >= 4 && raw.startsWith("$title ") &&
                " $lead " in " $raw " && delta in 0..minOf(60L, wanted.durationSeconds / 4) -> 0.65
            allCredited && abs(delta) <= 3 && clean.split(' ').size <=
                base.split(' ').size + artists.sumOf { it.split(' ').size } + 1 -> 0.72
            credited && abs(delta) <= 8 -> 0.70 - abs(delta) * 0.01
            else -> 0.0
        }
    }

    fun matchScore(wanted: MusicTrack, candidate: MusicTrack): Double {
        val source = "${wanted.title} ${wanted.artist}"
        val result = "${candidate.title} ${candidate.artist}"
        if (alternateRecording.findAll(result).any { !source.contains(it.value, true) }) return 0.0
        val artists = credits(wanted).map { tokens(it) }.filter { it.isNotEmpty() }
        val expected = tokens(wanted.title)
        val rawTitle = tokens(candidate.title)
        val embedded = artists.filter { rawTitle.containsAll(it) }
        val extraCredits = embedded.flatten().toSet() - expected
        val title = similarity(expected, rawTitle - extraCredits - setOf("feat", "featuring", "ft"))
        val performers = tokens(candidate.artist)
        val shared = artists.filter { performers.containsAll(it) }
        if (artists.size > 1 && hangul.containsMatchIn(result) && !hangul.containsMatchIn(source) &&
            (shared + embedded).distinct().size < 2) return 0.0
        // A cast recording can be uploaded by the show's own channel.
        val showChannel = credits(wanted).any { credit ->
            credit.contains("cast of ", true) && tokens(credit.lowercase().substringAfter("cast of ")) == performers
        }
        val artist = if (shared.isNotEmpty() || showChannel) 1.0 else similarity(tokens(wanted.artist), performers)
        if (title < 0.45 || artist < 0.35) return 0.0
        val timed = wanted.durationSeconds > 0 && candidate.durationSeconds > 0
        val delta = abs(wanted.durationSeconds - candidate.durationSeconds)
        if (timed && delta > maxOf(15L, wanted.durationSeconds / 10)) return 0.0
        // A shared show name alone cannot distinguish casts.
        if (artists.size > 1 && shared.size == 1 && shared.single().size == 1 && embedded.all { it in shared } &&
            (!timed || delta > 5)) return 0.0
        val duration = if (timed) 1.0 / (1.0 + delta / 5.0) else 0.25
        val unwantedVariant = variants.findAll(candidate.title).any { !wanted.title.contains(it.value, true) }
        val fullCredit = similarity(tokens(wanted.artist), performers + extraCredits)
        return 0.45 * title + 0.20 * artist + 0.15 * fullCredit + 0.20 * duration - if (unwantedVariant) 0.3 else 0.0
    }

    fun isMusic(track: MusicTrack): Boolean = track.durationSeconds in 30..1200 && !noise.containsMatchIn(track.title)

    fun discovery(seed: MusicTrack, candidates: List<MusicTrack>, history: List<MusicTrack>, random: Random = Random.Default): List<MusicTrack> {
        val ids = history.map { it.id }.toSet()
        val urls = history.map { it.pageUrl }.toSet()
        val recordings = history.map { tokens(it.title) to tokens(it.artist) }.toSet()
        return radio(seed, candidates.filter {
            it.id !in ids && it.pageUrl !in urls && (tokens(it.title) to tokens(it.artist)) !in recordings
        }, random)
    }

    fun continuation(seed: MusicTrack, candidates: List<MusicTrack>, queued: List<MusicTrack>, recent: List<MusicTrack>): List<MusicTrack> =
        discovery(seed, candidates, queued + recent).ifEmpty { discovery(seed, candidates, queued) }

    fun radio(seed: MusicTrack, candidates: List<MusicTrack>, random: Random = Random.Default): List<MusicTrack> {
        val seenSongs = mutableSetOf(tokens(seed.title) to tokens(seed.artist))
        val pool = candidates.distinctBy { it.id }.distinctBy { it.pageUrl }.filter { candidate ->
            candidate.id != seed.id && candidate.pageUrl != seed.pageUrl && isMusic(candidate) &&
                seenSongs.add(tokens(candidate.title) to tokens(candidate.artist))
        }.mapIndexed { rank, track -> rank to track }.toMutableList()
        val artistCounts = mutableMapOf<Set<String>, Int>()
        var previousArtist = tokens(seed.artist)
        val result = mutableListOf<MusicTrack>()
        while (pool.isNotEmpty() && result.size < 30) {
            val alternatives = pool.filter { tokens(it.second.artist) != previousArtist }
            val eligible = alternatives.ifEmpty { pool }.take(5)
            val chosen = eligible.minBy { (rank, track) ->
                val repeats = artistCounts.getOrDefault(tokens(track.artist), 0)
                val weight = 1.0 / ((1.0 + rank * 0.15) * (1.0 + repeats * 1.5))
                -ln(random.nextDouble().coerceAtLeast(1e-12)) / weight
            }
            pool.remove(chosen)
            result.add(chosen.second)
            previousArtist = tokens(chosen.second.artist)
            artistCounts[previousArtist] = artistCounts.getOrDefault(previousArtist, 0) + 1
        }
        return result
    }
}
