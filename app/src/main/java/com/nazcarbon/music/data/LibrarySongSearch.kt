package com.nazcarbon.music.data

import java.util.Locale

/** Build once per library snapshot, then reuse normalized text as the query changes. */
class LibrarySongSearch(collections: List<MusicPlaylist>) {
    private val entries = collections.flatMap { playlist ->
        playlist.tracks.map { track -> track to "${track.title} ${track.artist}".lowercase(Locale.ROOT) }
    }
    private val native = com.nazcarbon.music.NativeSpectrum
    private val index by lazy {
        val bytes = entries.joinToString("\u0000") { it.second.replace('\u0000', ' ') }.toByteArray()
        java.nio.ByteBuffer.allocateDirect(bytes.size).apply { put(bytes); flip() }
    }
    private val spaces = Regex("\\s+")

    fun merge(query: String, online: List<MusicTrack>): List<MusicTrack> {
        val terms = query.trim().lowercase(Locale.ROOT).split(spaces).filter { it.isNotBlank() }
        if (terms.isEmpty() || YouTubeLinks.parse(query) != null || SpotifyLinks.isSpotifyLink(query)) return online
        val hits = if (native.available && entries.size >= 256) native.search(index, terms.joinToString(" ")) else null
        val saved = hits?.asSequence()?.map { entries[it].first } ?: entries.asSequence().filter { (_, text) -> terms.all { it in text } }.map { it.first }
        return (saved + online.asSequence()).distinctBy { it.id }.distinctBy { it.pageUrl }.toList()
    }
}
