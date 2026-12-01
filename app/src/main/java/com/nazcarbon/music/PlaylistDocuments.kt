package com.nazcarbon.music

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.nazcarbon.music.data.MusicPlaylist
import com.nazcarbon.music.data.PlaylistFiles
import java.io.ByteArrayOutputStream
import java.io.File

internal object PlaylistDocuments {
    fun share(context: Context, playlist: MusicPlaylist): Intent {
        val root = File(context.cacheDir, "playlist-shares")
        check(root.isDirectory || root.mkdirs())
        val directory = kotlin.io.path.createTempDirectory(root.toPath()).toFile()
        val name = playlist.name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").take(48).trim().ifBlank { "Playlist" }
        val file = File(directory, "$name.pipes.json")
        file.writeBytes(encode(listOf(playlist), backup = false))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = PlaylistFiles.MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "Share ${if (playlist.isAlbum) "album" else "playlist"}")
    }

    fun backup(context: Context, uri: Uri, playlists: List<MusicPlaylist>) {
        val bytes = encode(playlists, backup = true)
        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
    }

    fun read(context: Context, uri: Uri): List<MusicPlaylist> {
        val bytes = ByteArrayOutputStream()
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(bytes.size() + count <= PlaylistFiles.MAX_BYTES) { "This playlist file is too large." }
                bytes.write(buffer, 0, count)
            }
        }
        return PlaylistFiles.decode(bytes.toString(Charsets.UTF_8.name()).removePrefix("\uFEFF"))
    }

    private fun encode(playlists: List<MusicPlaylist>, backup: Boolean): ByteArray =
        PlaylistFiles.encode(playlists, backup).toByteArray(Charsets.UTF_8).also {
            require(it.size <= PlaylistFiles.MAX_BYTES) { "This playlist file is too large." }
        }
}
