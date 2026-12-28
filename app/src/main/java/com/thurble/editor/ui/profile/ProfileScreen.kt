package com.thurble.editor.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.thurble.editor.ui.components.MintBackground
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.Thurble

@Composable
fun ProfileScreen(
    experience: Int,
    photoUri: String?,
    onChangePhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val safeExp = experience.coerceAtLeast(0)
    val level = safeExp / 100 + 1
    val progress = (safeExp % 100) / 100f

    MintBackground(modifier) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text("Profil", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), alpha = 0.76f).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(108.dp).clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(Thurble.MintLight, Thurble.MintDeep)))
                        .clickable(onClick = onChangePhoto),
                    contentAlignment = Alignment.Center
                ) {
                    if (photoUri.isNullOrBlank()) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(58.dp))
                    } else {
                        AsyncImage(
                            model = photoUri,
                            contentDescription = "Foto profil",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Icon(
                        Icons.Rounded.AddAPhoto,
                        contentDescription = "Ubah foto profil",
                        tint = Color.White,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(7.dp).size(23.dp)
                            .clip(CircleShape).background(Thurble.Navy.copy(alpha = 0.72f)).padding(4.dp)
                    )
                }
                Text("Editor Thurble", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
                Text("Kreator video & motion", fontSize = 12.sp, color = Thurble.Muted)
                Text(
                    "Ubah foto profil",
                    fontSize = 12.sp,
                    color = Thurble.MintDeep,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(30.dp)).clickable(onClick = onChangePhoto).padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), alpha = 0.76f).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = Thurble.MintDeep, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Level $level", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Thurble.Navy)
                        Text("$safeExp XP terkumpul", fontSize = 12.sp, color = Thurble.Muted)
                    }
                    Text("${safeExp % 100}/100 XP", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Thurble.MintDeep)
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(9.dp).clip(CircleShape),
                    color = Thurble.MintDeep,
                    trackColor = Thurble.MintLight.copy(alpha = 0.45f)
                )
                Text("Setiap perubahan yang disimpan di editor mendapat +5 XP. Kumpulkan 100 XP untuk naik level.", fontSize = 12.sp, color = Thurble.Muted, lineHeight = 17.sp)
            }
            Column(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp), alpha = 0.62f).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("Tentang level", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Thurble.Navy)
                Text("Level menunjukkan aktivitas editing kamu. XP tersimpan otomatis di perangkat ini.", fontSize = 12.sp, color = Thurble.Muted, lineHeight = 17.sp)
            }
        }
    }
}
