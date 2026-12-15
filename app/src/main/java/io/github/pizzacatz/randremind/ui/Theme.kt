package io.github.pizzacatz.randremind.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.rememberDynamicColorScheme
import io.github.pizzacatz.randremind.data.Settings
import io.github.pizzacatz.randremind.data.ThemeMode

val PALETTE = listOf(
    "Red" to 0xFFE53935, "Pink" to 0xFFD81B60, "Purple" to 0xFF8E24AA, "Deep purple" to 0xFF5E35B1, "Indigo" to 0xFF3949AB, "Blue" to 0xFF1565C0,
    "Light blue" to 0xFF039BE5, "Cyan" to 0xFF00ACC1, "Teal" to 0xFF00897B, "Green" to 0xFF00C853, "Light green" to 0xFF7CB342, "Lime" to 0xFFC0CA33,
    "Yellow" to 0xFFFDD835, "Amber" to 0xFFFFB300, "Orange" to 0xFFFB8C00, "Deep orange" to 0xFFF4511E, "Brown" to 0xFF6D4C41, "Grey" to 0xFF757575, "Blue grey" to 0xFF546E7A,
).map { it.first to it.second.toInt() }

fun colorName(c: Int) = if (c == 0xFF0000FF.toInt()) "Pure blue" else PALETTE.find { it.second == c }?.first ?: "#%06X".format(c and 0xFFFFFF)

/** True black behind everything, so OLED pixels switch off. Cards and dialogs stay just visible above it. */
private fun ColorScheme.oled() = copy(
    background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black, surfaceContainer = Color.Black,
    surfaceContainerLow = Color(0xFF101113), surfaceContainerHigh = Color(0xFF1A1B1E), surfaceContainerHighest = Color(0xFF2A2B2F),
)

@Composable
fun AppTheme(s: Settings, content: @Composable () -> Unit) {
    val dark = when (s.theme) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val scheme = if (s.dynamicColor && Build.VERSION.SDK_INT >= 31) {
        val c = LocalContext.current
        if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
    } else rememberDynamicColorScheme(primary = Color(s.primary), tertiary = Color(s.accent), isDark = dark, isAmoled = false)
    MaterialTheme(colorScheme = if (dark) scheme.oled() else scheme, content = content)
}
