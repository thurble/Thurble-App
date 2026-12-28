package com.devnsepele.thurble

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val Mint = Color(0xFF34D1B3)
private val Ink = Color(0xFF1E1E2E)
private val Soft = Color(0xFFEAF7F4)

data class MotionKey(val time: Float, val x: Float, val y: Float, val scale: Float = 1f, val rotation: Float = 0f, val opacity: Float = 1f)
data class MotionLayer(
    val id: Long = System.nanoTime(), var title: String, var kind: String = "text",
    var x: Float = 0f, var y: Float = 0f, var scale: Float = 1f,
    var rotation: Float = 0f, var opacity: Float = 1f,
    val keys: MutableList<MotionKey> = mutableListOf(MotionKey(0f, 0f, 0f)),
    val effects: MutableSet<String> = mutableSetOf()
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ThurbleApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThurbleApp() {
    val context = LocalContext.current
    var projectName by remember { mutableStateOf("Proyek Baru") }
    var duration by remember { mutableFloatStateOf(5f) }
    var playhead by remember { mutableFloatStateOf(0f) }
    var playing by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var music by remember { mutableStateOf<Uri?>(null) }
    val layers = remember { mutableStateListOf(MotionLayer(title = "thurble")) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { photo = it }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { music = it }
    val layer = layers.getOrNull(selected)

    LaunchedEffect(playing) {
        while (playing) {
            delay(33)
            playhead = if (playhead + 1f / 30f >= duration) { playing = false; duration } else playhead + 1f / 30f
        }
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Mint, background = Soft, surface = Color.White)) {
        Scaffold(containerColor = Soft, topBar = {
            TopAppBar(title = {
                Column {
                    Text("thurble", fontWeight = FontWeight.Bold, color = Ink)
                    Text("Video & Motion Editor", fontSize = 11.sp, color = Ink.copy(alpha = .6f))
                }
            }, actions = {
                IconButton(onClick = { saveProject(context, projectName, duration, layers); Toast.makeText(context, "Proyek tersimpan", Toast.LENGTH_SHORT).show() }) {
                    Icon(Icons.Default.Save, "Simpan")
                }
            })
        }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(projectName, { projectName = it }, label = { Text("Nama proyek") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                // 9:16 composition preview. Drag the selected layer to reposition it.
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    val canvasWidth = maxWidth.coerceAtMost(maxHeight * 9f / 16f)
                    Canvas(Modifier.width(canvasWidth).fillMaxHeight().background(Color.Black, RoundedCornerShape(12.dp))
                        .pointerInput(selected, playhead) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                layers.getOrNull(selected)?.let { it.x += drag.x; it.y += drag.y }
                            }
                        }) {
                        val sx = size.width / 360f
                        val sy = size.height / 640f
                        // Draw the selected layer in the same 360x640 coordinate space as the iOS editor.
                        layers.forEachIndexed { index, item ->
                            val cx = size.width / 2f + item.x * sx
                            val cy = size.height / 2f + item.y * sy
                            val alpha = item.opacity.coerceIn(0f, 1f)
                            val paintColor = if (index == selected) Mint else Color.White
                            when (item.kind) {
                                "circle" -> drawCircle(paintColor.copy(alpha = alpha), radius = 42f * sx * item.scale, center = Offset(cx, cy))
                                "square" -> drawRect(paintColor.copy(alpha = alpha), topLeft = Offset(cx - 40*sx*item.scale, cy - 40*sy*item.scale), size = androidx.compose.ui.geometry.Size(80*sx*item.scale, 80*sy*item.scale))
                                "star" -> {
                                    drawCircle(paintColor.copy(alpha = alpha), radius = 38f*sx*item.scale, center = Offset(cx,cy), style = Stroke(5f))
                                }
                                else -> drawContext.canvas.nativeCanvas.apply {
                                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                        color = android.graphics.Color.argb((alpha*255).roundToInt(), 52, 209, 179)
                                        textSize = 30f * sx * item.scale
                                        textAlign = android.graphics.Paint.Align.CENTER
                                        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                                    }
                                    save(); rotate(item.rotation, cx, cy); drawText(item.title, cx, cy, p); restore()
                                }
                            }
                            if (index == selected) drawCircle(Color.White, radius = 5f, center = Offset(cx, cy), style = Stroke(2f))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (layers.size > 1) { layers.removeAt(selected); selected = (selected - 1).coerceAtLeast(0) } }) { Icon(Icons.Default.Delete, "Hapus layer") }
                    IconButton(onClick = { layers.add(MotionLayer(title = "Teks ${layers.size + 1}")); selected = layers.lastIndex }) { Icon(Icons.Default.Add, "Tambah layer") }
                    IconButton(onClick = { imagePicker.launch(arrayOf("image/*")) }) { Icon(Icons.Default.Image, "Pilih foto") }
                    IconButton(onClick = { audioPicker.launch(arrayOf("audio/*")) }) { Icon(Icons.Default.MusicNote, "Pilih musik") }
                    FilledIconButton(onClick = { if (playhead >= duration) playhead = 0f; playing = !playing }) { Icon(Icons.Default.PlayArrow, if (playing) "Jeda" else "Putar") }
                }
                if (photo != null) Text("Foto latar dipilih: ${photo!!.lastPathSegment}", fontSize = 11.sp)
                if (music != null) Text("Audio dipilih: ${music!!.lastPathSegment}", fontSize = 11.sp)
                Text("Timeline  •  ${"%.2f".format(playhead)} dtk", fontWeight = FontWeight.SemiBold, color = Ink)
                Slider(value = playhead, onValueChange = { playing = false; playhead = it }, valueRange = 0f..duration)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Durasi", modifier = Modifier.width(58.dp), color = Ink)
                    Slider(value = duration, onValueChange = { duration = it.coerceAtLeast(1f); playhead = playhead.coerceAtMost(duration) }, valueRange = 1f..60f)
                    Text("${duration.roundToInt()}s", color = Ink)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(layer?.title ?: "", { layer?.title = it }, label = { Text("Teks layer") }, modifier = Modifier.weight(1f), singleLine = true)
                    Button(onClick = {
                        layer?.let { current ->
                            current.keys.removeAll { kotlin.math.abs(it.time - playhead) < .05f }
                            current.keys.add(MotionKey(playhead, current.x, current.y, current.scale, current.rotation, current.opacity))
                            Toast.makeText(context, "Keyframe ditambahkan", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("◇ Frame") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Fade", "Zoom", "Blur", "Glow", "Spin", "Pulse").forEach { effect ->
                        FilterChip(selected = layer?.effects?.contains(effect) == true, onClick = {
                            layer?.let { if (!it.effects.add(effect)) it.effects.remove(effect) }
                        }, label = { Text(effect) })
                    }
                }
                Text("Layer", fontWeight = FontWeight.Bold, color = Ink)
                LazyColumn(Modifier.heightIn(max = 105.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    itemsIndexed(layers, key = { _, item -> item.id }) { index, item ->
                        Surface(onClick = { selected = index }, color = if (index == selected) Mint.copy(alpha = .25f) else Color.White, shape = RoundedCornerShape(9.dp)) {
                            Text("${item.title}   •   ${item.keys.size} keyframe", Modifier.fillMaxWidth().padding(10.dp), color = Ink)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { duration = 5f; playhead = 0f; playing = false }) { Text("Reset") }
                    TextButton(onClick = { Toast.makeText(context, "Pilih Simpan untuk menyimpan proyek. Ekspor MP4 sedang disiapkan.", Toast.LENGTH_LONG).show() }) { Text("Ekspor MP4") }
                }
            }
        }
    }
}

private fun saveProject(context: Context, name: String, duration: Float, layers: List<MotionLayer>) {
    val root = JSONObject().put("name", name).put("duration", duration)
    val array = JSONArray()
    layers.forEach { l ->
        val keys = JSONArray()
        l.keys.forEach { k -> keys.put(JSONObject().put("time", k.time).put("x", k.x).put("y", k.y).put("scale", k.scale).put("rotation", k.rotation).put("opacity", k.opacity)) }
        array.put(JSONObject().put("title", l.title).put("kind", l.kind).put("x", l.x).put("y", l.y).put("scale", l.scale).put("rotation", l.rotation).put("opacity", l.opacity).put("keys", keys).put("effects", JSONArray(l.effects.toList())))
    }
    root.put("layers", array)
    context.getSharedPreferences("thurble", Context.MODE_PRIVATE).edit().putString("last_project", root.toString()).apply()
}
