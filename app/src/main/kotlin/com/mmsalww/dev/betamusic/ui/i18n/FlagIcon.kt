package com.mmsalww.dev.betamusic.ui.i18n

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun FlagIcon(
    language: AppLanguage,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(4.dp)
    Canvas(
        modifier = modifier
            .size(width = 28.dp, height = 20.dp)
            .clip(shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        val w = size.width
        val h = size.height
        when (language) {
            AppLanguage.RU -> {
                drawRect(Color.White, Offset.Zero, Size(w, h / 3f))
                drawRect(Color(0xFF0039A6), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFD52B1E), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            AppLanguage.EN -> {
                drawRect(Color(0xFFB22234), Offset.Zero, Size(w, h))
                val stripeH = h / 7f
                listOf(1, 3, 5).forEach { i ->
                    drawRect(Color.White, Offset(0f, i * stripeH), Size(w, stripeH * 0.72f))
                }
                drawRect(Color(0xFF3C3B6E), Offset.Zero, Size(w * 0.44f, h * 0.54f))
                for (r in 0..2) {
                    for (c in 0..2) {
                        drawCircle(
                            Color.White,
                            radius = h * 0.038f,
                            center = Offset(w * (0.09f + c * 0.12f), h * (0.12f + r * 0.15f)),
                        )
                    }
                }
            }
            AppLanguage.ZH -> {
                drawRect(Color(0xFFDE2910), Offset.Zero, Size(w, h))
                drawCircle(Color(0xFFFFDE00), radius = h * 0.16f, center = Offset(w * 0.22f, h * 0.34f))
                drawCircle(Color(0xFFFFDE00), radius = h * 0.055f, center = Offset(w * 0.39f, h * 0.18f))
                drawCircle(Color(0xFFFFDE00), radius = h * 0.055f, center = Offset(w * 0.45f, h * 0.30f))
                drawCircle(Color(0xFFFFDE00), radius = h * 0.055f, center = Offset(w * 0.44f, h * 0.45f))
                drawCircle(Color(0xFFFFDE00), radius = h * 0.055f, center = Offset(w * 0.38f, h * 0.54f))
            }
            AppLanguage.DE -> {
                drawRect(Color(0xFF181818), Offset.Zero, Size(w, h / 3f))
                drawRect(Color(0xFFDD0000), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFFFCE00), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            AppLanguage.FR -> {
                drawRect(Color(0xFF002395), Offset.Zero, Size(w / 3f, h))
                drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFED2939), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            AppLanguage.ES -> {
                drawRect(Color(0xFFAA151B), Offset.Zero, Size(w, h * 0.25f))
                drawRect(Color(0xFFF1BF00), Offset(0f, h * 0.25f), Size(w, h * 0.5f))
                drawRect(Color(0xFFAA151B), Offset(0f, h * 0.75f), Size(w, h * 0.25f))
                drawRect(Color(0xFFAA151B), Offset(w * 0.18f, h * 0.37f), Size(w * 0.11f, h * 0.26f))
            }
            AppLanguage.PT -> {
                drawRect(Color(0xFF009C3B), Offset.Zero, Size(w, h))
                val diamond = Path().apply {
                    moveTo(w / 2f, h * 0.15f)
                    lineTo(w * 0.87f, h / 2f)
                    lineTo(w / 2f, h * 0.85f)
                    lineTo(w * 0.13f, h / 2f)
                    close()
                }
                drawPath(diamond, Color(0xFFFFDF00))
                drawCircle(Color(0xFF002776), radius = h * 0.19f, center = Offset(w / 2f, h / 2f))
                drawLine(
                    color = Color.White,
                    start = Offset(w * 0.36f, h * 0.49f),
                    end = Offset(w * 0.64f, h * 0.52f),
                    strokeWidth = h * 0.05f,
                )
                drawPath(diamond, Color.Transparent, style = Stroke(0.1f))
            }
            AppLanguage.JA -> {
                drawRect(Color.White, Offset.Zero, Size(w, h))
                drawCircle(Color(0xFFBC002D), radius = h * 0.27f, center = Offset(w / 2f, h / 2f))
            }
        }
    }
}
