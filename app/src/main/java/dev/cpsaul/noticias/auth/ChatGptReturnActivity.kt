package dev.cpsaul.noticias.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.cpsaul.noticias.MainActivity
import dev.cpsaul.noticias.R
import dev.cpsaul.noticias.ai.ChatGptBrowserPage
import dev.cpsaul.noticias.ai.ChatGptBrowserText
import dev.cpsaul.noticias.ai.ChatGptSignInStep

/**
 * La vuelta del navegador (`pulse://oauth-done`) tras iniciar sesión en ChatGPT (2.7.1). Sin pantalla: cierra la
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

/** La página del navegador en el idioma de la app; lo que se puede hacer con la IA, solo si ya se ha entrado. */
internal fun chatGptBrowserPage(context: Context, step: ChatGptSignInStep): String {
    val (title, body) = when (step) {
        ChatGptSignInStep.DONE -> R.string.chatgpt_page_done_title to R.string.chatgpt_page_done_body
        ChatGptSignInStep.FAILED -> R.string.chatgpt_page_failed_title to R.string.chatgpt_page_failed_body
        ChatGptSignInStep.STILL_WORKING -> R.string.chatgpt_page_working_title to R.string.chatgpt_page_working_body
    }
    val points = if (step != ChatGptSignInStep.DONE) emptyList() else listOf(
        R.string.chatgpt_page_summary to R.string.chatgpt_page_summary_sub,
        R.string.chatgpt_page_translate to R.string.chatgpt_page_translate_sub,
        R.string.chatgpt_page_ask to R.string.chatgpt_page_ask_sub,
        R.string.chatgpt_page_contrast to R.string.chatgpt_page_contrast_sub,
        R.string.chatgpt_page_learn to R.string.chatgpt_page_learn_sub
    )
    return ChatGptBrowserPage.html(
        ChatGptBrowserText(
            language = context.resources.configuration.locales[0].language,
            title = context.getString(title),
            body = context.getString(body),
            points = points.map { (name, detail) -> context.getString(name) to context.getString(detail) },
            back = context.getString(R.string.chatgpt_page_back)
        ),
        ChatGptBrowserPage.backLink(context.packageName)
    )
}
