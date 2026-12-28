package com.thurble.editor.ui.keyframe

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thurble.editor.domain.AnimProp
import com.thurble.editor.domain.Easing
import com.thurble.editor.domain.EasingType
import com.thurble.editor.domain.LayerType
import com.thurble.editor.ui.editor.EditorViewModel
import com.thurble.editor.ui.editor.GestureSlider
import com.thurble.editor.ui.editor.segmentKeyframe
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.Thurble
import kotlin.math.hypot

private const val Y_MIN = -0.5f
private const val Y_MAX = 1.5f

/** Panel "Edit Kurva, Frame & Audio" (layar 5): keyframe, kurva easing bezier interaktif, preset, dan pengaturan audio. */
@Composable
fun KeyframeCurveScreen(vm: EditorViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val project by vm.project.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val playhead by vm.playhead.collectAsState()
    val copied by vm.copiedCurve.collectAsState()
    val layer = project.layer(selectedId)
    var prop by remember { mutableStateOf(AnimProp.POSITION_X) }
    var audioPanel by remember { mutableStateOf<String?>(null) }

    Column(
        modifier
            .glass(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), alpha = 0.92f, elevated = false)
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33000000)))
        if (layer == null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Pilih layer di timeline untuk mengedit keyframe.", Modifier.weight(1f), color = Thurble.Muted, fontSize = 13.sp)
                CloseButton(onClose)
            }
            return@Column
        }
        val props = AnimProp.values().filter {
            if (it == AnimProp.VOLUME) layer.type == LayerType.AUDIO || layer.type == LayerType.VIDEO else layer.type.isVisual
        }
        if (prop !in props) prop = props.first()
        val local = playhead - layer.startMs
        val kfs = layer.tracks[prop].orEmpty()
        val atKeyframe = kfs.any { kotlin.math.abs(it.timeMs - local) <= 80L }
        val seg = segmentKeyframe(layer, prop, playhead)

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("KEYFRAME", Modifier.weight(1f))
                Diamond(atKeyframe)
                Spacer(Modifier.width(10.dp))
                CloseButton(onClose)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SmallAction("Tambah Frame", Icons.Rounded.Add, Modifier.weight(1f)) { vm.addKeyframe(prop) }
                SmallAction("Hapus Frame", Icons.Rounded.Remove, Modifier.weight(1f)) { vm.removeKeyframe(prop) }
                Row(
                    Modifier.height(36.dp).glass(RoundedCornerShape(12.dp), alpha = 0.8f, elevated = false),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.ChevronLeft, "Frame sebelumnya", tint = Thurble.Navy, modifier = Modifier.size(30.dp).clickable { vm.jumpKeyframe(prop, false) }.padding(4.dp))
                    Diamond(atKeyframe)
                    Icon(Icons.Rounded.ChevronRight, "Frame berikutnya", tint = Thurble.Navy, modifier = Modifier.size(30.dp).clickable { vm.jumpKeyframe(prop, true) }.padding(4.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                props.forEach { p ->
                    val sel = p == prop
                    Box(
                        Modifier.height(28.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Thurble.Navy else Color(0xFFE6F3EF))
                            .clickable { prop = p }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val hasKf = layer.hasKeyframes(p)
                        Text(p.label + if (hasKf) " ◆" else "", fontSize = 11.sp, color = if (sel) Color.White else Thurble.Navy)
                    }
                }
            }
            val value = layer.valueAt(prop, playhead)
            Text("${prop.label}: ${"%.3f".format(value)}", fontSize = 12.sp, color = Thurble.Muted, modifier = Modifier.padding(top = 6.dp))
            GestureSlider(value, prop.min..prop.max, vm) { vm.setPropertyValue(prop, it) }

            Spacer(Modifier.height(4.dp))
            SectionLabel("EDIT KURVA (EASING)", Modifier)
            Spacer(Modifier.height(8.dp))
            CurveGraph(vm, prop, seg?.timeMs, seg?.easing)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EasingType.values().forEach { type ->
                    val sel = seg != null && seg.easing.type == type
                    Box(
                        Modifier.height(30.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Thurble.Mint else Color(0xFFE6F3EF))
                            .clickable(enabled = seg != null) {
                                vm.beginGesture()
                                vm.setEasing(prop, seg!!.timeMs, Easing.preset(type))
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(type.label, fontSize = 11.sp, color = if (sel) Color.White else Thurble.Navy, fontWeight = FontWeight.Medium) }
                }
            }
            if (seg != null && seg.easing.type == EasingType.SPRING) {
                Text("Damping ${"%.2f".format(seg.easing.damping)}", fontSize = 11.sp, color = Thurble.Muted)
                GestureSlider(seg.easing.damping, 0.15f..1f, vm) { vm.setEasing(prop, seg.timeMs, Easing.springOf(it, seg.easing.stiffness)) }
                Text("Stiffness ${seg.easing.stiffness.toInt()}", fontSize = 11.sp, color = Thurble.Muted)
                GestureSlider(seg.easing.stiffness, 80f..400f, vm) { vm.setEasing(prop, seg.timeMs, Easing.springOf(seg.easing.damping, it)) }
            }

            if (layer.type == LayerType.AUDIO || layer.type == LayerType.VIDEO) {
                Spacer(Modifier.height(10.dp))
                SectionLabel("AUDIO & SETTING", Modifier)
                Spacer(Modifier.height(8.dp))
                val vol = (layer.valueAt(AnimProp.VOLUME, playhead) * 100).toInt()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingButton("Volume ($vol%)", Modifier.weight(1f)) { audioPanel = if (audioPanel == "vol") null else "vol" }
                    SettingButton("Fade In (${"%.1f".format(layer.fadeInMs / 1000f)}s)", Modifier.weight(1f)) { audioPanel = if (audioPanel == "in") null else "in" }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingButton("Fade Out (${"%.1f".format(layer.fadeOutMs / 1000f)}s)", Modifier.weight(1f)) { audioPanel = if (audioPanel == "out") null else "out" }
                    SettingButton("Tandai Beat", Modifier.weight(1f), Icons.Rounded.Flag) { vm.markBeat() }
                }
                when (audioPanel) {
                    "vol" -> GestureSlider(layer.valueAt(AnimProp.VOLUME, playhead), 0f..2f, vm) { vm.setPropertyValue(AnimProp.VOLUME, it) }
                    "in" -> GestureSlider(layer.fadeInMs / 1000f, 0f..5f, vm) { vm.setFade((it * 1000).toLong(), null) }
                    "out" -> GestureSlider(layer.fadeOutMs / 1000f, 0f..5f, vm) { vm.setFade(null, (it * 1000).toLong()) }
                    else -> Unit
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextAction("Salin Kurva", Icons.Rounded.ContentCopy, enabled = seg != null) { seg?.let { vm.copyCurve(it.easing) } }
                TextAction("Tempel Kurva", Icons.Rounded.ContentPaste, enabled = seg != null && copied != null) { seg?.let { vm.pasteCurve(prop, it.timeMs) } }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier) {
    Text(text, modifier, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Thurble.Muted, letterSpacing = 0.8.sp)
}

@Composable
private fun Diamond(filled: Boolean) {
    Box(
        Modifier.size(12.dp).rotate(45f)
            .then(if (filled) Modifier.background(Thurble.Mint, RoundedCornerShape(2.dp)) else Modifier.border(1.5.dp, Thurble.Muted, RoundedCornerShape(2.dp)))
    )
}

@Composable
private fun CloseButton(onClose: () -> Unit) {
    Icon(Icons.Rounded.Close, "Tutup", tint = Thurble.Navy, modifier = Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClose).padding(4.dp))
}

@Composable
private fun SmallAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(36.dp).glass(RoundedCornerShape(12.dp), alpha = 0.8f, elevated = false).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = Thurble.Navy, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, fontSize = 12.sp, color = Thurble.Navy, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingButton(label: String, modifier: Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    Row(
        modifier.height(40.dp).glass(RoundedCornerShape(12.dp), alpha = 0.8f, elevated = false).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Text(label, fontSize = 12.sp, color = Thurble.Navy, fontWeight = FontWeight.Medium)
        if (icon != null) {
            Spacer(Modifier.width(6.dp))
            Icon(icon, null, tint = Thurble.Navy, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun TextAction(label: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (enabled) Thurble.Navy else Thurble.Muted.copy(alpha = 0.5f)
        Icon(icon, null, tint = c, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = c, fontWeight = FontWeight.Medium)
    }
}

/** Grafik kurva easing: grid, kurva, dan dua handle bezier mint yang bisa diseret. */
@Composable
private fun CurveGraph(vm: EditorViewModel, prop: AnimProp, segmentMs: Long?, easing: Easing?) {
    val shown = easing ?: Easing.Linear
    val easingState = rememberUpdatedState(easing)
    val segState = rememberUpdatedState(segmentMs)
    val propState = rememberUpdatedState(prop)
    // titik kontrol bezier yang ditampilkan: untuk preset linear, tampilkan di 1/3 dan 2/3
    val c1 = if (shown.type == EasingType.LINEAR || shown.type == EasingType.SPRING) Offset(1f / 3f, 1f / 3f) else Offset(shown.x1, shown.y1)
    val c2 = if (shown.type == EasingType.LINEAR || shown.type == EasingType.SPRING) Offset(2f / 3f, 2f / 3f) else Offset(shown.x2, shown.y2)
    val showHandles = easing != null && shown.type != EasingType.SPRING

    Canvas(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x14000000))
            .pointerInput(segmentMs, easing?.type) {
                val pad = 16.dp.toPx()
                var which = 0
                fun toX(px: Float) = ((px - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f)
                fun toY(py: Float) = (Y_MIN + (1f - (py - pad) / (size.height - 2 * pad)) * (Y_MAX - Y_MIN)).coerceIn(Y_MIN, Y_MAX)
                fun sx(x: Float) = pad + x * (size.width - 2 * pad)
                fun sy(y: Float) = pad + (1f - (y - Y_MIN) / (Y_MAX - Y_MIN)) * (size.height - 2 * pad)
                detectDragGestures(
                    onDragStart = { o ->
                        val e = easingState.value
                        which = 0
                        if (e != null && e.type != EasingType.SPRING) {
                            val a = if (e.type == EasingType.LINEAR) Offset(1f / 3f, 1f / 3f) else Offset(e.x1, e.y1)
                            val b = if (e.type == EasingType.LINEAR) Offset(2f / 3f, 2f / 3f) else Offset(e.x2, e.y2)
                            val d1 = hypot(o.x - sx(a.x), o.y - sy(a.y))
                            val d2 = hypot(o.x - sx(b.x), o.y - sy(b.y))
                            if (minOf(d1, d2) < 40.dp.toPx()) which = if (d1 <= d2) 1 else 2
                            if (which != 0) vm.beginGesture()
                        }
                    },
                    onDrag = { change, _ ->
                        val e = easingState.value ?: return@detectDragGestures
                        val seg = segState.value ?: return@detectDragGestures
                        if (which == 0) return@detectDragGestures
                        change.consume()
                        val x = toX(change.position.x)
                        val y = toY(change.position.y)
                        val base = if (e.type == EasingType.LINEAR) Easing.cubic(1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f) else e
                        val next = if (which == 1) Easing.cubic(x, y, base.x2, base.y2) else Easing.cubic(base.x1, base.y1, x, y)
                        vm.setEasing(propState.value, seg, next)
                    }
                )
            }
    ) {
        val pad = 16.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        fun sx(x: Float) = pad + x * w
        fun sy(y: Float) = pad + (1f - (y - Y_MIN) / (Y_MAX - Y_MIN)) * h
        val grid = Color(0x1F000000)
        for (i in 0..4) {
            val gx = pad + w * i / 4f
            drawLine(grid, Offset(gx, pad), Offset(gx, pad + h), strokeWidth = 1.dp.toPx())
        }
        for (v in listOf(0f, 0.5f, 1f)) {
            drawLine(if (v == 0f || v == 1f) Color(0x40000000) else grid, Offset(pad, sy(v)), Offset(pad + w, sy(v)), strokeWidth = 1.dp.toPx())
        }
        val path = Path()
        val n = 96
        for (i in 0..n) {
            val t = i / n.toFloat()
            val p = Offset(sx(t), sy(shown.apply(t)))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, Thurble.MintDeep, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        val start = Offset(sx(0f), sy(0f))
        val end = Offset(sx(1f), sy(1f))
        drawCircle(Thurble.MintDeep, 5.dp.toPx(), start)
        drawCircle(Thurble.MintDeep, 5.dp.toPx(), end)
        if (showHandles) {
            val p1 = Offset(sx(c1.x), sy(c1.y))
            val p2 = Offset(sx(c2.x), sy(c2.y))
            drawLine(Thurble.Mint.copy(alpha = 0.7f), start, p1, strokeWidth = 1.5.dp.toPx())
            drawLine(Thurble.Mint.copy(alpha = 0.7f), end, p2, strokeWidth = 1.5.dp.toPx())
            for (p in listOf(p1, p2)) {
                drawCircle(Color.White, 8.dp.toPx(), p)
                drawCircle(Thurble.Mint, 6.dp.toPx(), p)
            }
        }
    }
}
