package com.thurble.editor.ui.effects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurLinear
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thurble.editor.domain.EffectCatalog
import com.thurble.editor.domain.EffectCategory
import com.thurble.editor.domain.EffectDef
import com.thurble.editor.ui.components.MintButton
import com.thurble.editor.ui.editor.EditorViewModel
import com.thurble.editor.ui.editor.GestureSlider
import com.thurble.editor.ui.editor.GlassSheet
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.Thurble
import kotlinx.coroutines.launch

private fun iconFor(id: String): ImageVector = when (id) {
    "tiles" -> Icons.Rounded.GridView
    "exposure" -> Icons.Rounded.Brightness6
    "motion_blur" -> Icons.Rounded.BlurOn
    "oscillate" -> Icons.Rounded.Waves
    "glow" -> Icons.Rounded.WbSunny
    "blur" -> Icons.Rounded.BlurLinear
    "pixelate" -> Icons.Rounded.Apps
    "rgb_split" -> Icons.Rounded.Layers
    "grain" -> Icons.Rounded.Grain
    "lut" -> Icons.Rounded.Palette
    EffectCatalog.DUCKING -> Icons.Rounded.VolumeDown
    else -> Icons.Rounded.AutoAwesome
}

/** Bottom sheet daftar efek: pencarian, chip kategori, katalog, dan daftar efek aktif dengan slider parameter. */
@Composable
fun EffectsSheet(vm: EditorViewModel, onDismiss: () -> Unit) {
    val project by vm.project.collectAsState()
    val selectedId by vm.selectedId.collectAsState()
    val layer = project.layer(selectedId)
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(EffectCategory.ALL) }
    var pickedId by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val path = vm.importSupportFile(uri)
                val def = EffectCatalog.find(EffectCatalog.LUT)
                if (path != null && def != null && path.endsWith(".cube", ignoreCase = true)) {
                    vm.addEffect(def, path)
                    tab = 1
                } else {
                    vm.addEffect(def ?: return@launch, null)
                }
            }
        }
    }

    GlassSheet(onDismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Efek", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy, modifier = Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TabPill("Katalog", tab == 0) { tab = 0 }
                TabPill("Aktif (${layer?.effects?.size ?: 0})", tab == 1) { tab = 1 }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (layer == null) {
            Text("Pilih layer di timeline terlebih dahulu.", color = Thurble.Muted, fontSize = 13.sp)
            return@GlassSheet
        }
        if (tab == 0) {
            TextField(
                value = query, onValueChange = { query = it },
                placeholder = { Text("Cari Efek...", color = Thurble.Muted) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = Thurble.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFFEFF7F5), unfocusedContainerColor = Color(0xFFEFF7F5),
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Thurble.Mint
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EffectCategory.values().forEach { c ->
                    val sel = c == category
                    Box(
                        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (sel) Thurble.Mint else Color(0xFFE6F3EF))
                            .clickable { category = c }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) { Text(c.label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (sel) Color.White else Thurble.Navy) }
                }
            }
            Spacer(Modifier.height(10.dp))
            val filtered = EffectCatalog.all.filter { d ->
                (category == EffectCategory.ALL || d.category == category) &&
                    (query.isBlank() || d.title.contains(query, true) || d.subtitle.contains(query, true))
            }
            LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { def ->
                    EffectRow(def, selected = pickedId == def.id) { pickedId = def.id }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MintButton(
                    "Tambahkan Efek", icon = Icons.Rounded.Add,
                    onClick = {
                        val def = pickedId?.let { EffectCatalog.find(it) }
                        if (def == null) return@MintButton
                        if (def.needsFile) lutPicker.launch(arrayOf("*/*")) else { vm.addEffect(def); tab = 1 }
                    },
                    modifier = Modifier.weight(1f), enabled = pickedId != null
                )
                Box(
                    Modifier.size(54.dp).glass(RoundedCornerShape(16.dp), alpha = 0.8f)
                        .clickable {
                            val def = pickedId?.let { EffectCatalog.find(it) }
                            if (def != null && !def.needsFile) { vm.addEffect(def); onDismiss() }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(15.dp).rotate(45f).background(Thurble.MintDeep, RoundedCornerShape(3.dp)))
                }
            }
        } else {
            if (layer.effects.isEmpty()) {
                Text("Belum ada efek pada layer ini.", color = Thurble.Muted, fontSize = 13.sp)
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(layer.effects, key = { it.id }) { inst ->
                        val def = EffectCatalog.find(inst.effectId)
                        if (def != null) {
                            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), alpha = 0.75f, elevated = false).padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(iconFor(def.id), null, tint = Thurble.MintDeep, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Text(def.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = Thurble.Navy, fontSize = 14.sp)
                                    Switch(
                                        checked = inst.enabled, onCheckedChange = { vm.toggleEffect(inst.id) },
                                        colors = SwitchDefaults.colors(checkedTrackColor = Thurble.Mint)
                                    )
                                    IconButton(onClick = { vm.removeEffect(inst.id) }) {
                                        Icon(Icons.Rounded.Close, "Hapus efek", tint = Thurble.Danger)
                                    }
                                }
                                def.params.forEach { p ->
                                    val v = EffectCatalog.param(inst, p.key)
                                    Text("${p.label}: ${"%.2f".format(v)}", fontSize = 12.sp, color = Thurble.Muted)
                                    GestureSlider(v, p.min..p.max, vm) { nv -> vm.setEffectParam(inst.id, p.key, nv) }
                                }
                                if (def.needsFile) {
                                    Text("LUT: ${inst.file?.substringAfterLast('/') ?: "-"}", fontSize = 11.sp, color = Thurble.Muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(30.dp).clip(RoundedCornerShape(15.dp))
            .background(if (selected) Thurble.Navy else Color(0xFFE6F3EF))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 12.sp, color = if (selected) Color.White else Thurble.Navy, fontWeight = FontWeight.Medium) }
}

@Composable
private fun EffectRow(def: EffectDef, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth()
            .glass(shape, alpha = if (selected) 0.95f else 0.7f, elevated = false)
            .then(if (selected) Modifier.border(2.dp, Thurble.Mint, shape) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(iconFor(def.id), null, tint = Thurble.Navy, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(def.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Thurble.Navy)
            Text("${def.category.label} - ${def.subtitle}", fontSize = 12.sp, color = Thurble.Muted)
        }
    }
}
