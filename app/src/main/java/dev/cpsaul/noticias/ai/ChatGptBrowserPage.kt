package dev.cpsaul.noticias.ai

/** Cómo va el inicio de sesión cuando hay que contestar al navegador (2.7.3). */
enum class ChatGptSignInStep { DONE, FAILED, STILL_WORKING }

/** Lo que dice la página: [points] es lo que se puede hacer con la IA (vacío si no hay nada que contar). */
data class ChatGptBrowserText(
    val language: String,
    val title: String,
    val body: String,
    val points: List<Pair<String, String>>,
    val back: String
)

/**
 * La página de D'Voile que se queda en el navegador al volver de OpenAI (2.7.3). Sin saltos automáticos: el
 * navegador no abre una app sin que se toque algo, y la de antes se quedaba en «Volviendo a la aplicación…».
 * El botón es un `intent:` con el paquete: solo puede abrir esta app.
 */
object ChatGptBrowserPage {

    fun backLink(packageName: String): String =
        "intent://oauth-done#Intent;scheme=pulse;package=$packageName;end"

    fun html(text: ChatGptBrowserText, backLink: String): String {
        val points = if (text.points.isEmpty()) "" else text.points.joinToString("", "<ul>", "</ul>") { (name, detail) ->
            "<li><b>${escape(name)}</b><span>${escape(detail)}</span></li>"
        }
        return """
            <!DOCTYPE html>
            <html lang="${escape(text.language)}"><head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta name="color-scheme" content="light dark">
            <title>D&#39;Voile</title>
            <style>$STYLE</style>
            </head><body><main>
            $LOGO
            <h1>${escape(text.title)}</h1>
            <p>${escape(text.body)}</p>
            $points
            <a href="${escape(backLink)}">${escape(text.back)}</a>
            </main></body></html>
        """.trimIndent()
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    /** El icono de la app (ic_launcher_foreground), sin el margen que recorta Android. */
    private const val LOGO =
        "<svg viewBox=\"24 24 60 60\" width=\"56\" height=\"56\" aria-hidden=\"true\">" +
            "<rect x=\"24\" y=\"24\" width=\"60\" height=\"60\" rx=\"15\" fill=\"#2E5A78\"/>" +
            "<rect x=\"36\" y=\"38\" width=\"24\" height=\"7\" rx=\"1.5\" fill=\"#D98A68\"/>" +
            "<rect x=\"36\" y=\"51\" width=\"36\" height=\"7\" rx=\"1.5\" fill=\"#F7F6F2\"/>" +
            "<rect x=\"36\" y=\"64\" width=\"28\" height=\"7\" rx=\"1.5\" fill=\"#F7F6F2\"/></svg>"

    /** Colores de PulsoTheme, claro y oscuro. */
    private const val STYLE =
        ":root{--bg:#F7F6F2;--fg:#1C1E21;--soft:#565C64;--line:#DAD5CB;--btn:#2E5A78;--on:#fff}" +
            "@media(prefers-color-scheme:dark){:root{--bg:#141619;--fg:#ECEAE4;--soft:#A6A9AE;--line:#2F343C;--btn:#8AB4D0;--on:#0E293A}}" +
            "*{box-sizing:border-box;margin:0}" +
            "body{min-height:100vh;min-height:100dvh;display:flex;align-items:center;justify-content:center;padding:32px 24px;" +
            "background:var(--bg);color:var(--fg);font:300 16px/1.5 system-ui,sans-serif;text-align:center}" +
            "main{width:100%;max-width:340px}" +
            "h1{font-size:26px;line-height:1.25;font-weight:300;margin:24px 0 8px}" +
            "p{color:var(--soft)}" +
            "ul{list-style:none;padding:0;margin:28px 0 0}" +
            "li{padding:12px 0;border-top:1px solid var(--line)}" +
            "li b{display:block;font-weight:500}li span{color:var(--soft);font-size:14px}" +
            "a{display:block;margin-top:28px;padding:14px 24px;border-radius:28px;background:var(--btn);color:var(--on);" +
            "font-weight:500;text-decoration:none}"
}
