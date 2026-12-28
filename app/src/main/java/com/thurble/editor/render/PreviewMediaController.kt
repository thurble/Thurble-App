package com.thurble.editor.render

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.thurble.editor.domain.EffectCatalog
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ThurbleProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * Menyelaraskan ExoPlayer (satu per layer video/audio) dengan playhead timeline.
 * Frame video dikirim ke GlRenderEngine lewat Surface/SurfaceTexture; audio langsung diputar ExoPlayer.
 * Semua pemanggilan harus dari main thread.
 */
class PreviewMediaController(
    private val context: Context,
    private val engine: GlRenderEngine,
    private val scope: CoroutineScope
) {
    private class Entry(val player: ExoPlayer) {
        var generation = -1
        var speed = 1f
        var pendingSurface = false
        var preseeked = false
    }

    private val entries = HashMap<String, Entry>()
    private var lastEpoch = -1

    fun sync(project: ThurbleProject, timeMs: Long, playing: Boolean, epoch: Int) {
        val forceSeek = epoch != lastEpoch
        lastEpoch = epoch
        val keep = HashSet<String>()
        val duckers = project.layers.filter { l ->
            l.visible && l.isActiveAt(timeMs) && l.effects.any { it.enabled && it.effectId == EffectCatalog.DUCKING }
        }
        val duckDepth = duckers.maxOfOrNull { l ->
            l.effects.first { it.enabled && it.effectId == EffectCatalog.DUCKING }.let { EffectCatalog.param(it, "depth") }
        } ?: 0f

        for (layer in project.layers) {
            if (layer.type != LayerType.VIDEO && layer.type != LayerType.AUDIO) continue
            val path = layer.sourcePath ?: continue
            val near = timeMs >= layer.startMs - PRELOAD_MS && timeMs < layer.endMs
            if (!near) continue
            keep.add(layer.id)
            val e = entries.getOrPut(layer.id) { create(path) }
            val active = layer.visible && layer.isActiveAt(timeMs)

            var vol = if (active) layer.volumeAt(timeMs) else 0f
            if (layer.type == LayerType.VIDEO && !layer.hasAudio) vol = 0f
            val isDucker = duckers.any { it.id == layer.id }
            if (duckDepth > 0f && !isDucker) vol *= (1f - 0.6f * duckDepth)
            e.player.volume = vol.coerceIn(0f, 1f)

            if (abs(layer.speed - e.speed) > 0.001f) {
                e.player.setPlaybackSpeed(layer.speed)
                e.speed = layer.speed
            }

            if (active) {
                e.preseeked = false
                val target = layer.sourceInMs + ((timeMs - layer.startMs) * layer.speed).toLong()
                val drift = abs(e.player.currentPosition - target)
                if (forceSeek || !playing || drift > DRIFT_MS) e.player.seekTo(target)
                e.player.playWhenReady = playing
            } else {
                e.player.playWhenReady = false
                if (!e.preseeked) {
                    e.player.seekTo(layer.sourceInMs)
                    e.preseeked = true
                }
            }

            if (layer.type == LayerType.VIDEO && e.generation != engine.glGeneration && !e.pendingSurface) {
                requestSurface(layer, e)
            }
        }
        val stale = entries.keys.filter { it !in keep }
        for (id in stale) entries.remove(id)?.player?.release()
    }

    private fun create(path: String): Entry {
        val player = ExoPlayer.Builder(context).build()
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.prepare()
        return Entry(player)
    }

    private fun requestSurface(layer: Layer, e: Entry) {
        e.pendingSurface = true
        scope.launch {
            val surface = engine.videoSurface(layer.id)
            if (surface != null && entries[layer.id] === e) {
                e.player.setVideoSurface(surface)
                e.generation = engine.glGeneration
            }
            e.pendingSurface = false
        }
    }

    /** Dipanggil sebelum permukaan GL dihancurkan agar ExoPlayer tidak menulis ke Surface yang sudah dilepas. */
    fun detachSurfaces() {
        entries.values.forEach {
            it.player.clearVideoSurface()
            it.generation = -1
        }
    }

    fun pauseAll() {
        entries.values.forEach { it.player.playWhenReady = false }
    }

    fun release() {
        entries.values.forEach { it.player.release() }
        entries.clear()
    }

    companion object {
        private const val PRELOAD_MS = 1500L
        private const val DRIFT_MS = 250L
    }
}
