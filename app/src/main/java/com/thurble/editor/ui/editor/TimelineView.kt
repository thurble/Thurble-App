package com.thurble.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.Snapper
import com.thurble.editor.domain.ThurbleProject
import com.thurble.editor.domain.Timecode
import com.thurble.editor.render.Waveform
import com.thurble.editor.ui.theme.Thurble
import kotlin.math.abs
import kotlin.math.roundToInt

private val ROW_H = 40.dp
private val RULER_H = 30.dp
private val PANEL_W = 84.dp
private const val BASE_DP_PER_SEC = 80f

private fun Modifier.pinchToZoom(onZoom: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.count { it.pressed } >= 2) {
                val z = ev.calculateZoom()
                if (z != 1f) {
                    onZoom(z)
                    ev.changes.forEach { it.consume() }
                }
            }
        } while (ev.changes.any { it.pressed })
    }
}

private fun snapPoints(project: ThurbleProject, excludeId: String, playhead: Long): List<Long> {
    val out = ArrayList<Long>()
    out.add(0L)
    out.add(playhead)
    for (l in project.layers) {
        if (l.id == excludeId) continue
        out.add(l.startMs)
        out.add(l.endMs)
        l.beats.forEach { out.add(l.startMs + it) }
    }
    return out
}

@Composable
fun TimelineArea(vm: EditorViewModel, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val project by vm.project.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val zoom by vm.zoom.collectAsState()
    val density = LocalDensity.current
    val pxPerMs = with(density) { (BASE_DP_PER_SEC * zoom).dp.toPx() } / 1000f
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    var viewportW by remember { mutableIntStateOf(0) }
    val zoomState = rememberUpdatedState(zoom)
    val rowHpx = with(density) { ROW_H.toPx() }
    val contentWidthDp = with(density) { ((project.durationMs + 10_000L) * pxPerMs).toDp() }

    Box(modifier.fillMaxWidth().background(Thurble.EditorPanel)) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(PANEL_W).fillMaxHeight()) {
                Box(Modifier.height(RULER_H).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimecodeChip(vm, project.fps)
                }
                Column(Modifier.weight(1f).verticalScroll(vScroll)) {
                    project.layers.forEach { layer ->
                        key(layer.id) { LayerPanelRow(vm, layer, layer.id == selectedId, rowHpx) }
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onSizeChanged { viewportW = it.width }
                    .pinchToZoom { f -> vm.setZoom(zoomState.value * f) }
            ) {
                Box(Modifier.fillMaxSize().horizontalScroll(hScroll)) {
                    Column(Modifier.width(contentWidthDp).fillMaxHeight()) {
                        Ruler(vm, pxPerMs)
                        Column(Modifier.weight(1f).verticalScroll(vScroll)) {
                            project.layers.forEach { layer ->
                                key(layer.id) {
                                    Box(Modifier.fillMaxWidth().height(ROW_H)) {
                                        ClipBlock(vm, layer, layer.id == selectedId, pxPerMs)
                                    }
                                }
                            }
                            Spacer(Modifier.height(64.dp))
                        }
                    }
                    PlayheadLine(vm, pxPerMs)
                }
            }
        }
        AutoScroll(vm, hScroll, pxPerMs, viewportW)

        Row(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallRoundButton(Icons.Rounded.ZoomOut) { vm.setZoom(zoomState.value / 1.5f) }
            SmallRoundButton(Icons.Rounded.ZoomIn) { vm.setZoom(zoomState.value * 1.5f) }
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .shadow(10.dp, CircleShape, ambientColor = Thurble.Mint, spotColor = Thurble.Mint)
                .size(48.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Thurble.MintLight, Thurble.MintDeep)))
                .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Add, "Tambah", tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun SmallRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Thurble.EditorText, modifier = Modifier.size(18.dp)) }
}

@Composable
private fun TimecodeChip(vm: EditorViewModel, fps: Int) {
    val ph by vm.playhead.collectAsState()
    Text(
        Timecode.frames(ph, fps),
        color = Thurble.EditorText, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun AutoScroll(vm: EditorViewModel, hScroll: androidx.compose.foundation.ScrollState, pxPerMs: Float, viewportW: Int) {
    val ph by vm.playhead.collectAsState()
    val playing by vm.playing.collectAsState()
    LaunchedEffect(ph, playing) {
        if (!playing || viewportW <= 0) return@LaunchedEffect
        val x = (ph * pxPerMs).roundToInt()
        val left = hScroll.value
        if (x > left + viewportW - 60 || x < left) hScroll.scrollTo((x - viewportW / 4).coerceAtLeast(0))
    }
}

@Composable
private fun PlayheadLine(vm: EditorViewModel, pxPerMs: Float) {
    val ph by vm.playhead.collectAsState()
    Box(
        Modifier
            .offset { IntOffset((ph * pxPerMs).roundToInt() - 1, 0) }
            .width(2.dp)
            .fillMaxHeight()
            .background(Color.White)
    )
    Canvas(
        Modifier
            .offset { IntOffset((ph * pxPerMs).roundToInt() - 6.dp.roundToPx(), 0) }
            .size(12.dp)
    ) {
        val p = Path().apply {
            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close()
        }
        drawPath(p, Color.White)
    }
}

@Composable
private fun Ruler(vm: EditorViewModel, pxPerMs: Float) {
    val measurer = rememberTextMeasurer()
    val style = remember { TextStyle(color = Thurble.EditorMuted, fontSize = 10.sp) }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(RULER_H)
            .pointerInput(pxPerMs) {
                detectTapGestures(onTap = { o ->
                    vm.pause()
                    vm.seek((o.x / pxPerMs).toLong())
                })
            }
            .pointerInput(pxPerMs) {
                detectDragGestures(
                    onDragStart = { o -> vm.pause(); vm.seek((o.x / pxPerMs).toLong()) },
                    onDrag = { change, _ ->
                        change.consume()
                        vm.seek((change.position.x / pxPerMs).toLong())
                    }
                )
            }
    ) {
        val steps = longArrayOf(100, 200, 500, 1000, 2000, 5000, 10_000, 30_000, 60_000, 120_000)
        val minPx = 72.dp.toPx()
        val step = steps.firstOrNull { it * pxPerMs >= minPx } ?: 120_000L
        val end = (size.width / pxPerMs).toLong() + step
        var t = 0L
        while (t <= end) {
            val x = t * pxPerMs
            drawLine(Thurble.EditorMuted, Offset(x, size.height - 12.dp.toPx()), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            val label = if (step < 1000L) "%d:%02d.%d".format(t / 60000, (t / 1000) % 60, (t % 1000) / 100)
            else "%d:%02d".format(t / 60000, (t / 1000) % 60)
            drawText(measurer, label, Offset(x + 3.dp.toPx(), 3.dp.toPx()), style)
            val minorStep = step / 4
            for (m in 1..3) {
                val mx = x + m * minorStep * pxPerMs
                drawLine(Thurble.EditorLine, Offset(mx, size.height - 6.dp.toPx()), Offset(mx, size.height), strokeWidth = 1.dp.toPx())
            }
            t += step
        }
    }
}

@Composable
private fun LayerPanelRow(vm: EditorViewModel, layer: Layer, selected: Boolean, rowHpx: Float) {
    Row(
        Modifier
            .height(ROW_H)
            .fillMaxWidth()
            .background(if (selected) Thurble.Mint.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { vm.select(layer.id) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        Icon(
            if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff, "Tampil",
            tint = if (layer.visible) Thurble.EditorText else Thurble.EditorMuted,
            modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.toggleVisible(layer.id) }.padding(6.dp)
        )
        Icon(
            if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Kunci",
            tint = if (layer.locked) Thurble.Mint else Thurble.EditorMuted,
            modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.toggleLock(layer.id) }.padding(6.dp)
        )
        Icon(
            Icons.Rounded.DragHandle, "Urutkan", tint = Thurble.EditorMuted,
            modifier = Modifier
                .size(30.dp)
                .padding(4.dp)
                .pointerInput(layer.id) {
                    var acc = 0f
                    detectDragGestures(
                        onDragStart = { acc = 0f; vm.beginGesture() },
                        onDrag = { change, d ->
                            change.consume()
                            acc += d.y
                            if (acc > rowHpx) { vm.reorder(layer.id, 1); acc -= rowHpx }
                            else if (acc < -rowHpx) { vm.reorder(layer.id, -1); acc += rowHpx }
                        }
                    )
                }
        )
    }
}

@Composable
private fun ClipBlock(vm: EditorViewModel, layer: Layer, selected: Boolean, pxPerMs: Float) {
    val density = LocalDensity.current
    val latest = rememberUpdatedState(layer)
    val ppm = rememberUpdatedState(pxPerMs)
    val widthDp = maxOf(with(density) { (layer.durationMs * pxPerMs).toDp() }, 14.dp)
    val shape = RoundedCornerShape(8.dp)
    val peaks by produceState(FloatArray(0), layer.sourcePath, layer.type) {
        val path = layer.sourcePath
        value = if (layer.type == LayerType.AUDIO && path != null) Waveform.peaks(path, layer.sourceDurationMs) else FloatArray(0)
    }
    val base = Color(layer.colorArgb)

    Box(
        Modifier
            .offset { IntOffset((layer.startMs * pxPerMs).roundToInt(), 0) }
            .width(widthDp)
            .fillMaxHeight()
            .padding(vertical = 3.dp)
            .clip(shape)
            .background(if (layer.visible) base else base.copy(alpha = 0.35f))
            .then(if (selected) Modifier.border(2.dp, Color.White, shape) else Modifier)
            .drawBehind {
                if (peaks.isNotEmpty() && layer.sourceDurationMs > 0L) {
                    val stepPx = 3.dp.toPx()
                    var x = 0f
                    while (x < size.width) {
                        val srcMs = layer.sourceInMs + (x / ppm.value) * layer.speed
                        val idx = ((srcMs / layer.sourceDurationMs) * peaks.size).toInt().coerceIn(0, peaks.size - 1)
                        val amp = peaks[idx] * size.height * 0.42f
                        drawLine(Color.White.copy(alpha = 0.75f), Offset(x, size.height / 2f - amp), Offset(x, size.height / 2f + amp), strokeWidth = 1.6.dp.toPx())
                        x += stepPx
                    }
                }
                val d = 3.5.dp.toPx()
                layer.tracks.values.flatten().map { it.timeMs }.distinct().forEach { tMs ->
                    val cx = tMs * ppm.value
                    val cy = size.height - 7.dp.toPx()
                    val p = Path().apply {
                        moveTo(cx, cy - d); lineTo(cx + d, cy); lineTo(cx, cy + d); lineTo(cx - d, cy); close()
                    }
                    drawPath(p, Color.White)
                }
            }
            .pointerInput(layer.id) {
                detectTapGestures(onTap = { vm.select(layer.id) })
            }
            .pointerInput(layer.id) {
                var acc = 0f
                var orig = 0L
                detectDragGestures(
                    onDragStart = {
                        vm.select(layer.id)
                        vm.beginGesture()
                        acc = 0f
                        orig = latest.value.startMs
                    },
                    onDrag = { change, d ->
                        change.consume()
                        acc += d.x
                        val dur = latest.value.durationMs
                        val raw = orig + (acc / ppm.value).toLong()
                        val cand = snapPoints(vm.project.value, layer.id, vm.playhead.value)
                        val thr = (6.dp.toPx() / ppm.value).toLong()
                        val s1 = Snapper.snap(raw, cand, thr)
                        val s2 = Snapper.snap(raw + dur, cand, thr)
                        val newStart = when {
                            s1 != null && (s2 == null || abs(s1 - raw) <= abs(s2 - (raw + dur))) -> s1
                            s2 != null -> s2 - dur
                            else -> raw
                        }
                        vm.moveLayer(layer.id, newStart)
                    }
                )
            }
    ) {
        Text(
            layer.name,
            color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, end = 18.dp, top = 3.dp)
        )
        if (selected && !layer.locked) {
            TrimBar(vm, layer, latest, ppm, leftSide = true, modifier = Modifier.align(Alignment.CenterStart))
            TrimBar(vm, layer, latest, ppm, leftSide = false, modifier = Modifier.align(Alignment.CenterEnd))
        }
    }
}

@Composable
private fun TrimBar(
    vm: EditorViewModel,
    layer: Layer,
    latest: androidx.compose.runtime.State<Layer>,
    ppm: androidx.compose.runtime.State<Float>,
    leftSide: Boolean,
    modifier: Modifier
) {
    Box(
        modifier
            .width(16.dp)
            .fillMaxHeight()
            .background(Color.White.copy(alpha = 0.28f))
            .pointerInput(layer.id, leftSide) {
                var acc = 0f
                var orig = 0L
                detectDragGestures(
                    onDragStart = {
                        vm.beginGesture()
                        acc = 0f
                        orig = if (leftSide) latest.value.startMs else latest.value.endMs
                    },
                    onDrag = { change, d ->
                        change.consume()
                        acc += d.x
                        val raw = orig + (acc / ppm.value).toLong()
                        val cand = snapPoints(vm.project.value, layer.id, vm.playhead.value)
                        val thr = (6.dp.toPx() / ppm.value).toLong()
                        val target = Snapper.snap(raw, cand, thr) ?: raw
                        if (leftSide) vm.trimLayerStart(layer.id, target) else vm.trimLayerEnd(layer.id, target)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(Color.White))
    }
}
