package com.thurble.editor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import com.thurble.editor.R
import com.thurble.editor.ui.modifier.glass
import com.thurble.editor.ui.theme.Thurble

fun Modifier.clickableNoIndication(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        enabled = enabled,
        onClick = onClick
    )
}

@Composable
fun ThurbleLogo(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.thurble_logo),
        contentDescription = "thurble",
        modifier = modifier.size(size)
    )
}

private fun DrawScope.blob(center: Offset, radius: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.75f), Thurble.MintLight.copy(alpha = 0.22f), Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
    drawCircle(color = Color.White.copy(alpha = 0.35f), radius = radius, center = center, style = Stroke(width = 2f))
}

@Composable
fun MintBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Thurble.BgTop, Thurble.Bg, Color(0xFFD5F3EA))))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            blob(Offset(size.width * 0.95f, size.height * 0.07f), size.width * 0.30f)
            blob(Offset(size.width * 0.04f, size.height * 0.82f), size.width * 0.36f)
            blob(Offset(size.width * 0.84f, size.height * 0.56f), size.width * 0.15f)
        }
        content()
    }
}

@Composable
fun MintButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 54.dp
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(height)
            .shadow(10.dp, shape, ambientColor = Thurble.Mint.copy(alpha = 0.35f), spotColor = Thurble.Mint.copy(alpha = 0.35f))
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Thurble.Mint, Thurble.MintDeep)))
            .drawBehind {
                drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent), endY = size.height * 0.55f))
            }
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Text(text, color = if (enabled) Color.White else Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 54.dp
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(height)
            .glass(shape, alpha = 0.7f)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, null, tint = Thurble.Navy, modifier = Modifier.size(20.dp))
            Text(text, color = Thurble.Navy, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Thurble.Mint, Thurble.MintDeep)))
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
fun SegmentedTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            val shape = RoundedCornerShape(14.dp)
            Box(
                Modifier
                    .height(38.dp)
                    .then(
                        if (sel) Modifier.clip(shape).background(Thurble.Navy)
                        else Modifier.glass(shape, alpha = 0.7f, elevated = false)
                    )
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (sel) Color.White else Thurble.Navy, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

data class NavItem(val label: String, val icon: ImageVector)

/** Bottom nav kaca dengan FAB "+" mint di tengah. Item kiri: indeks 0..1, kanan: 2..3. */
@Composable
fun GlassBottomNav(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onFab: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(66.dp)
                .glass(RoundedCornerShape(30.dp), alpha = 0.78f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { i, item ->
                if (i == 2) Box(Modifier.width(76.dp))
                val sel = i == selectedIndex
                Column(
                    Modifier.weight(1f).clickableNoIndication { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(item.icon, null, tint = if (sel) Thurble.Mint else Thurble.Muted, modifier = Modifier.size(24.dp))
                    Text(item.label, fontSize = 11.sp, color = if (sel) Thurble.Mint else Thurble.Muted, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-22).dp)
                .size(60.dp)
                .shadow(14.dp, CircleShape, ambientColor = Thurble.Mint.copy(alpha = 0.5f), spotColor = Thurble.Mint.copy(alpha = 0.5f))
                .clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Thurble.MintLight, Thurble.Mint, Thurble.MintDeep)))
                .border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape)
                .clickable(onClick = onFab),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Add, "Proyek baru", tint = Color.White, modifier = Modifier.size(32.dp))
        }
    }
}

@Composable
fun GlassCardBox(modifier: Modifier = Modifier, shape: RoundedCornerShape = RoundedCornerShape(20.dp), content: @Composable BoxScope.() -> Unit) {
    Box(modifier.glass(shape, alpha = 0.7f), content = content)
}
