
package dev.sam.asteroidsparts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
fun AsteroidsPartsTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val colors = if (isSystemInDarkTheme()) {
        dynamicDarkColorScheme(context)
    } else {
        dynamicLightColorScheme(context)
    }

    MaterialExpressiveTheme(
        colorScheme = colors,
        typography = SettingsTypography
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.settingsPageBackground,
            contentColor = colors.onSurface,
            content = content
        )
    }
}
