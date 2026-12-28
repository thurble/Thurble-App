package com.thurble.editor.ui.editor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.thurble.editor.domain.CanvasPreset
import com.thurble.editor.domain.ExportCodec
import com.thurble.editor.domain.ExportFormat
import com.thurble.editor.domain.ExportResolution
import com.thurble.editor.domain.ExportSettings
import com.thurble.editor.domain.Layer
import com.thurble.editor.domain.LayerType
import com.thurble.editor.domain.ShapeKind
import com.thurble.editor.domain.TextPreset
import com.thurble.editor.domain.TextSpec
import com.thurble.editor.domain.TransitionKind
import com.thurble.editor.export.ExportState
import com.thurble.editor.ui.components.GlassButton
import com.thurble.editor.ui.components.MintButton
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.Thurble
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp),
            content = content
        )
    }
}

@Composable
fun <T> ChipRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val sel = o == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier
                    .height(34.dp)
                    .clip(shape)
                    .background(if (sel) Thurble.Mint else Color(0xFFE6F3EF))
                    .clickable { onSelect(o) }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label(o), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (sel) Color.White else Thurble.Navy)
            }
        }
    }
}

@Composable
fun ColorRow(selected: Int, options: List<Int>, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        options.forEach { c ->
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) Thurble.Mint else Color(0x22000000), CircleShape)
                    .clickable { onSelect(c) }
            )
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier
            .glass(RoundedCornerShape(18.dp), alpha = 0.75f, elevated = false)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, null, tint = if (danger) Thurble.Danger else Thurble.MintDeep, modifier = Modifier.size(24.dp))
        Text(label, fontSize = 12.sp, color = if (danger) Thurble.Danger else Thurble.Navy, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
fun AddSheet(
    onDismiss: () -> Unit,
    onPickMedia: () -> Unit,
    onPickAudio: () -> Unit,
    onText: () -> Unit,
    onShape: (ShapeKind) -> Unit
) {
    GlassSheet(onDismiss) {
        Text("Tambah ke timeline", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(Icons.Rounded.Image, "Video / Foto", Modifier.weight(1f), onClick = onPickMedia)
            ActionTile(Icons.Rounded.MusicNote, "Audio", Modifier.weight(1f), onClick = onPickAudio)
            ActionTile(Icons.Rounded.TextFields, "Teks", Modifier.weight(1f), onClick = onText)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(Icons.Rounded.CropSquare, "Persegi", Modifier.weight(1f)) { onShape(ShapeKind.RECTANGLE) }
            ActionTile(Icons.Rounded.RadioButtonUnchecked, "Lingkaran", Modifier.weight(1f)) { onShape(ShapeKind.ELLIPSE) }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
fun LayerSheet(
    vm: EditorViewModel,
    layer: Layer,
    onDismiss: () -> Unit,
    onEffects: () -> Unit,
    onKeyframes: () -> Unit,
    onEditText: () -> Unit
) {
    var speed by remember(layer.id, layer.speed) { mutableFloatStateOf(layer.speed) }
    GlassSheet(onDismiss) {
        Text(layer.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy, maxLines = 1)
        Text(
            when (layer.type) {
                LayerType.VIDEO -> "Video"; LayerType.IMAGE -> "Foto"; LayerType.AUDIO -> "Audio"
                LayerType.TEXT -> "Teks"; LayerType.SHAPE -> "Bentuk"
            },
            fontSize = 12.sp, color = Thurble.Muted
        )
        Spacer(Modifier.height(14.dp))
        val tiles = ArrayList<Triple<ImageVector, String, () -> Unit>>()
        if (layer.type.isVisual || layer.type == LayerType.AUDIO) tiles.add(Triple(Icons.Rounded.AutoAwesome, "Efek") { onDismiss(); onEffects() })
        if (layer.type.isVisual || layer.type == LayerType.AUDIO) tiles.add(Triple(Icons.Rounded.Timeline, "Keyframe") { onDismiss(); onKeyframes() })
        tiles.add(Triple(Icons.Rounded.ContentCut, "Split") { vm.splitSelected(); onDismiss() })
        tiles.add(Triple(Icons.Rounded.ContentCopy, "Duplikat") { vm.duplicateSelected(); onDismiss() })
        if (layer.type == LayerType.TEXT) tiles.add(Triple(Icons.Rounded.TextFields, "Ubah teks") { onDismiss(); onEditText() })
        if (layer.type == LayerType.VIDEO && layer.hasAudio) tiles.add(Triple(Icons.Rounded.GraphicEq, "Ekstrak audio") { vm.extractAudio(); onDismiss() })
        tiles.add(Triple(Icons.Rounded.DeleteSweep, "Hapus + rapatkan") { vm.deleteSelected(true); onDismiss() })
        tiles.add(Triple(Icons.Rounded.Delete, "Hapus") { vm.deleteSelected(false); onDismiss() })
        tiles.chunked(3).forEach { rowTiles ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowTiles.forEach { (icon, label, action) ->
                    ActionTile(icon, label, Modifier.weight(1f), danger = label.startsWith("Hapus"), onClick = action)
                }
                repeat(3 - rowTiles.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (layer.type.isMedia) {
            Text("Kecepatan ${"%.2f".format(speed)}x", fontSize = 13.sp, color = Thurble.Navy, fontWeight = FontWeight.Medium)
            Slider(
                value = speed, onValueChange = { speed = it }, valueRange = 0.25f..4f,
                onValueChangeFinished = { vm.setSpeed(speed) },
                colors = SliderDefaults.colors(thumbColor = Thurble.Mint, activeTrackColor = Thurble.Mint)
            )
        }
        if (layer.type.isVisual) {
            Spacer(Modifier.height(4.dp))
            Text("Transisi masuk", fontSize = 13.sp, color = Thurble.Navy, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            ChipRow(TransitionKind.values().toList(), null, { it.label }) { vm.applyTransition(it) }
        }
    }
}

private val textColors = listOf(0xFFFFFFFF, 0xFF1E1E2E, 0xFF34D1B3, 0xFFF4795B, 0xFFFFD54F, 0xFF5B9BF0, 0xFFE91E63).map { it.toInt() }
private val strokeColors = listOf(0xFF000000, 0xFFFFFFFF, 0xFF34D1B3, 0xFF1E1E2E).map { it.toInt() }

@Composable
fun TextDialog(vm: EditorViewModel, initial: TextSpec?, onDismiss: () -> Unit, onConfirm: (TextSpec) -> Unit) {
    var spec by remember { mutableStateOf(initial ?: TextSpec(text = "Teks baru", strokeWidth = 0.04f, shadow = true)) }
    val scope = rememberCoroutineScope()
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val path = vm.importSupportFile(uri)
            if (path != null && (path.endsWith(".ttf", true) || path.endsWith(".otf", true))) spec = spec.copy(fontPath = path)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Teks baru" else "Ubah teks", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = spec.text, onValueChange = { spec = spec.copy(text = it) }, label = { Text("Teks") }, minLines = 1, maxLines = 3)
                Text("Ukuran", fontSize = 12.sp, color = Thurble.Muted)
                Slider(value = spec.sizeFrac, onValueChange = { spec = spec.copy(sizeFrac = it) }, valueRange = 0.03f..0.2f,
                    colors = SliderDefaults.colors(thumbColor = Thurble.Mint, activeTrackColor = Thurble.Mint))
                Text("Warna", fontSize = 12.sp, color = Thurble.Muted)
                ColorRow(spec.color, textColors) { spec = spec.copy(color = it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Gradien", Modifier.weight(1f), fontSize = 13.sp)
                    Switch(
                        checked = spec.gradientEnd != null,
                        onCheckedChange = { spec = spec.copy(gradientEnd = if (it) 0xFF34D1B3.toInt() else null) },
                        colors = SwitchDefaults.colors(checkedTrackColor = Thurble.Mint)
                    )
                }
                if (spec.gradientEnd != null) ColorRow(spec.gradientEnd ?: 0, textColors) { spec = spec.copy(gradientEnd = it) }
                Text("Garis tepi", fontSize = 12.sp, color = Thurble.Muted)
                Slider(value = spec.strokeWidth, onValueChange = { spec = spec.copy(strokeWidth = it) }, valueRange = 0f..0.15f,
                    colors = SliderDefaults.colors(thumbColor = Thurble.Mint, activeTrackColor = Thurble.Mint))
                if (spec.strokeWidth > 0f) ColorRow(spec.strokeColor, strokeColors) { spec = spec.copy(strokeColor = it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bayangan", Modifier.weight(1f), fontSize = 13.sp)
                    Switch(checked = spec.shadow, onCheckedChange = { spec = spec.copy(shadow = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Thurble.Mint))
                }
                Text("Animasi", fontSize = 12.sp, color = Thurble.Muted)
                ChipRow(TextPreset.values().toList(), spec.preset, { it.label }) { spec = spec.copy(preset = it) }
                GlassButton(
                    text = if (spec.fontPath == null) "Impor font (.ttf / .otf)" else "Font: ${spec.fontPath?.substringAfterLast('/')?.substringAfter('_')}",
                    onClick = { fontPicker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(), height = 44.dp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (spec.text.isNotBlank()) onConfirm(spec) }) { Text("Simpan", color = Thurble.MintDeep, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = Thurble.Muted) } },
        containerColor = Color.White.copy(alpha = 0.97f),
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
fun ProjectSettingsDialog(vm: EditorViewModel, onDismiss: () -> Unit) {
    val project by vm.project.collectAsState()
    var name by remember { mutableStateOf(project.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan proyek", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama") }, singleLine = true)
                Text("Rasio kanvas (${project.aspectLabel()} | ${project.width}x${project.height})", fontSize = 12.sp, color = Thurble.Muted)
                val current = CanvasPreset.values().firstOrNull { it.width == project.width && it.height == project.height }
                ChipRow(CanvasPreset.values().toList(), current ?: CanvasPreset.PORTRAIT, { it.label.substringBefore(' ') }) { vm.setCanvas(it) }
                Text("Frame rate", fontSize = 12.sp, color = Thurble.Muted)
                ChipRow(listOf(24, 30, 60), project.fps, { "$it fps" }) { vm.setFps(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name != project.name) vm.renameProject(name); onDismiss() }) { Text("Selesai", color = Thurble.MintDeep, fontWeight = FontWeight.Bold) }
        },
        containerColor = Color.White.copy(alpha = 0.97f),
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
fun ExportSheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val initial by vm.exportSettings.collectAsState()
    var s by remember(initial) { mutableStateOf(initial) }
    val state by vm.exportState.collectAsState()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        vm.startExport(s.normalized())
    }
    fun begin() {
        val needs = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needs) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.startExport(s.normalized())
    }

    GlassSheet(onDismiss) {
        Text("Ekspor video", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
        Spacer(Modifier.height(12.dp))
        when (val st = state) {
            is ExportState.Running -> {
                Text(if (st.projectName.isBlank()) "Menyiapkan..." else st.projectName, fontWeight = FontWeight.SemiBold, color = Thurble.Navy)
                Text(st.stage, fontSize = 13.sp, color = Thurble.Muted)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { st.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                    color = Thurble.Mint, trackColor = Color(0xFFD5F3EA)
                )
                Spacer(Modifier.height(6.dp))
                Text("${(st.progress * 100).toInt()}%", fontSize = 12.sp, color = Thurble.Muted)
                Spacer(Modifier.height(14.dp))
                Text("Ekspor tetap berjalan di latar belakang dengan notifikasi.", fontSize = 12.sp, color = Thurble.Muted)
                Spacer(Modifier.height(12.dp))
                GlassButton("Batalkan ekspor", onClick = { vm.cancelExport() }, modifier = Modifier.fillMaxWidth())
            }
            is ExportState.Done -> {
                Text("Ekspor selesai", fontWeight = FontWeight.Bold, color = Thurble.MintDeep, fontSize = 16.sp)
                Text("Tersimpan di Movies/thurble: ${st.displayName}", fontSize = 13.sp, color = Thurble.Muted)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MintButton("Bagikan", onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = st.mime
                            putExtra(Intent.EXTRA_STREAM, st.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        ctx.startActivity(Intent.createChooser(send, "Bagikan video").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }, modifier = Modifier.weight(1f), icon = Icons.Rounded.Share)
                    GlassButton("Tutup", onClick = { vm.dismissExport(); onDismiss() }, modifier = Modifier.weight(1f))
                }
            }
            else -> {
                if (st is ExportState.Failed) {
                    Text(st.message, color = Thurble.Danger, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                }
                Text("Resolusi", fontSize = 12.sp, color = Thurble.Muted)
                ChipRow(ExportResolution.values().toList(), s.resolution, { it.label }) { s = s.copy(resolution = it) }
                Spacer(Modifier.height(10.dp))
                Text("Frame rate", fontSize = 12.sp, color = Thurble.Muted)
                ChipRow(listOf(24, 30, 60), s.fps, { "$it fps" }) { s = s.copy(fps = it) }
                Spacer(Modifier.height(10.dp))
                Text("Format", fontSize = 12.sp, color = Thurble.Muted)
                ChipRow(ExportFormat.values().toList(), s.format, { it.label }) { s = s.copy(format = it).normalized() }
                if (s.format != ExportFormat.GIF) {
                    Spacer(Modifier.height(10.dp))
                    Text("Codec", fontSize = 12.sp, color = Thurble.Muted)
                    ChipRow(ExportCodec.values().toList(), s.codec, { it.label }) { s = s.copy(codec = it).normalized() }
                    Spacer(Modifier.height(10.dp))
                    Text("Bitrate ${s.bitrateMbps} Mbps", fontSize = 12.sp, color = Thurble.Muted)
                    Slider(
                        value = s.bitrateMbps.toFloat(), onValueChange = { s = s.copy(bitrateMbps = it.toInt()) }, valueRange = 2f..50f,
                        colors = SliderDefaults.colors(thumbColor = Thurble.Mint, activeTrackColor = Thurble.Mint)
                    )
                    if (s.codec == ExportCodec.VP9) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("2-pass VBR", Modifier.weight(1f), fontSize = 13.sp)
                            Switch(checked = s.twoPass, onCheckedChange = { s = s.copy(twoPass = it) }, colors = SwitchDefaults.colors(checkedTrackColor = Thurble.Mint))
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                MintButton("Mulai ekspor", onClick = { begin() }, modifier = Modifier.fillMaxWidth(), icon = Icons.Rounded.Share)
            }
        }
    }
}


/** Slider yang mencatat satu langkah undo per gestur geser. */
@Composable
fun GestureSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    vm: EditorViewModel,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    var started by remember { mutableStateOf(false) }
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = {
            if (!started) {
                vm.beginGesture()
                started = true
            }
            onChange(it)
        },
        onValueChangeFinished = { started = false },
        valueRange = range,
        modifier = modifier,
        colors = SliderDefaults.colors(thumbColor = Thurble.Mint, activeTrackColor = Thurble.Mint)
    )
}
