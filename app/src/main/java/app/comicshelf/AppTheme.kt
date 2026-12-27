package app.comicshelf

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Tema da app. O leitor é sempre escuro; isto muda a biblioteca, os menus e as definições. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)

    var mode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(prefs.getString("theme", ThemeMode.SYSTEM.name)!!) }.getOrDefault(ThemeMode.SYSTEM)
        set(value) { prefs.edit().putString("theme", value.name).apply() }
}

private val Light = lightColorScheme(
    primary = Color(0xFF1B1A19),
    onPrimary = Color.White,
    secondary = Color(0xFFD9452B),
    background = Color(0xFFECE8E1),
    onBackground = Color(0xFF1B1A19),
    surface = Color(0xFFF4F1EC),
    onSurface = Color(0xFF1B1A19),
    surfaceVariant = Color(0xFFD5D0C7),
    onSurfaceVariant = Color(0xFF5A5650),
    surfaceContainer = Color(0xFFF4F1EC),
)

// Escuro quente (não preto puro), a combinar com a barra preta e o fundo do leitor.
private val Dark = darkColorScheme(
    primary = Color(0xFFECE8E1),
    onPrimary = Color(0xFF1B1A19),
    secondary = Color(0xFFE8664D),
    background = Color(0xFF1E1D1B),
    onBackground = Color(0xFFE9E5DE),
    surface = Color(0xFF2A2826),
    onSurface = Color(0xFFE9E5DE),
    surfaceVariant = Color(0xFF3A3734),
    onSurfaceVariant = Color(0xFFB3ADA4),
    surfaceContainer = Color(0xFF2A2826),
)

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(colorScheme = if (dark) Dark else Light) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}
