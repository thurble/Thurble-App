package com.thurble.editor.ui.modifier

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * iOS Liquid Glass di Compose: lapisan putih translusen, border putih 0.35, highlight gloss diagonal,
 * sudut 20dp, dan bayangan lembut (y=8, blur=24, alpha 0.08).
 */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color = Color.White,
    alpha: Float = 0.65f,
    borderAlpha: Float = 0.35f,
    borderColor: Color = Color.White,
    elevated: Boolean = true,
    glossy: Boolean = true
): Modifier {
    var m: Modifier = this
    if (elevated) {
        m = m.shadow(
            elevation = 12.dp,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = 0.08f),
            spotColor = Color.Black.copy(alpha = 0.08f)
        )
    }
    m = m.clip(shape).background(tint.copy(alpha = alpha))
    if (glossy) {
        m = m.drawBehind {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.10f), Color.Transparent),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            )
            val streak = Path().apply {
                moveTo(size.width * 0.52f, 0f)
                lineTo(size.width * 0.66f, 0f)
                lineTo(size.width * 0.34f, size.height)
                lineTo(size.width * 0.20f, size.height)
                close()
            }
            drawPath(streak, Color.White.copy(alpha = 0.10f))
        }
    }
    return m.border(1.dp, borderColor.copy(alpha = borderAlpha), shape)
}

/** Varian gelap untuk panel editor. */
fun Modifier.glassDark(shape: Shape = RoundedCornerShape(20.dp)): Modifier =
    glass(shape = shape, tint = Color(0xFF2A3447), alpha = 0.78f, borderAlpha = 0.14f, elevated = false)
