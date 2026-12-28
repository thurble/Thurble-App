package com.thurble.editor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import com.google.accompanist.systemuicontroller.rememberSystemUiController

object Thurble {
    val Mint = Color(0xFF34D1B3)
    val MintLight = Color(0xFF7DF9D4)
    val MintDeep = Color(0xFF2BB89B)
    val Navy = Color(0xFF1E1E2E)
    val Bg = Color(0xFFEAF7F4)
    val BgTop = Color(0xFFF7FFFC)
    val Muted = Color(0xFF6B7A86)

    val EditorBg = Color(0xFF1A202C)
    val EditorPanel = Color(0xFF232B3B)
    val EditorLine = Color(0xFF334057)
    val EditorText = Color(0xFFE8EEF5)
    val EditorMuted = Color(0xFF8E9BB0)
    val Danger = Color(0xFFF4795B)
}

@Composable
fun ThurbleTheme(content: @Composable () -> Unit) {
    val scheme = lightColorScheme(
        primary = Thurble.Mint,
        onPrimary = Color.White,
        secondary = Thurble.MintDeep,
        background = Thurble.Bg,
        onBackground = Thurble.Navy,
        surface = Color.White,
        onSurface = Thurble.Navy,
        surfaceVariant = Color(0xFFDFF3EE),
        onSurfaceVariant = Thurble.Muted
    )
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}

/** Mengatur warna ikon status/navigasi bar per layar (bar tetap transparan, edge-to-edge). */
@Composable
fun SystemBarIcons(darkIcons: Boolean) {
    val controller = rememberSystemUiController()
    DisposableEffect(darkIcons) {
        controller.setSystemBarsColor(Color.Transparent, darkIcons = darkIcons)
        onDispose { }
    }
}
