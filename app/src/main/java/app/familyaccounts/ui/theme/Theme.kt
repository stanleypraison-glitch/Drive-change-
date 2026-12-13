package app.familyaccounts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF0B6E5F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFA6F2DF),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4A635C),
    secondaryContainer = Color(0xFFCCE8DF),
    onSecondaryContainer = Color(0xFF06201A),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB0),
    onTertiaryContainer = Color(0xFF2C1600),
    background = Color(0xFFF6FAF8),
    surface = Color(0xFFF6FAF8),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F2),
    surfaceContainer = Color(0xFFEAEFEC),
    surfaceContainerHigh = Color(0xFFE4E9E7),
    error = Color(0xFFBA1A1A),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8AD5C3),
    onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF005144),
    onPrimaryContainer = Color(0xFFA6F2DF),
    secondary = Color(0xFFB1CCC3),
    secondaryContainer = Color(0xFF334B45),
    onSecondaryContainer = Color(0xFFCCE8DF),
    tertiary = Color(0xFFFFB950),
    onTertiary = Color(0xFF482900),
    tertiaryContainer = Color(0xFF694300),
    onTertiaryContainer = Color(0xFFFFDDB0),
    background = Color(0xFF0F1513),
    surface = Color(0xFF0F1513),
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B211F),
    surfaceContainerHigh = Color(0xFF252B29),
)

/** Colours for money: in (income) and out (expense). */
@Immutable
data class MoneyColors(val income: Color, val expense: Color, val neutral: Color)

val LocalMoneyColors = staticCompositionLocalOf {
    MoneyColors(Color(0xFF1B7F3B), Color(0xFFC62828), Color(0xFF5F6B68))
}

@Composable
fun FamilyAccountsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val money = if (dark) {
        MoneyColors(Color(0xFF7FD99A), Color(0xFFFF8A80), Color(0xFFA9B5B1))
    } else {
        MoneyColors(Color(0xFF1B7F3B), Color(0xFFC62828), Color(0xFF5F6B68))
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalMoneyColors provides money) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
