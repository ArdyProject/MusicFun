package com.funmusic.ardy.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.funmusic.ardy.data.AppThemeId

data class MangaPalette(
    val isDark: Boolean,
    val backgroundBrush: Brush,
    val surface: Color,
    val surfaceMuted: Color,
    val text: Color,
    val mutedText: Color,
    val border: Color,
    val accent: Color,
    val onAccent: Color
)

@Composable
fun resolveMangaPalette(themeId: AppThemeId, hasCustomWallpaper: Boolean): MangaPalette {
    val systemDark = isSystemInDarkTheme()
    if (hasCustomWallpaper) {
        return MangaPalette(
            isDark = true,
            backgroundBrush = Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent)),
            surface = Color(0xCC141519),
            surfaceMuted = Color(0xDD20222A),
            text = Color(0xFFFAFAFA),
            mutedText = Color(0xFFA1A1AA),
            border = Color(0xFFE4E4E7),
            accent = Color(0xFFE11D48),
            onAccent = Color.White
        )
    }

    return when (themeId) {
        AppThemeId.LIGHT -> MangaPalette(
            isDark = false,
            backgroundBrush = Brush.verticalGradient(listOf(Color(0xFFF8F7F4), Color(0xFFF8F7F4))),
            surface = Color.White,
            surfaceMuted = Color(0xFFF4F4F5),
            text = Color(0xFF09090B),
            mutedText = Color(0xFF52525B),
            border = Color(0xFF09090B),
            accent = Color(0xFFE11D48),
            onAccent = Color.White
        )
        AppThemeId.DARK -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.verticalGradient(listOf(Color(0xFF0F1013), Color(0xFF0F1013))),
            surface = Color(0xFF181A20),
            surfaceMuted = Color(0xFF22252E),
            text = Color(0xFFFAFAFA),
            mutedText = Color(0xFFA1A1AA),
            border = Color(0xFFE4E4E7),
            accent = Color(0xFFF43F5E),
            onAccent = Color.White
        )
        AppThemeId.SYSTEM -> if (systemDark) {
            resolveMangaPalette(AppThemeId.DARK, false)
        } else {
            resolveMangaPalette(AppThemeId.LIGHT, false)
        }
        AppThemeId.GRAD_BLACK -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF09090B), Color(0xFF27272A))),
            surface = Color(0xE618181B),
            surfaceMuted = Color(0xCC27272A),
            text = Color.White,
            mutedText = Color(0xFFA1A1AA),
            border = Color(0xFFD4D4D8),
            accent = Color(0xFFFACC15),
            onAccent = Color.Black
        )
        AppThemeId.GRAD_BLUE -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF172554), Color(0xFF1E1B4B))),
            surface = Color(0xE6172554),
            surfaceMuted = Color(0xCC1E3A8A),
            text = Color.White,
            mutedText = Color(0xFFBFDBFE),
            border = Color(0xFF7DD3FC),
            accent = Color(0xFF38BDF8),
            onAccent = Color(0xFF082F49)
        )
        AppThemeId.GRAD_ICE_BLUE -> MangaPalette(
            isDark = false,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD))),
            surface = Color(0xEBFFFFFF),
            surfaceMuted = Color(0xCCE0F2FE),
            text = Color(0xFF0F172A),
            mutedText = Color(0xFF475569),
            border = Color(0xFF0F172A),
            accent = Color(0xFF0284C7),
            onAccent = Color.White
        )
        AppThemeId.GRAD_NAVY -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF061329), Color(0xFF111C3A))),
            surface = Color(0xE60C1F3D),
            surfaceMuted = Color(0xCC142C54),
            text = Color(0xFFF8FAFC),
            mutedText = Color(0xFFCBD5E1),
            border = Color(0xFF93C5FD),
            accent = Color(0xFFFBBF24),
            onAccent = Color(0xFF0F172A)
        )
        AppThemeId.GRAD_RED -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF4C0519), Color(0xFF09090B))),
            surface = Color(0xE64C0519),
            surfaceMuted = Color(0xCC7F1D1D),
            text = Color(0xFFFFF1F2),
            mutedText = Color(0xFFFECDD3),
            border = Color(0xFFFDA4AF),
            accent = Color(0xFFFB7185),
            onAccent = Color(0xFF09090B)
        )
        AppThemeId.GRAD_YELLOW -> MangaPalette(
            isDark = false,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFFFEF3C7), Color(0xFFFED7AA))),
            surface = Color(0xEBFFFFFF),
            surfaceMuted = Color(0xCCFEF3C7),
            text = Color(0xFF1C1917),
            mutedText = Color(0xFF57534E),
            border = Color(0xFF1C1917),
            accent = Color(0xFF1C1917),
            onAccent = Color(0xFFFDE047)
        )
        AppThemeId.GRAD_GREEN -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF022C22), Color(0xFF09090B))),
            surface = Color(0xE6022C22),
            surfaceMuted = Color(0xCC115E59),
            text = Color(0xFFECFDF5),
            mutedText = Color(0xFFA7F3D0),
            border = Color(0xFF6EE7B7),
            accent = Color(0xFF34D399),
            onAccent = Color(0xFF022C22)
        )
        AppThemeId.GRAD_PURPLE -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF3B0764), Color(0xFF1E1B4B))),
            surface = Color(0xE63B0764),
            surfaceMuted = Color(0xCC312E81),
            text = Color(0xFFFAF5FF),
            mutedText = Color(0xFFE9D5FF),
            border = Color(0xFFD8B4FE),
            accent = Color(0xFFE879F9),
            onAccent = Color(0xFF3B0764)
        )
        AppThemeId.GRAD_BROWN -> MangaPalette(
            isDark = true,
            backgroundBrush = Brush.linearGradient(listOf(Color(0xFF3B281D), Color(0xFF1C1917))),
            surface = Color(0xE62A1D15),
            surfaceMuted = Color(0xCC3D2B20),
            text = Color(0xFFFFFBEB),
            mutedText = Color(0xFFFDE68A),
            border = Color(0xFFFDE68A),
            accent = Color(0xFFFCD34D),
            onAccent = Color(0xFF1C1917)
        )
    }
}

@Composable
fun MusicFunTheme(
    palette: MangaPalette,
    content: @Composable () -> Unit
) {
    val scheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = Color.Transparent,
            surface = palette.surface,
            onSurface = palette.text
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = Color.Transparent,
            surface = palette.surface,
            onSurface = palette.text
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
