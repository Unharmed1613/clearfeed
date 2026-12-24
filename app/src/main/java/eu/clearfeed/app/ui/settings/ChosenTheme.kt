package eu.clearfeed.app.ui.settings

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.clearfeed.app.data.ThemeChoice
import eu.clearfeed.app.ui.theme.ClearfeedTheme
import eu.clearfeed.app.ui.theme.schemeColors

/** The colour scheme, light or dark, as the user chose, down to clock and battery. Shows nothing until the choice is known, so that nothing changes colour. */
@Composable
fun ChosenTheme(settings: SettingsViewModel, content: @Composable () -> Unit) {
    val values by settings.values.collectAsStateWithLifecycle()
    val chosen = values ?: return
    val dark = when (chosen.theme) {
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
    }
    val activity = LocalActivity.current as? ComponentActivity
    val ground = schemeColors(chosen.scheme, dark).material.surface
    DisposableEffect(activity, dark, ground) {
        activity?.enableEdgeToEdge(SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }, SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark })
        // Shines through while the keyboard moves or the phone turns.
        activity?.window?.setBackgroundDrawable(ground.toArgb().toDrawable())
        onDispose {}
    }
    ClearfeedTheme(dark, chosen.scheme, chosen.font, content)
}

/** Behind the three buttons of older phones, the values Android uses itself. */
private val LIGHT_SCRIM = Color.argb(0xe6, 0xff, 0xff, 0xff)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
