package dev.cpsaul.noticias.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.cpsaul.noticias.MainActivity

/**
 * La vuelta del navegador (`pulse://oauth-done`) tras iniciar sesión en ChatGPT (2.6.1). Sin pantalla: cierra la
 * pestaña del navegador y trae la D'Voile que ya estaba abierta, la que espera la respuesta. Con el enlace en
 * `MainActivity` (`singleTop`), y la pestaña encima, Android podía abrir una segunda copia de la app.
 */
class ChatGptReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(backToApp(this))
        finish()
    }

    companion object {
        fun backToApp(context: Context): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
