package com.example.sossafe.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object SosColors {
    val Navy = Color(0xFF0B2878)
    val Ink = Color(0xFF12214F)
    val Blue = Color(0xFF1A4BD6)
    val BlueSoft = Color(0xFFE0E8FF)
    val IconBox = Color(0xFFE6ECF8)
    val Muted = Color(0xFF64748B)
    val Border = Color(0xFFD5DCE8)
    val CardBorder = Color(0xFFE5EAF2)
    val Field = Color(0xFFF4F6FB)

    val Red = Color(0xFFEF4444)
    val RedDark = Color(0xFFBE123C)
    val RedSoft = Color(0xFFFDE8E8)
    val RedText = Color(0xFFC62828)

    val Green = Color(0xFF1F9D4B)
    val GreenSoft = Color(0xFFDDF0E3)
    val Toggle = Color(0xFF10B981)
    val ToggleOff = Color(0xFFB8C1D3)

    val Orange = Color(0xFFB45309)
    val OrangeSoft = Color(0xFFF7E6DC)
}

object SosBrushes {
    val Background = Brush.verticalGradient(listOf(Color(0xFFE2EAFB), Color(0xFFE8ECF4)))
    val Header = Brush.linearGradient(listOf(Color(0xFF0B2878), Color(0xFF1A4BD6)))
    val RedButton = Brush.horizontalGradient(listOf(SosColors.Red, SosColors.RedDark))
    val Countdown = Brush.verticalGradient(listOf(Color(0xFFEF4444), Color(0xFFA31535)))
    val Score = Brush.horizontalGradient(listOf(SosColors.GreenSoft, Color.White))
}

@Composable
fun SosSafeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = SosColors.Navy,
            onPrimary = Color.White,
            background = Color(0xFFE8ECF4),
            surface = Color.White,
            onSurface = SosColors.Ink,
        ),
        content = content,
    )
}
