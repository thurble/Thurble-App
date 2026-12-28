package com.thurble.editor.ui.splash

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thurble.editor.data.ProjectRepository
import com.thurble.editor.data.SettingsStore
import com.thurble.editor.ui.components.GlassButton
import com.thurble.editor.ui.components.MintBackground
import com.thurble.editor.ui.components.MintButton
import com.thurble.editor.ui.components.ThurbleLogo
import com.thurble.editor.ui.components.clickableNoIndication
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.SystemBarIcons
import com.thurble.editor.ui.theme.Thurble
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SplashViewModel @Inject constructor(private val repo: ProjectRepository, private val settings: SettingsStore) : ViewModel() {
    private val _hasProjects = MutableStateFlow(false)
    val hasProjects: StateFlow<Boolean> = _hasProjects
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    fun consumeMessage() { _message.value = null }
    val welcomeComplete: StateFlow<Boolean> = settings.welcomeComplete.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        viewModelScope.launch { _hasProjects.value = repo.projectCount() > 0 }
    }

    fun createProject(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.createBlank("Proyek Baru ${repo.projectCount() + 1}") }
                .onSuccess { p ->
                    settings.completeWelcome()
                    onCreated(p.id)
                }
                .onFailure { error ->
                    _message.value = "Gagal membuat proyek: ${error.localizedMessage ?: "coba lagi"}"
                }
        }
    }

    fun completeWelcome(onDone: () -> Unit) {
        viewModelScope.launch {
            settings.completeWelcome()
            onDone()
        }
    }

    fun importFile(uri: Uri, onDone: (String?, String) -> Unit) {
        viewModelScope.launch {
            val r = repo.importProjectFile(uri)
            if (r == null) {
                onDone(null, "Berkas proyek tidak dapat dibaca")
            } else {
                settings.completeWelcome()
                val msg = if (r.skippedLayers > 0) "Diimpor; ${r.skippedLayers} layer media dilewati karena berkasnya tidak ada" else "Proyek diimpor"
                onDone(r.project.id, msg)
            }
        }
    }
}

@Composable
fun SplashScreen(
    onOpenEditor: (String) -> Unit,
    onOpenHome: () -> Unit,
    vm: SplashViewModel = hiltViewModel()
) {
    SystemBarIcons(darkIcons = true)
    val welcomeComplete by vm.welcomeComplete.collectAsState()
    val errorMessage by vm.message.collectAsState()
    val ctx = LocalContext.current
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_LONG).show()
            vm.consumeMessage()
        }
    }
    var showTutorial by remember { mutableStateOf(false) }
    var autoRouted by remember { mutableStateOf(false) }
    var userActionStarted by remember { mutableStateOf(false) }
    LaunchedEffect(welcomeComplete) {
        if (welcomeComplete && !autoRouted && !userActionStarted) {
            autoRouted = true
            onOpenHome()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            userActionStarted = true
            vm.importFile(uri) { id, msg ->
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                if (id != null) onOpenEditor(id)
            }
        }
    }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    MintBackground {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.weight(1f))
            ThurbleLogo(
                190.dp,
                Modifier.graphicsLayer {
                    alpha = appear.value
                    scaleX = 0.8f + 0.2f * appear.value
                    scaleY = 0.8f + 0.2f * appear.value
                }
            )
            Spacer(Modifier.height(8.dp))
            Text("thurble", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
            Text("Video & Motion Editor", fontSize = 14.sp, color = Thurble.Muted)
            Spacer(Modifier.weight(1f))
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(28.dp), alpha = 0.55f).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MintButton("Mulai Buat Proyek", onClick = { userActionStarted = true; vm.createProject(onOpenEditor) }, modifier = Modifier.fillMaxWidth())
                GlassButton("Tutorial & Komunitas", onClick = { showTutorial = true }, modifier = Modifier.fillMaxWidth())
                Row(
                    Modifier.clickableNoIndication { picker.launch(arrayOf("*/*")) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.FileDownload, null, tint = Thurble.Navy, modifier = Modifier.size(20.dp))
                    Text("Import Proyek XML", color = Thurble.Navy, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                Text(
                    "Masuk Beranda",
                    color = Thurble.MintDeep,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clickableNoIndication(onClick = { userActionStarted = true; vm.completeWelcome(onOpenHome) }).padding(vertical = 4.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showTutorial) {
        AlertDialog(
            onDismissRequest = { showTutorial = false },
            confirmButton = { TextButton(onClick = { showTutorial = false }) { Text("Mengerti", color = Thurble.MintDeep) } },
            title = { Text("Tutorial singkat", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Ketuk + untuk membuat proyek, lalu tambahkan video, foto, audio, teks, atau bentuk.")
                    Text("2. Seret klip di timeline untuk memindahkan; tarik tepi klip untuk memangkas.")
                    Text("3. Buka pengaturan layer untuk split, efek, transisi, kecepatan, dan keyframe.")
                    Text("4. Atur gerak dengan kurva easing: Linear, Ease, Overshoot, Bezier, atau Spring.")
                    Text("5. Ekspor dari ikon bagikan di kanan atas; hasil tersimpan di Movies/thurble.")
                }
            },
            containerColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp)
        )
    }
}
