package com.nazcarbon.music

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import com.nazcarbon.music.data.*
import com.nazcarbon.music.ui.theme.PipesPalette as P
import kotlinx.coroutines.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@Composable
private fun Heading(label: String) {
    Text(label, color = P.TextSoft, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
}

@Composable
private fun Choices(values: List<String>, active: String, choose: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            FilterChip(value == active, { choose(value) }, { Text(value) }, border = null)
        }
    }
}

@Composable
internal fun ListeningPanel(source: NewPipeMusicSource, favorites: List<MusicTrack>,
    play: (MusicTrack) -> Unit, save: (List<MusicTrack>) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf("Player") }
    var status by remember(tab) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My Pipes", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(close) { Text("Done") }
        }
        Row(Modifier.fillMaxWidth().selectableGroup().background(P.Background, RoundedCornerShape(18.dp))
            .padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Player", "Flow", "Replay", "History").forEach { label ->
                val selected = tab == label
                Box(Modifier.weight(1f).clip(RoundedCornerShape(15.dp))
                    .then(if (selected) Modifier.background(P.Raised) else Modifier)
                    .selectable(selected, role = Role.Tab) { tab = label }
                    .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (selected) P.Cyan else P.Text, fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (status.isNotEmpty()) Text(status, color = P.Cyan, modifier = Modifier.padding(vertical = 8.dp))
        when (tab) {
            "Player" -> PlayerTools(save, close) { status = it }
            "Flow" -> FlowPanel(source, favorites, close)
            else -> {
                val events by produceState<List<Listen>?>(null, tab, revision) {
                    value = withContext(Dispatchers.IO) {
                        try { Journal(context).use { it.read() } }
                        catch (_: android.database.SQLException) { emptyList() }
                    }
                }
                val history = events
                when {
                    history == null -> LinearProgressIndicator()
                    history.isEmpty() -> Text("Play a song to start your on-device history.")
                    tab == "History" -> History(history, play) {
                        scope.launch {
                            withContext(Dispatchers.IO) { Journal(context).use { it.clear() } }
                            revision++
                        }
                    }
                    else -> Replay(history, play) { lines ->
                        scope.launch {
                            try {
                                val intent = withContext(Dispatchers.IO) { replayCard(context, lines) }
                                context.startActivity(Intent.createChooser(intent, "Share Replay"))
                            } catch (_: Exception) { status = "Couldn't share this card." }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTools(save: (List<MusicTrack>) -> Unit, close: () -> Unit, message: (String) -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sessions", 0) }
    var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var name by remember { mutableStateOf("") }
    var left by remember { mutableLongStateOf(SleepTimer.remaining) }
    var format by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            left = SleepTimer.remaining
            format = ListeningActions.inspect?.invoke().orEmpty()
            delay(500)
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Heading("SLEEP TIMER")
        Text(if (left == 0L) "Fade out over the final 15 seconds." else "Pausing in %d:%02d".format(left / 60000, left / 1000 % 60))
        Choices(listOf("15 min", "30 min", "60 min", "Off"), if (left == 0L) "Off" else "") {
            if (ListeningActions.player?.currentMediaItem == null) message("Start playback first.")
            else SleepTimer.schedule(it.substringBefore(" ").toIntOrNull() ?: 0)
        }
        Heading("AUDIO INSPECTOR")
        Text(format.ifEmpty { "Format appears when audio is available." })
        TextButton({ val queue = ListeningActions.snapshot?.invoke()
            if (queue == null) message("Your queue is empty.")
            else { close(); save(queue.songs.drop(queue.index)) }
        }) { Text("Save current song and queue to playlist") }
        Heading("SESSION BOOKMARKS")
        Text("Resume the whole queue, including position, shuffle and repeat.")
        OutlinedTextField(name, { name = it.take(60) }, label = { Text("Session name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button({
            val saved = ListeningActions.snapshot?.invoke()
            if (saved == null) message("Play a song first.")
            else {
                prefs.edit().putString(name.trim(), saved.encode()).apply()
                names = prefs.all.keys.sorted()
                name = ""
                message("Session saved.")
            }
        }, enabled = name.isNotBlank() && name.trim() !in names) { Text("Bookmark session") }
        names.forEach { key ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(key, Modifier.weight(1f))
                TextButton({
                    val saved = Bookmark.decode(prefs.getString(key, "").orEmpty())
                    val restore = ListeningActions.restore
                    if (saved == null || restore == null) message("Can't resume this session right now.")
                    else { restore(saved); close() }
                }) { Text("Resume") }
                TextButton({
                    prefs.edit().remove(key).apply()
                    names = names - key
                }) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun FlowPanel(source: NewPipeMusicSource, favorites: List<MusicTrack>, close: () -> Unit) {
    var mood by remember { mutableStateOf("Chill") }
    var discovery by remember { mutableFloatStateOf(.6f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Heading("PIPES FLOW")
        Text("Mix likes and recent songs with new finds. Flow replaces upcoming songs and turns off shuffle and repeat. Radio keeps mixing as you listen.")
        Choices(listOf("Chill", "Dark", "Energetic", "Acoustic", "Focus"), mood) { if (!busy) mood = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Heading("FAMILIAR")
            Heading("DISCOVER")
        }
        Slider(discovery, { discovery = it }, enabled = !busy)
        Text(if (favorites.isEmpty()) "Like songs to add familiar picks." else "Aim for ${(discovery * 100).toInt()}% discoveries, depending on availability.")
        Button({
            busy = true
            val current = ListeningActions.player?.currentMediaItem
            scope.launch {
                try {
                    val found = if (discovery == 0f && favorites.any { it.id != current?.mediaId }) emptyList() else withContext(Dispatchers.IO) { source.searchSongs("$mood music") }
                    val tracks = mix(favorites.filter { it.id != current?.mediaId }.shuffled(), found.filter { it.id != current?.mediaId }.shuffled(), discovery)
                    val flow = ListeningActions.flow
                    if (current != ListeningActions.player?.currentMediaItem) error = "The song changed. Try again."
                    else if (tracks.isEmpty() || flow == null) error = "No mix available yet."
                    else { flow(tracks, FlowSettings(mood, discovery, favorites.distinctBy { it.id })); close() }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Couldn't load this mood. Try again." }
                finally { busy = false }
            }
        }, enabled = !busy) { Text(if (busy) "Finding songs…" else "Start Flow") }
        Text(error)
        val prefs = LocalContext.current.getSharedPreferences("analysis", 0)
        val measured = remember(favorites) {
            favorites.distinctBy { it.id }.mapNotNull { song ->
                TrackAnalysis.decode(prefs.getString(song.id, null))?.let { song to it }
            }
        }
        Heading("SMART MIXES")
        Text("Built from analyzed local and downloaded songs in your likes and recent listening. Starting a mix replaces the current queue.")
        val mixes = listOf("Fast tempo" to measured.filter { it.second.tempo >= 120 },
            "Slow tempo" to measured.filter { it.second.tempo in 1..119 },
            "Quiet first" to measured.sortedBy { it.second.rms })
        mixes.forEach { (name, entries) ->
            TextButton({
                ListeningActions.restore?.invoke(Bookmark(entries.map { it.first }, 0, 0, false, 0))
                close()
            }, enabled = !busy && entries.isNotEmpty() && ListeningActions.restore != null) { Text("$name  ·  ${entries.size}") }
        }
    }
}

@Composable
private fun History(events: List<Listen>, play: (MusicTrack) -> Unit, clear: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    TextButton({ confirm = true }) { Text("Clear Replay history") }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Clear listening history?") },
        text = { Text("Removes Replay and DNA statistics. Home recommendations keep their separate recent list.") },
        confirmButton = { TextButton({ confirm = false; clear() }) { Text("Clear") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
    var query by remember { mutableStateOf("") }
    OutlinedTextField(query, { query = it }, label = { Text("Search song or artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    val days = remember(events, query) {
        val date = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
        events.filter { it.song.title.contains(query, true) || it.song.artist.contains(query, true) }
            .groupBy { date.format(Date(it.time)) }
    }
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    LazyColumn {
        if (days.isEmpty()) item { Text("No matching plays.") }
        days.forEach { (date, entries) ->
            item { Heading(date) }
            items(entries) { SongLink(it.song, clock.format(Date(it.time)), play) }
        }
    }
}

@Composable
private fun SongLink(song: MusicTrack, count: String, play: (MusicTrack) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { play(song) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, fontWeight = FontWeight.Bold)
            Text(song.artist, color = P.Text.copy(alpha = .65f), fontSize = 13.sp)
        }
        Text(count, color = P.TextSoft)
    }
}

@Composable
private fun Replay(events: List<Listen>, play: (MusicTrack) -> Unit, share: (List<String>) -> Unit) {
    var period by remember { mutableStateOf("7 days") }
    Choices(listOf("7 days", "30 days", "365 days"), period) { period = it }
    val plays = remember(period, events) {
        val start = System.currentTimeMillis() - period.substringBefore(" ").toLong() * 86400000
        events.filter { it.time >= start }
    }
    if (plays.isEmpty()) { Text("No plays in this period."); return }
    val songs = remember(plays) { plays.groupBy { it.song.id }.values.sortedByDescending { it.size } }
    val artists = remember(plays) { plays.groupingBy { it.song.artist }.eachCount().entries.sortedByDescending { it.value } }
    val prefs = LocalContext.current.getSharedPreferences("analysis", 0)
    val analyzed = remember(songs) { songs.mapNotNull { group ->
        val track = group.first().song
        TrackAnalysis.decode(prefs.getString(track.id, null))?.let { track to it }
    } }
    val tempos = analyzed.map { it.second.tempo }.filter { it > 0 }.sorted()
    val genres = remember(plays) {
        plays.mapNotNull { prefs.getString("genre:" + it.song.id, null) }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3)
    }
    val previous = remember(period, events) {
        val span = period.substringBefore(" ").toLong() * 86400000
        val end = System.currentTimeMillis() - span
        events.filter { it.time in (end - span) until end }
    }
    val hour = remember(plays) { listeningHour(plays) }
    val lines = listOf("Replay  /  $period", "${plays.size} starts", "${songs.size} songs  ·  ${artists.size} artists",
        "Top artist", artists.first().key, "Top song", songs.first().first().song.title, "Peak hour  ·  $hour:00")
    LazyColumn {
        item {
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().background(P.Dock, RoundedCornerShape(24.dp)).padding(20.dp)) {
                Text(lines[1], fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(lines[2])
                Heading("LISTENING DNA")
                Text(lines.last())
                if (genres.isNotEmpty()) Text("Top tags  ·  " + genres.joinToString { it.key })
                if (previous.isNotEmpty()) {
                    val past = previous.mapTo(hashSetOf()) { it.song.artist }
                    Text("${artists.count { it.key !in past }} artists absent from the previous $period")
                }
                if (tempos.isNotEmpty()) Text("Median tempo  ·  ≈${tempos[tempos.size / 2]} BPM")
                if (analyzed.isNotEmpty()) Text("Mean RMS  ·  %.1f dBFS across %d analyzed tracks".format(
                    analyzed.map { it.second.rms }.average(), analyzed.size))
                Text("${(plays.size - songs.size) * 100 / plays.size}% repeat plays")
                TextButton({ share(lines) }) { Text("Share Replay card") }
            }
            Heading("TOP ARTISTS")
            artists.take(5).forEach { Text("${it.key}  ·  ${it.value}") }
            Heading("ON REPEAT")
        }
        items(songs.take(20)) { SongLink(it.first().song, "×${it.size}", play) }
    }
}

private fun replayCard(context: android.content.Context, lines: List<String>): Intent {
    val card = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(card)
    canvas.drawColor(0xff161616.toInt())
    val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    val accent = 0xff04d1f9.toInt()
    paint.color = accent
    for (i in 0..46) {
        val h = (15 + 85 * kotlin.math.abs(kotlin.math.sin(i * .45) * kotlin.math.cos(i * .13))).toFloat()
        canvas.drawRoundRect(72f + i * 20, 1160f - h, 82f + i * 20, 1160f + h, 5f, 5f, paint)
    }
    (listOf("PIPES") + lines).forEachIndexed { i, line ->
        paint.color = if (i in listOf(0, 4, 6, 8)) accent else android.graphics.Color.WHITE
        paint.textSize = when (i) { 2 -> 100f; 5, 7 -> 66f; else -> 44f }
        paint.isFakeBoldText = i in listOf(0, 2, 5, 7)
        val label = android.text.TextUtils.ellipsize(line, paint, 936f, android.text.TextUtils.TruncateAt.END)
        canvas.drawText(label.toString(), 72f, 110f + i * 108, paint)
    }
    val file = File(context.cacheDir, "playlist-shares/replay.png")
    file.parentFile?.mkdirs()
    file.outputStream().use { check(card.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    return Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
