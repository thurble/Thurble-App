package com.thurble.editor.ui.home

import android.widget.Toast
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.thurble.editor.data.ProjectEntity
import com.thurble.editor.data.SortOrder
import com.thurble.editor.domain.TemplateDef
import com.thurble.editor.domain.Timecode
import com.thurble.editor.domain.aspectLabelOf
import com.thurble.editor.ui.components.GlassBottomNav
import com.thurble.editor.ui.components.MintBackground
import com.thurble.editor.ui.components.NavItem
import com.thurble.editor.ui.components.PillButton
import com.thurble.editor.ui.components.SegmentedTabs
import com.thurble.editor.ui.components.ThurbleLogo
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.profile.ProfileScreen
import com.thurble.editor.ui.theme.SystemBarIcons
import com.thurble.editor.ui.theme.Thurble
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dayFormat = SimpleDateFormat("d MMMM yyyy", Locale("id", "ID"))

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "${bytes}B"
    bytes < 1024 * 1024 -> "%.1fKB".format(Locale.US, bytes / 1024f)
    else -> "%.1fMB".format(Locale.US, bytes / (1024f * 1024f))
}

@Composable
fun HomeScreen(onOpenEditor: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    SystemBarIcons(darkIcons = true)
    val projects by vm.projects.collectAsState()
    val userTemplates by vm.userTemplates.collectAsState()
    val sort by vm.sortOrder.collectAsState()
    val message by vm.message.collectAsState()
    val profilePhotoUri by vm.profilePhotoUri.collectAsState()
    val experience by vm.experience.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var renameTarget by remember { mutableStateOf<ProjectEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectEntity?>(null) }
    var pendingExport by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var showTutorial by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val listState: LazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_LONG).show()
            vm.consumeMessage()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFile(uri, onOpenEditor)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = pendingExport
        if (uri != null && p != null) vm.export(p.first, uri, p.second)
        pendingExport = null
    }
    val profilePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.setProfilePhoto(uri.toString())
        }
    }

    MintBackground {
        if (tab == 3) {
            ProfileScreen(
                experience = experience,
                photoUri = profilePhotoUri,
                onChangePhoto = { profilePhotoPicker.launch(arrayOf("image/*")) },
                modifier = Modifier.fillMaxSize().statusBarsPadding()
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 150.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item { HomeHeader(onMenu = { showAbout = true }) }
                item {
                    Row(
                        Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), alpha = 0.7f).padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.UploadFile, null, tint = Thurble.MintDeep, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Unggah file XML", fontWeight = FontWeight.SemiBold, color = Thurble.Navy, modifier = Modifier.weight(1f))
                        PillButton("Unggah", onClick = { importLauncher.launch(arrayOf("*/*")) })
                    }
                }
                item { SegmentedTabs(listOf("Proyek", "Template Anda", "Elemen"), tab, { tab = it }) }
                when (tab) {
                    0 -> projectItems(
                        projects = projects, sort = sort,
                        onSort = vm::setSort, onOpen = onOpenEditor,
                        onRename = { renameTarget = it }, onDuplicate = { vm.duplicate(it.id) },
                        onTemplate = { vm.saveAsTemplate(it.id) },
                        onExportThurble = { pendingExport = it.id to false; exportLauncher.launch("${safeName(it.name)}.thurble") },
                        onExportXml = { pendingExport = it.id to true; exportLauncher.launch("${safeName(it.name)}.xml") },
                        onDelete = { deleteTarget = it }
                    )
                    1 -> templateItems(vm, userTemplates, onOpenEditor)
                    else -> elementItems(vm, onOpenEditor)
                }
            }
        }
        GlassBottomNav(
            items = listOf(
                NavItem("Beranda", Icons.Rounded.Home),
                NavItem("Proyek", Icons.Rounded.Folder),
                NavItem("Template", Icons.Rounded.GridView),
                NavItem("Profil", Icons.Rounded.Person)
            ),
            selectedIndex = when (tab) { 0 -> 0; 1 -> 2; 3 -> 3; else -> -1 },
            onSelect = { i ->
                when (i) {
                    0, 1 -> { tab = 0; scope.launch { listState.animateScrollToItem(0) } }
                    2 -> tab = 1
                    3 -> tab = 3
                }
            },
            onFab = { vm.createBlank(onOpenEditor) },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Ganti nama proyek", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { vm.rename(target.id, text); renameTarget = null }) { Text("Simpan", color = Thurble.MintDeep) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Batal", color = Thurble.Muted) } },
            containerColor = Color.White.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp)
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Hapus proyek?", fontWeight = FontWeight.Bold) },
            text = { Text("\"${target.name}\" beserta semua media di dalamnya akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = { vm.delete(target.id); deleteTarget = null }) { Text("Hapus", color = Thurble.Danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Batal", color = Thurble.Muted) } },
            containerColor = Color.White.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp)
        )
    }
    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("thurble", fontWeight = FontWeight.Bold) },
            text = { Text("Video & Motion Editor\nVersi 1.1.0\n\nTimeline multi-layer, keyframe dengan kurva easing, efek GLSL, dan ekspor FFmpeg.") },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("Tutup", color = Thurble.MintDeep) } },
            containerColor = Color.White.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp)
        )
    }
    if (showTutorial) {
        AlertDialog(
            onDismissRequest = { showTutorial = false },
            title = { Text("Tutorial singkat", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Ketuk + lalu tambahkan video, foto, audio, teks, atau bentuk.")
                    Text("2. Seret klip untuk memindahkan, tarik tepinya untuk memangkas.")
                    Text("3. Buka pengaturan layer untuk split, efek, transisi, dan keyframe.")
                    Text("4. Ekspor dari ikon bagikan di editor; hasil ada di Movies/thurble.")
                }
            },
            confirmButton = { TextButton(onClick = { showTutorial = false }) { Text("Mengerti", color = Thurble.MintDeep) } },
            containerColor = Color.White.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp)
        )
    }
}

private fun safeName(n: String) = n.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "proyek" }

@Composable
private fun HomeHeader(onMenu: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp)) {
        IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.Rounded.Menu, "Menu", tint = Thurble.Navy)
        }
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("thurble", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
            ThurbleLogo(26.dp)
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .size(36.dp)
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Thurble.MintLight, Thurble.MintDeep))),
            contentAlignment = Alignment.Center
        ) { Text("T", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.projectItems(
    projects: List<ProjectEntity>,
    sort: SortOrder,
    onSort: (SortOrder) -> Unit,
    onOpen: (String) -> Unit,
    onRename: (ProjectEntity) -> Unit,
    onDuplicate: (ProjectEntity) -> Unit,
    onTemplate: (ProjectEntity) -> Unit,
    onExportThurble: (ProjectEntity) -> Unit,
    onExportXml: (ProjectEntity) -> Unit,
    onDelete: (ProjectEntity) -> Unit
) {
    item {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Proyek Anda", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy, modifier = Modifier.weight(1f))
            var open by remember { mutableStateOf(false) }
            Box {
                Row(Modifier.clickable { open = true }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Urutkan menurut ${sort.label}", fontSize = 13.sp, color = Thurble.Muted)
                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Thurble.Muted, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    SortOrder.values().forEach { o ->
                        DropdownMenuItem(text = { Text(o.label) }, onClick = { open = false; onSort(o) })
                    }
                }
            }
        }
    }
    if (projects.isEmpty()) {
        item {
            Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), alpha = 0.6f).padding(28.dp), contentAlignment = Alignment.Center) {
                Text("Belum ada proyek. Ketuk tombol + untuk memulai.", color = Thurble.Muted, fontSize = 14.sp)
            }
        }
    } else {
        val groups: List<Pair<String, List<ProjectEntity>>> =
            if (sort == SortOrder.DATE) {
                projects.groupBy { dayFormat.format(Date(it.updatedAt)) }.toList()
            } else {
                listOf("Semua proyek" to projects)
            }
        groups.forEach { (label, list) ->
            item(key = "h_$label") {
                Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Thurble.Muted)
            }
            list.forEach { e ->
                item(key = e.id) {
                    ProjectCard(
                        e = e, onOpen = { onOpen(e.id) },
                        onRename = { onRename(e) }, onDuplicate = { onDuplicate(e) }, onTemplate = { onTemplate(e) },
                        onExportThurble = { onExportThurble(e) }, onExportXml = { onExportXml(e) }, onDelete = { onDelete(e) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(
    e: ProjectEntity,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onTemplate: () -> Unit,
    onExportThurble: () -> Unit,
    onExportXml: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), alpha = 0.72f).clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumb(e)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(e.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Thurble.Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${aspectLabelOf(e.width, e.height)} | ${minOf(e.width, e.height)}p | ${formatSize(e.sizeBytes)} | ${e.fps}fps",
                fontSize = 12.sp, color = Thurble.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        var open by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { open = true }) { Icon(Icons.Rounded.MoreHoriz, "Menu proyek", tint = Thurble.Navy) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { open = false; onRename() })
                DropdownMenuItem(text = { Text("Duplikat") }, onClick = { open = false; onDuplicate() })
                DropdownMenuItem(text = { Text("Simpan sebagai template") }, onClick = { open = false; onTemplate() })
                DropdownMenuItem(text = { Text("Ekspor .thurble") }, onClick = { open = false; onExportThurble() })
                DropdownMenuItem(text = { Text("Ekspor XML") }, onClick = { open = false; onExportXml() })
                DropdownMenuItem(text = { Text("Hapus", color = Thurble.Danger) }, onClick = { open = false; onDelete() })
            }
        }
    }
}

@Composable
private fun Thumb(e: ProjectEntity) {
    val shape = RoundedCornerShape(14.dp)
    Box(Modifier.width(64.dp).height(92.dp).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFFCFF3EA), Color(0xFFA6E8D8))))) {
        val path = e.thumbPath
        if (path != null && File(path).exists()) {
            AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ThurbleLogo(34.dp) }
        }
        Text(
            Timecode.hms(e.durationMs),
            color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 4.dp, vertical = 1.dp)
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.templateItems(
    vm: HomeViewModel,
    userTemplates: List<ProjectEntity>,
    onOpen: (String) -> Unit
) {
    item {
        Text("Template", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
    }
    if (userTemplates.isEmpty()) {
        item {
            Box(
                Modifier.fillMaxWidth()
                    .glass(RoundedCornerShape(22.dp), alpha = 0.6f)
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.GridView, null, tint = Thurble.Muted, modifier = Modifier.size(34.dp))
                    Text("Belum ada template", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Thurble.Navy)
                    Text("Template bawaan telah dihapus. Simpan proyek sendiri sebagai template untuk melihatnya di sini.", fontSize = 12.sp, color = Thurble.Muted)
                }
            }
        }
    } else {
        userTemplates.forEach { t ->
            item(key = "ut_${t.id}") {
                TemplateRow(title = t.name, subtitle = "${aspectLabelOf(t.width, t.height)} | ${t.fps}fps") {
                    vm.createFromUserTemplate(t, onOpen)
                }
            }
        }
    }
}

@Composable
private fun TemplateRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), alpha = 0.72f).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = Thurble.Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 12.sp, color = Thurble.Muted)
        }
        PillButton("Pakai", onClick = onClick)
    }
}

@Composable
private fun PresetCard(def: TemplateDef, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.glass(RoundedCornerShape(20.dp), alpha = 0.72f).clickable(onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val aspect = def.preset.width.toFloat() / def.preset.height
        Box(Modifier.fillMaxWidth().height(86.dp), contentAlignment = Alignment.Center) {
            val landscapeHeight = (86f / aspect * 0.9f).coerceAtLeast(30f)
            val boxModifier = if (aspect >= 1f) Modifier.fillMaxWidth(0.9f).height(landscapeHeight.dp)
            else Modifier.height(86.dp).width((86f * aspect).dp)
            Box(
                boxModifier.clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Thurble.MintLight, Thurble.MintDeep))),
                contentAlignment = Alignment.Center
            ) { Text(def.style.label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) }
        }
        Text(def.preset.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Thurble.Navy, maxLines = 1)
        Text(def.style.label, fontSize = 11.sp, color = Thurble.Muted, maxLines = 1)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.elementItems(vm: HomeViewModel, onOpen: (String) -> Unit) {
    item { Text("Elemen", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy) }
    vm.elements.forEach { el ->
        item(key = "el_${el.id}") {
            TemplateRow(title = el.title, subtitle = el.subtitle) { vm.createElement(el, onOpen) }
        }
    }
}
