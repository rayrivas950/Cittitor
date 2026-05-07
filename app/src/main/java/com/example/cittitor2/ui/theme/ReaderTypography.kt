package com.example.cittitor2.ui.theme

import androidx.compose.ui.text.googlefonts.GoogleFont
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.cittitor2.R

/**
 * Configuración de las fuentes de Google para el lector.
 * Usamos Lora para el cuerpo del texto (Serif) y Inter para la interfaz (Sans).
 */
val provider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage = "com.google.android.gms",
    certificates = R.array.com_google_android_gms_fonts_certs
)

val LoraFont = FontFamily(
    Font(googleFont = GoogleFont("Lora"), fontProvider = provider)
)

val InterFont = FontFamily(
    Font(googleFont = GoogleFont("Inter"), fontProvider = provider)
)

enum class ReaderThemeType {
    LIGHT, SEPIA, DARK
}

data class ReaderColors(
    val background: androidx.compose.ui.graphics.Color,
    val text: androidx.compose.ui.graphics.Color,
    val surface: androidx.compose.ui.graphics.Color,
    val onSurface: androidx.compose.ui.graphics.Color,
    val accent: androidx.compose.ui.graphics.Color
)

fun getReaderColors(theme: ReaderThemeType): ReaderColors = when (theme) {
    ReaderThemeType.LIGHT -> ReaderColors(
        background = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
        text = androidx.compose.ui.graphics.Color(0xFF1A1A1A),
        surface = androidx.compose.ui.graphics.Color(0xFFF5F5F5),
        onSurface = androidx.compose.ui.graphics.Color(0xFF202020),
        accent = androidx.compose.ui.graphics.Color(0xFF2196F3)
    )
    ReaderThemeType.SEPIA -> ReaderColors(
        background = androidx.compose.ui.graphics.Color(0xFFF4ECD8),
        text = androidx.compose.ui.graphics.Color(0xFF5B4636),
        surface = androidx.compose.ui.graphics.Color(0xFFE8DFC4),
        onSurface = androidx.compose.ui.graphics.Color(0xFF4E3B2E),
        accent = androidx.compose.ui.graphics.Color(0xFF8D6E63)
    )
    ReaderThemeType.DARK -> ReaderColors(
        background = androidx.compose.ui.graphics.Color(0xFF121212),
        text = androidx.compose.ui.graphics.Color(0xFFE0E0E0),
        surface = androidx.compose.ui.graphics.Color(0xFF1E1E1E),
        onSurface = androidx.compose.ui.graphics.Color(0xFFB0B0B0),
        accent = androidx.compose.ui.graphics.Color(0xFFBB86FC)
    )
}
