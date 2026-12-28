package com.thurble.editor.ui.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.thurble.editor.export.ExportState
import com.thurble.editor.render.GlRenderEngine
import com.thurble.editor.render.PreviewMediaController
import com.thurble.editor.ui.effects.EffectsSheet
import com.thurble.editor.ui.keyframe.KeyframeCurveScreen
import com.thurble.editor.ui.modifier.glassDark
import com.thurble.editor.ui.theme.SystemBarIcons
import com.thurble.editor.ui.theme.Thurble

private enum class EditorSheet { NONE, ADD, LAYER, EFFECTS, EXPORT, SETTINGS }

private sealed interface TextMode {
    data object New : TextMode
    data class Edit(val layerId: String) : TextMode
}

@Composable
fun EditorScreen(onBack: () -> Unit, vm: EditorViewModel = hiltViewModel()) {
    SystemBarIcons(darkIcons = false)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val loaded by vm.loaded.collectAsState()
    val loadFailed by vm.loadFailed.collectAsState()
    val project by vm.project.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val message by vm.message.collectAsState()
    val exportState by vm.exportState.collectAsState()
    var sheet by remember { mutableStateOf(EditorSheet.NONE) }
    var keyframeOpen by remember { mutableStateOf(false) }
    var textMode by remember { mutableStateOf<TextMode?>(null) }

    val engine = remember { GlRenderEngine(ctx.applicationContext, vm.shaderStore) }
    val media = remember { PreviewMediaController(ctx, engine, scope) }
    DisposableEffect(Unit) {
        onDispose {
            vm.pause()
            media.release()
            engine.release()
            vm.saveNow()
        }
    }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris -> vm.addMedia(uris) }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> vm.addMedia(uris) }

    BackHandler(enabled = keyframeOpen) { keyframeOpen = false }

    Box(Modifier.fillMaxSize().background(Thurble.EditorBg)) {
        if (loadFailed) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Proyek tidak bisa dibuka", color = Thurble.EditorText, fontSize = 18.sp, textAlign = TextAlign.Center)
                Text("Data proyek tidak ditemukan atau gagal dimuat. Kembali ke beranda lalu buat proyek baru.", color = Thurble.EditorMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                IconButton(onClick = onBack, modifier = Modifier.padding(top = 16.dp)) {
                    Icon(Icons.Rounded.ArrowBack, "Kembali ke beranda", tint = Thurble.Mint)
                }
            }
        } else if (!loaded) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Thurble.Mint)
        } else {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                EditorTopBar(
                    title = project.name,
                    exporting = exportState is ExportState.Running,
                    onBack = onBack,
                    onSettings = { sheet = EditorSheet.SETTINGS },
                    onExport = { sheet = EditorSheet.EXPORT }
                )
                PreviewPane(vm, engine, media, Modifier.weight(if (keyframeOpen) 0.8f else 1f).fillMaxWidth())
                if (keyframeOpen) {
                    KeyframeCurveScreen(vm, onClose = { keyframeOpen = false }, modifier = Modifier.weight(1.2f).fillMaxWidth())
                } else {
                    TransportBar(vm, onLayerSettings = {
                        if (vm.selected() == null) Toast.makeText(ctx, "Pilih layer di timeline terlebih dahulu", Toast.LENGTH_SHORT).show()
                        else sheet = EditorSheet.LAYER
                    })
                    TimelineArea(vm, onAdd = { sheet = EditorSheet.ADD }, modifier = Modifier.height(250.dp))
                }
            }
        }
    }

    val layer = project.layer(selectedId)
    when (sheet) {
        EditorSheet.NONE -> Unit
        EditorSheet.ADD -> AddSheet(
            onDismiss = { sheet = EditorSheet.NONE },
            onPickMedia = {
                sheet = EditorSheet.NONE
                mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onPickAudio = {
                sheet = EditorSheet.NONE
                audioPicker.launch(arrayOf("audio/*"))
            },
            onText = { sheet = EditorSheet.NONE; textMode = TextMode.New },
            onShape = { vm.addShape(it); sheet = EditorSheet.NONE }
        )
        EditorSheet.LAYER -> if (layer != null) {
            LayerSheet(
                vm = vm, layer = layer,
                onDismiss = { sheet = EditorSheet.NONE },
                onEffects = { sheet = EditorSheet.EFFECTS },
                onKeyframes = { keyframeOpen = true },
                onEditText = { textMode = TextMode.Edit(layer.id) }
            )
        } else sheet = EditorSheet.NONE
        EditorSheet.EFFECTS -> EffectsSheet(vm) { sheet = EditorSheet.NONE }
        EditorSheet.EXPORT -> ExportSheet(vm) { sheet = EditorSheet.NONE }
        EditorSheet.SETTINGS -> ProjectSettingsDialog(vm) { sheet = EditorSheet.NONE }
    }

    textMode?.let { mode ->
        val existing = (mode as? TextMode.Edit)?.let { project.layer(it.layerId)?.text }
        TextDialog(vm, existing, onDismiss = { textMode = null }) { spec ->
            if (mode is TextMode.Edit) vm.updateText(mode.layerId, spec) else vm.addText(spec)
            textMode = null
        }
    }
}

@Composable
private fun EditorTopBar(title: String, exporting: Boolean, onBack: () -> Unit, onSettings: () -> Unit, onExport: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Kembali", tint = Thurble.EditorText) }
        Text(
            title, Modifier.weight(1f), color = Thurble.EditorText, fontSize = 13.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center
        )
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Pengaturan proyek", tint = Thurble.EditorText) }
        IconButton(onClick = onExport) {
            if (exporting) CircularProgressIndicator(Modifier.size(20.dp), color = Thurble.Mint, strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Share, "Ekspor", tint = Thurble.EditorText)
        }
    }
}

@Composable
private fun TransportBar(vm: EditorViewModel, onLayerSettings: () -> Unit) {
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val playing by vm.playing.collectAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).glassDark(RoundedCornerShape(18.dp)).padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TransportIcon(Icons.Rounded.Undo, "Undo", canUndo) { vm.undo() }
        TransportIcon(Icons.Rounded.Redo, "Redo", canRedo) { vm.redo() }
        TransportIcon(Icons.Rounded.SkipPrevious, "Ke awal", true) { vm.skipBack() }
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Thurble.MintLight, Thurble.MintDeep)))
                .clickable { vm.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Jeda" else "Putar", tint = Color.White, modifier = Modifier.size(28.dp))
        }
        TransportIcon(Icons.Rounded.SkipNext, "Ke berikutnya", true) { vm.skipForward() }
        TransportIcon(Icons.Rounded.ContentCopy, "Duplikat", true) { vm.duplicateSelected() }
        TransportIcon(Icons.Rounded.Tune, "Pengaturan layer", true) { onLayerSettings() }
    }
}

@Composable
private fun TransportIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(42.dp)) {
        Icon(icon, description, tint = if (enabled) Thurble.EditorText else Thurble.EditorMuted.copy(alpha = 0.45f), modifier = Modifier.size(22.dp))
    }
}
