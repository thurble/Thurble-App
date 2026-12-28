package com.thurble.editor.ui.editor

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.thurble.editor.domain.LayerGeometry
import com.thurble.editor.domain.ThurbleProject
import com.thurble.editor.render.GlRenderEngine
import com.thurble.editor.render.PreviewMediaController
import com.thurble.editor.ui.theme.Thurble
import kotlin.math.atan2
import kotlin.math.hypot

/** Komposisi tanpa UI: mendorong proyek + playhead ke mesin GL dan menyelaraskan ExoPlayer. */
@Composable
fun PreviewBridge(vm: EditorViewModel, engine: GlRenderEngine, media: PreviewMediaController) {
    val project by vm.project.collectAsState()
    val playhead by vm.playhead.collectAsState()
    val playing by vm.playing.collectAsState()
    val epoch by vm.seekEpoch.collectAsState()
    SideEffect {
        engine.setScene(GlRenderEngine.Scene(project, playhead, playing))
        media.sync(project, playhead, playing, epoch)
    }
}

@Composable
fun PreviewPane(vm: EditorViewModel, engine: GlRenderEngine, media: PreviewMediaController, modifier: Modifier = Modifier) {
    val project by vm.project.collectAsState()
    BoxWithConstraints(modifier.padding(horizontal = 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        val aspect = project.canvasAspect
        val h: Dp = if (maxWidth / maxHeight > aspect) maxHeight else maxWidth / aspect
        val w: Dp = h * aspect
        Box(Modifier.size(w, h).clip(RoundedCornerShape(6.dp)).background(Color.Black)) {
            PreviewSurface(engine, media, project)
            SelectionOverlay(vm, w, h)
        }
    }
    PreviewBridge(vm, engine, media)
}

@Composable
private fun PreviewSurface(engine: GlRenderEngine, media: PreviewMediaController, project: ThurbleProject) {
    val size = remember(project.width, project.height) { GlRenderEngine.previewSize(project) }
    key(size.first, size.second) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            engine.attach(surface, size.first, size.second)
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            media.detachSurfaces()
                            engine.detach()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}

private enum class HandleKind { ROTATE, CORNER, EDGE_H, EDGE_V }
private class Hit(val kind: HandleKind)

private fun pointInPolygon(p: Offset, poly: List<Offset>): Boolean {
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]
        val b = poly[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}

@Composable
private fun SelectionOverlay(vm: EditorViewModel, w: Dp, h: Dp) {
    val project by vm.project.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val playhead by vm.playhead.collectAsState()
    val projectState = rememberUpdatedState(project)
    val selectedState = rememberUpdatedState(selectedId)
    val playheadState = rememberUpdatedState(playhead)

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val touch = 26.dp.toPx()
                val rotateGap = 30.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val cw = size.width.toFloat()
                    val ch = size.height.toFloat()
                    val pr = projectState.value
                    val t = playheadState.value
                    val sel = pr.layer(selectedState.value)
                    fun cornersPx(l: com.thurble.editor.domain.Layer): List<Offset> =
                        LayerGeometry.contentCorners(l, t, pr.canvasAspect).map { Offset(it.first * cw, it.second * ch) }

                    var hit: Hit? = null
                    var center = Offset.Zero
                    var inside = false
                    var corners: List<Offset> = emptyList()
                    if (sel != null && sel.visible && sel.type.isVisual && sel.isActiveAt(t)) {
                        corners = cornersPx(sel)
                        center = Offset(corners.map { it.x }.average().toFloat(), corners.map { it.y }.average().toFloat())
                        val topMid = Offset((corners[0].x + corners[1].x) / 2f, (corners[0].y + corners[1].y) / 2f)
                        val dir = topMid - center
                        val len = hypot(dir.x, dir.y).coerceAtLeast(1f)
                        val rotPos = topMid + Offset(dir.x / len * rotateGap, dir.y / len * rotateGap)
                        fun near(p: Offset) = hypot(down.position.x - p.x, down.position.y - p.y) <= touch
                        hit = when {
                            near(rotPos) -> Hit(HandleKind.ROTATE)
                            corners.any { near(it) } -> Hit(HandleKind.CORNER)
                            near(topMid) || near(Offset((corners[2].x + corners[3].x) / 2f, (corners[2].y + corners[3].y) / 2f)) -> Hit(HandleKind.EDGE_V)
                            near(Offset((corners[1].x + corners[2].x) / 2f, (corners[1].y + corners[2].y) / 2f)) ||
                                near(Offset((corners[0].x + corners[3].x) / 2f, (corners[0].y + corners[3].y) / 2f)) -> Hit(HandleKind.EDGE_H)
                            else -> null
                        }
                        inside = pointInPolygon(down.position, corners)
                    }

                    var started = false
                    var prev = down.position
                    var travelled = 0f
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null) break
                        if (hit != null) {
                            val p = change.position
                            if (!started && hypot(p.x - prev.x, p.y - prev.y) > 2f) { vm.beginGesture(); started = true }
                            if (started) {
                                when (hit.kind) {
                                    HandleKind.ROTATE -> {
                                        val a0 = atan2(prev.y - center.y, prev.x - center.x)
                                        val a1 = atan2(p.y - center.y, p.x - center.x)
                                        var d = Math.toDegrees((a1 - a0).toDouble()).toFloat()
                                        if (d > 180f) d -= 360f
                                        if (d < -180f) d += 360f
                                        vm.transformSelected(0f, 0f, 1f, d)
                                    }
                                    HandleKind.CORNER -> {
                                        val d0 = hypot(prev.x - center.x, prev.y - center.y).coerceAtLeast(1f)
                                        val d1 = hypot(p.x - center.x, p.y - center.y)
                                        vm.transformSelected(0f, 0f, (d1 / d0).coerceIn(0.5f, 2f), 0f)
                                    }
                                    HandleKind.EDGE_H -> {
                                        val d0 = hypot(prev.x - center.x, prev.y - center.y).coerceAtLeast(1f)
                                        val d1 = hypot(p.x - center.x, p.y - center.y)
                                        vm.scaleSelectedAxes((d1 / d0).coerceIn(0.5f, 2f), 1f)
                                    }
                                    HandleKind.EDGE_V -> {
                                        val d0 = hypot(prev.x - center.x, prev.y - center.y).coerceAtLeast(1f)
                                        val d1 = hypot(p.x - center.x, p.y - center.y)
                                        vm.scaleSelectedAxes(1f, (d1 / d0).coerceIn(0.5f, 2f))
                                    }
                                }
                            }
                            prev = p
                            change.consume()
                        } else if (inside) {
                            val pan = event.calculatePan()
                            val zoom = event.calculateZoom()
                            val rot = event.calculateRotation()
                            val moved = pan.getDistance() > 0.5f || zoom != 1f || rot != 0f
                            if (moved) {
                                if (!started) { vm.beginGesture(); started = true }
                                vm.transformSelected(pan.x / cw, pan.y / ch, zoom, rot)
                                event.changes.forEach { it.consume() }
                            }
                        } else {
                            travelled += hypot(change.position.x - prev.x, change.position.y - prev.y)
                            prev = change.position
                        }
                    } while (event.changes.any { it.pressed })

                    if (hit == null && !inside && travelled < 12f) {
                        val tapped = pr.layers.firstOrNull { l ->
                            l.visible && l.type.isVisual && l.isActiveAt(t) && pointInPolygon(down.position, cornersPx(l))
                        }
                        vm.select(tapped?.id)
                    }
                }
            }
    ) {
        val pr = projectState.value
        val l = pr.layer(selectedState.value) ?: return@Canvas
        val t = playheadState.value
        if (!l.visible || !l.type.isVisual || !l.isActiveAt(t)) return@Canvas
        val corners = LayerGeometry.contentCorners(l, t, pr.canvasAspect).map { Offset(it.first * size.width, it.second * size.height) }
        drawSelection(corners)
    }
}

private fun DrawScope.drawSelection(c: List<Offset>) {
    val path = Path().apply {
        moveTo(c[0].x, c[0].y)
        lineTo(c[1].x, c[1].y)
        lineTo(c[2].x, c[2].y)
        lineTo(c[3].x, c[3].y)
        close()
    }
    drawPath(path, Thurble.Mint, style = Stroke(width = 2.dp.toPx()))
    val handle = 5.dp.toPx()
    fun square(p: Offset, r: Float) {
        drawRect(Color.White, topLeft = Offset(p.x - r, p.y - r), size = Size(r * 2, r * 2))
        drawRect(Thurble.Mint, topLeft = Offset(p.x - r, p.y - r), size = Size(r * 2, r * 2), style = Stroke(width = 1.5.dp.toPx()))
    }
    c.forEach { square(it, handle) }
    val mids = listOf(
        Offset((c[0].x + c[1].x) / 2f, (c[0].y + c[1].y) / 2f),
        Offset((c[1].x + c[2].x) / 2f, (c[1].y + c[2].y) / 2f),
        Offset((c[2].x + c[3].x) / 2f, (c[2].y + c[3].y) / 2f),
        Offset((c[0].x + c[3].x) / 2f, (c[0].y + c[3].y) / 2f)
    )
    mids.forEach { square(it, handle * 0.75f) }
    val center = Offset(c.map { it.x }.average().toFloat(), c.map { it.y }.average().toFloat())
    val dir = mids[0] - center
    val len = hypot(dir.x, dir.y).coerceAtLeast(1f)
    val rot = mids[0] + Offset(dir.x / len * 30.dp.toPx(), dir.y / len * 30.dp.toPx())
    drawLine(Thurble.Mint, mids[0], rot, strokeWidth = 1.5.dp.toPx())
    drawCircle(Color.White, radius = handle, center = rot)
    drawCircle(Thurble.Mint, radius = handle, center = rot, style = Stroke(width = 1.5.dp.toPx()))
}
