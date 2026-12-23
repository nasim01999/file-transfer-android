package com.filetransfer.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

// نفس ألوان تطبيق الآيفون
data class FtColors(
    val bg: Color,
    val card: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val mut: Color,
    val txt: Color,
    val fill: Color,
    val warn: Color,
    val bad: Color
)

val palette = listOf(
    Color(0xFF5ABF8F),
    Color(0xFF5C9EF5),
    Color(0xFFF5A84D),
    Color(0xFFAD8CF2),
    Color(0xFFF27FB3),
    Color(0xFFF5D45A)
)

// أيقونات الأجهزة: نفس معاني أيقونات الآيفون
val icons = listOf("\uD83D\uDDA5\uFE0F", "\uD83D\uDCBB", "\uD83C\uDFE0", "\uD83D\uDCBC", "\uD83D\uDDC4\uFE0F", "\uD83E\uDE7A")

val darkColors = FtColors(
    bg = Color(0xFF0B0E12),
    card = Color(0xFF121820),
    line = Color(0x14FFFFFF),
    accent = Color(0xFF5ABF8F),
    onAccent = Color(0xFF08120D),
    mut = Color(0xFF9AA3AE),
    txt = Color(0xFFFFFFFF),
    fill = Color(0x14FFFFFF),
    warn = Color(0xFFF5A84D),
    bad = Color(0xFFE6665C)
)

val lightColors = FtColors(
    bg = Color(0xFFF2F4F7),
    card = Color(0xFFFFFFFF),
    line = Color(0x17000000),
    accent = Color(0xFF0C8F66),
    onAccent = Color(0xFFFFFFFF),
    mut = Color(0xFF5E6B7A),
    txt = Color(0xFF18202B),
    fill = Color(0x0F000000),
    warn = Color(0xFFF5A84D),
    bad = Color(0xFFE6665C)
)

val LocalFt = staticCompositionLocalOf { darkColors }

@Composable
fun ft(): FtColors = LocalFt.current

@Composable
fun App() {
    val dark = when (Store.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val c = if (dark) darkColors else lightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg,
            surface = c.card, onSurface = c.txt, onBackground = c.txt
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg,
            surface = c.card, onSurface = c.txt, onBackground = c.txt
        )
    }
    CompositionLocalProvider(
        LocalFt provides c,
        LocalLayoutDirection provides LayoutDirection.Rtl
    ) {
        MaterialTheme(colorScheme = scheme) {
            RootScreen()
        }
    }
}
