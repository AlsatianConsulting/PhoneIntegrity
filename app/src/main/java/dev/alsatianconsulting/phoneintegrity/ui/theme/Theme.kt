package dev.alsatianconsulting.phoneintegrity.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val IntegrityOrange = Color(0xFFE87722)
private val Black = Color(0xFF000000)
private val Panel = Color(0xFF101010)
private val TextPrimary = Color(0xFFF4F4F4)

private val Scheme: ColorScheme = darkColorScheme(
    primary = IntegrityOrange,
    onPrimary = Color.Black,
    background = Black,
    onBackground = TextPrimary,
    surface = Panel,
    onSurface = TextPrimary,
    secondary = Color(0xFF5CC8FF),
    onSecondary = Color.Black,
    error = Color(0xFFFF6B6B)
)

@Composable
fun PhoneIntegrityTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_VARIABLE")
    val ignored = isSystemInDarkTheme()
    MaterialTheme(colorScheme = Scheme, typography = androidx.compose.material3.Typography(), content = content)
}
