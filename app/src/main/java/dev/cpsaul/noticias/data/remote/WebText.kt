package dev.cpsaul.noticias.data.remote

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Pasa a texto los bytes de una página o un feed con la codificación en que los mandó el medio
 * (2.12.1). Antes se leía todo como UTF-8 y en los medios que usan otra, como El Mundo
 * (ISO-8859-15), cada tilde y cada eñe salía como «�».
 */
object WebText {
    /** Lo que sale en lugar de un byte que no se entiende. */
    const val BROKEN = '\uFFFD'

    /** Aquí dentro tiene que declarar la página su codificación (el estándar pide los primeros 1024 bytes). */
    private const val HEAD_BYTES = 4_096

    private val xmlEncoding = Regex("""<\?xml[^>]*?encoding\s*=\s*["']([\w.:-]+)""", RegexOption.IGNORE_CASE)
    private val metaCharset = Regex("""<meta[^>]*?charset\s*=\s*["']?\s*([\w.:-]+)""", RegexOption.IGNORE_CASE)
    private val windows1252: Charset = Charset.forName("windows-1252")

    /**
     * [headerCharset]: la codificación de la cabecera `Content-Type`, si la trae. Si los bytes son
     * UTF-8 válido, se leen así diga lo que diga la página: un texto con tildes en otra codificación
     * casi nunca lo es, y hay medios que la declaran mal.
     */
    fun decode(bytes: ByteArray, headerCharset: Charset? = null): String {
        if (headerCharset != null && isWide(headerCharset)) return bytes.toString(headerCharset)
        strictUtf8(bytes)?.let { return it.removePrefix("\uFEFF") }
        val declared = headerCharset ?: declaredCharset(bytes)
        if (declared != null && declared != Charsets.UTF_8) return bytes.toString(asBrowsersDo(declared))
        // Dice ser UTF-8 (o no dice nada) y no lo es del todo: unos bytes sueltos mal no cambian la
        // página entera; si falla la mayoría de las letras especiales, es la codificación occidental.
        val utf8 = bytes.toString(Charsets.UTF_8)
        val broken = utf8.count { it == BROKEN }
        val good = utf8.count { it.code > 127 && it != BROKEN }
        return if (broken > good) bytes.toString(windows1252) else utf8
    }

    fun isBroken(text: String): Boolean = BROKEN in text

    /** Null si no es UTF-8 válido. Un carácter a medias al final (página recortada por tamaño) no cuenta. */
    private fun strictUtf8(bytes: ByteArray): String? {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val out = CharBuffer.allocate(bytes.size + 1)
        if (decoder.decode(ByteBuffer.wrap(bytes), out, false).isError) return null
        out.flip()
        return out.toString()
    }

    private fun declaredCharset(bytes: ByteArray): Charset? {
        val head = String(bytes, 0, minOf(bytes.size, HEAD_BYTES), Charsets.ISO_8859_1)
        val name = (xmlEncoding.find(head) ?: metaCharset.find(head))?.groupValues?.get(1) ?: return null
        // Si se ha podido leer la etiqueta, la página no está en UTF-16 aunque lo diga.
        return runCatching { Charset.forName(name) }.getOrNull()?.takeUnless(::isWide)
    }

    /** Como los navegadores: lo que se declara ISO-8859-1 suele traer comillas y rayas de Windows-1252. */
    private fun asBrowsersDo(charset: Charset): Charset =
        if (charset == Charsets.ISO_8859_1 || charset == Charsets.US_ASCII) windows1252 else charset

    private fun isWide(charset: Charset): Boolean =
        charset.name().startsWith("UTF-16", ignoreCase = true) || charset.name().startsWith("UTF-32", ignoreCase = true)
}

/** Lee como mucho [maxBytes] del cuerpo y los pasa a texto con su codificación. */
internal fun okhttp3.ResponseBody.readWebText(maxBytes: Long): String {
    val source = source()
    source.request(maxBytes)
    val bytes = source.buffer.readByteArray(minOf(source.buffer.size, maxBytes))
    return WebText.decode(bytes, contentType()?.charset())
}
