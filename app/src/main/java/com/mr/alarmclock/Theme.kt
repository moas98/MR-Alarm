package com.mr.alarmclock

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val MRBlue = Color(0xFF3E91FF)
/** Colour of a day that rings only every other week. */
val MROrange = Color(0xFFFF9F0A)

@Composable
fun MRTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (dark) darkColorScheme(
        primary = MRBlue, onPrimary = Color.White,
        background = Color.Black, onBackground = Color(0xFFF5F5F5),
        surface = Color.Black, onSurface = Color(0xFFF5F5F5),
        surfaceVariant = Color(0xFF171717), onSurfaceVariant = Color(0xFF8E8E93),
        surfaceContainerLow = Color(0xFF0F0F0F),
        surfaceContainer = Color(0xFF171717),          // elevated AMOLED cards
        surfaceContainerHigh = Color(0xFF242424),
        surfaceContainerHighest = Color(0xFF2C2C2C),
        outlineVariant = Color(0xFF2C2C2C), error = Color(0xFFFF5A5F),
    ) else lightColorScheme(
        primary = MRBlue, onPrimary = Color.White,
        background = Color(0xFFF2F2F7), onBackground = Color(0xFF111111),
        surface = Color(0xFFF2F2F7), onSurface = Color(0xFF111111),
        surfaceVariant = Color.White, onSurfaceVariant = Color(0xFF7A7A80),
        surfaceContainerLow = Color(0xFFF7F7FA),
        surfaceContainer = Color.White,
        surfaceContainerHigh = Color(0xFFE9E9EF),
        surfaceContainerHighest = Color(0xFFDEDEE6),
        outlineVariant = Color(0xFFDADAE0), error = Color(0xFFE5383B),
    )
    val sans = FontFamily.SansSerif
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(
            headlineMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp),
            titleLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold, fontSize = 22.sp),
            bodyLarge = TextStyle(fontFamily = sans, fontSize = 16.sp),
            labelLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
        ),
        shapes = Shapes(
            small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(32.dp), extraLarge = RoundedCornerShape(36.dp),
        ),
        content = content,
    )
}
