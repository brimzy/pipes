package com.nazcarbon.music

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt

internal object Sound {
    // Ten EQ gains, preamp, width, leveling, master switch.
    fun flat() = FloatArray(14).apply { this[11] = 1f }
    @Volatile var controls = flat()
    @Volatile var normalize = false
    @Volatile var adaptive = false
    @Volatile var fade = 0
    fun prefs(context: Context) = context.getSharedPreferences("sound", Context.MODE_PRIVATE)
    fun read(context: Context, name: String) = flat().also { values ->
        val prefs = prefs(context)
        for (i in values.indices) values[i] = prefs.getFloat("$name$i", values[i])
    }
    fun save(context: Context, name: String, values: FloatArray) {
        prefs(context).edit().apply {
            values.forEachIndexed { i, v -> putFloat("$name$i", v) }
        }.apply()
    }
    fun load(context: Context) {
        controls = read(context, "active")
        normalize = prefs(context).getBoolean("normalize", false)
        adaptive = prefs(context).getBoolean("adaptive", false)
        fade = prefs(context).getInt("fade", 0).coerceIn(0, 8)
    }
}

@Composable
internal fun SoundPanel(context: Context) {
    var p by remember { mutableStateOf(Sound.controls) }
    var slot by remember { mutableIntStateOf(1) }
    val preset = if (slot == 1) "custom" else "preset-$slot-"
    var fade by remember { mutableIntStateOf(Sound.fade) }
    fun applySound(values: FloatArray) {
        p = values
        Sound.controls = values
        Sound.save(context, "active", values)
    }
    fun change(i: Int, value: Float) = applySound(p.copyOf().also { it[i] = value })
    Text("Pipes Audio", style = MaterialTheme.typography.titleMedium)
    Waveforms.duplicate.value?.let { Text(it) }
    Text("Equalizer and peak protection for mono and stereo PCM. Switch off to bypass processing.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Sound processing", Modifier.weight(1f))
        Switch(p[13] > 0, { change(13, if (it) 1f else 0f) }, enabled = NativeSpectrum.available)
    }
    if (p[13] > 0) {
        Row {
            TextButton({ applySound(Sound.flat().also { it[13] = 1f }) }) { Text("Flat") }
            TextButton({ applySound(p.copyOf().also { it[0] = 5f; it[1] = 4f; it[2] = 2f }) }) { Text("Bass +") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ slot = slot % 3 + 1 }) { Text("Preset $slot ▾") }
            TextButton({
                Sound.save(context, preset, p)
                android.widget.Toast.makeText(context, "Preset $slot saved", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Save") }
            TextButton({ applySound(Sound.read(context, preset).also { it[13] = 1f }) }) { Text("Recall") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Auto volume", Modifier.weight(1f))
            Switch(p[12] > 0, { change(12, if (it) 1f else 0f) })
        }
        listOf("31 Hz","63 Hz","125 Hz","250 Hz","500 Hz","1 kHz","2 kHz","4 kHz","8 kHz","16 kHz","Preamp","Stereo width").forEachIndexed { i, label ->
            val width = i == 11
            Text("$label   " + if (width) "${(100*p[i]).roundToInt()}%" else "${p[i].roundToInt()} dB")
            Slider(p[i], { change(i, if (width) it else it.roundToInt().toFloat()) },
                valueRange = if (width) 0f..2f else -12f..12f)
        }
    }
    var normalize by remember { mutableStateOf(Sound.normalize) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Normalize analyzed tracks", Modifier.weight(1f))
        Switch(normalize, {
            normalize = it
            Sound.normalize = it
            Sound.prefs(context).edit().putBoolean("normalize", it).apply()
        })
    }
    Text("From the next song, lower loud tracks to −16 LUFS. Auto volume takes priority when active.", style = MaterialTheme.typography.bodySmall)
    Text(if (fade == 0) "Crossfade off" else "Crossfade · $fade seconds")
    Slider(fade.toFloat(), {
        fade = it.roundToInt()
        Sound.fade = fade
        Sound.prefs(context).edit().putInt("fade", fade).apply()
    }, valueRange = 0f..8f, steps = 7)
    var adaptive by remember { mutableStateOf(Sound.adaptive) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Adapt fade to tempo and silence", Modifier.weight(1f))
        Switch(adaptive, {
            adaptive = it
            Sound.adaptive = it
            Sound.prefs(context).edit().putBoolean("adaptive", it).apply()
        }, enabled = fade > 0)
    }
}
