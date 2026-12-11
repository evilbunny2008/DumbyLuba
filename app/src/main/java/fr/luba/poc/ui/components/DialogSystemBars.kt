package fr.luba.poc.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import fr.luba.poc.ui.theme.MammotionColors

/**
 * Status and navigation bar icons of a dialog window follow the app's theme, like the activity's
 * ([fr.luba.poc.MainActivity]): dark icons over a light page, light icons over a dark one. A dialog has its own window,
 * whose bars took the theme's light icons, so in the light theme a full-screen page (sync, map corrections, task
 * detail...) showed white icons on its white background: the bars looked blank white (2026-12-11, user). Called first
 * in each dialog's content.
 */
@Composable
fun DialogSystemBars() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    val light = MammotionColors.Background.luminance() > 0.5f
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
