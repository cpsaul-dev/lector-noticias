package dev.cpsaul.noticias.robolectric

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.cpsaul.noticias.data.local.ThemeMode
import dev.cpsaul.noticias.ui.theme.PulsoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** TEMPORAL: qué parte de un AlertDialog no deja quieto a Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "es-w411dp-h891dp-xxhdpi")
class DialogIdleProbeRobolectricTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(body: @Composable () -> Unit) {
        compose.setContent {
            PulsoTheme(themeMode = ThemeMode.LIGHT) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Prueba") },
                    text = body,
                    confirmButton = { TextButton(onClick = {}) { Text("OK") } }
                )
            }
        }
        compose.onNodeWithText("Prueba").assertExists()
    }

    @Test fun a_soloTexto() = show { Text("hola") }
    @Test fun b_campoDeTexto() = show { OutlinedTextField(value = "x", onValueChange = {}) }
    @OptIn(ExperimentalLayoutApi::class)
    @Test fun c_chips() = show { FlowRow { FilterChip(selected = true, onClick = {}, label = { Text("A") }) } }
    @Test fun d_scroll() = show { Column(Modifier.verticalScroll(rememberScrollState())) { Text("hola") } }
}
