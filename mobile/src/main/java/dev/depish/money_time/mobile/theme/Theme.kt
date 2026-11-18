package dev.depish.money_time.mobile.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Expense and income need a stable pair of colours that survives dynamic theming: the scheme's own
 * roles shift with the wallpaper, and "spent" must never come out green. Red stays the scheme's
 * error colour, income gets its own token.
 */
@Immutable
data class MoneyColors(
    val expense: Color,
    val income: Color,
    val incomeContainer: Color,
)

private val LightMoneyColors = MoneyColors(
    expense = Color(0xFFB3261E),
    income = Color(0xFF1B6B3A),
    incomeContainer = Color(0xFFB8F2C9),
)

private val DarkMoneyColors = MoneyColors(
    expense = Color(0xFFF2B8B5),
    income = Color(0xFF7FDB9E),
    incomeContainer = Color(0xFF14512B),
)

private val LocalMoneyColors = staticCompositionLocalOf { LightMoneyColors }

val MaterialTheme.moneyColors: MoneyColors
    @Composable
    @ReadOnlyComposable
    get() = LocalMoneyColors.current

private val LightScheme = lightColorScheme()
private val DarkScheme = darkColorScheme()

@Composable
fun MoneyTimeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkScheme
        else -> LightScheme
    }

    CompositionLocalProvider(
        LocalMoneyColors provides if (darkTheme) DarkMoneyColors else LightMoneyColors,
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
