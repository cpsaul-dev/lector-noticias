package dev.cpsaul.noticias.ui.components

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Atajos con teclado físico (1.39.0). Un campo de texto con el foco se queda antes con la tecla. */
enum class AppShortcut { TAB_PORTADA, TAB_ARTICLES, TAB_LEARN, FIND, NEXT_ARTICLE, PREVIOUS_ARTICLE, PAGE_DOWN, PAGE_UP, BACK }

/** El atajo de una tecla, o null si no es ninguno. */
fun appShortcutFor(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean = false, meta: Boolean = false): AppShortcut? = when {
    alt || meta -> null
    ctrl -> when (keyCode) {
        KeyEvent.KEYCODE_1 -> AppShortcut.TAB_PORTADA
        KeyEvent.KEYCODE_2 -> AppShortcut.TAB_ARTICLES
        KeyEvent.KEYCODE_3 -> AppShortcut.TAB_LEARN
        KeyEvent.KEYCODE_F -> AppShortcut.FIND
        else -> null
    }
    else -> when (keyCode) {
        KeyEvent.KEYCODE_J -> AppShortcut.NEXT_ARTICLE
        KeyEvent.KEYCODE_K -> AppShortcut.PREVIOUS_ARTICLE
        KeyEvent.KEYCODE_PAGE_DOWN -> AppShortcut.PAGE_DOWN
        KeyEvent.KEYCODE_PAGE_UP -> AppShortcut.PAGE_UP
        KeyEvent.KEYCODE_SPACE -> if (shift) AppShortcut.PAGE_UP else AppShortcut.PAGE_DOWN
        KeyEvent.KEYCODE_ESCAPE -> AppShortcut.BACK
        else -> null
    }
}

val LocalAppShortcuts = staticCompositionLocalOf<Flow<AppShortcut>> { emptyFlow() }

/** Atiende los atajos mientras [enabled]. */
@Composable
fun AppShortcutEffect(enabled: Boolean = true, onShortcut: suspend (AppShortcut) -> Unit) {
    val shortcuts = LocalAppShortcuts.current
    val current by rememberUpdatedState(onShortcut)
    LaunchedEffect(shortcuts, enabled) {
        if (enabled) shortcuts.collect { current(it) }
    }
}
