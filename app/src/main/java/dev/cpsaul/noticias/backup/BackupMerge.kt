package dev.cpsaul.noticias.backup

/**
 * Junta dos copias de Pulse (1.15.0). Sin servidor: el archivo de sincronización vive en la nube que
 * ya tenga el usuario (Google Drive, Nextcloud…) y cada móvil lo lee, lo junta con lo suyo y lo vuelve
 * a escribir.
 *
 * Se junta a tres bandas con la «base», la última copia que este móvil dejó en el archivo:
 * - lo que cambió aquí desde la base gana; lo que no cambió aquí toma lo del archivo;
 * - si cambió en los dos sitios, gana lo más reciente (palabras y tarjetas tienen fecha) o, si no
 *   hay fecha, lo de este móvil;
 * - lo que se borró en un sitio y no se tocó en el otro se borra; si en el otro se cambió, se queda.
 *
 * Sin base (restaurar una copia a mano), nada se borra: solo se añade y se actualiza lo más reciente.
 */
object BackupMerge {

    fun merge(base: BackupDoc?, local: BackupDoc, remote: BackupDoc, now: Long = System.currentTimeMillis()): BackupDoc {
        val feeds = threeWay(
            base?.feeds?.associateBy { it.id },
            local.feeds.associateBy { it.id },
            remote.feeds.associateBy { it.id }
        ) { l, _ -> l }

        val bookmarks = threeWay(
            base?.bookmarks?.associateBy { it.id },
            local.bookmarks.associateBy { it.id },
            remote.bookmarks.associateBy { it.id }
        ) { l, _ -> l }

        // Cada móvil da su propio id a la misma palabra: se compara sin id y luego se le devuelve.
        fun noId(list: List<BackupVocab>?) = list?.associate { it.key to it.copy(id = "") }
        val vocabulary = threeWay(noId(base?.vocabulary), noId(local.vocabulary)!!, noId(remote.vocabulary)!!) { l, r ->
            if (r.updatedAt > l.updatedAt) r else l
        }
        // El id: el de este móvil si ya la tenía (sus tarjetas y repasos lo usan); si no, el del archivo.
        val ids = HashMap<String, String>().apply {
            base?.vocabulary?.forEach { put(it.key, it.id) }
            remote.vocabulary.forEach { put(it.key, it.id) }
            local.vocabulary.forEach { put(it.key, it.id) }
        }
        val mergedVocab = vocabulary.values.map { v -> v.copy(id = ids[v.key] ?: v.key) }
        val vocabKeys = mergedVocab.map { it.key }.toSet()

        val cards = threeWay(
            base?.cards?.associateBy { it.vocabKey },
            local.cards.associateBy { it.vocabKey },
            remote.cards.associateBy { it.vocabKey }
        ) { l, r -> if (r.lastReviewMillis > l.lastReviewMillis) r else l }
            .values.filter { it.vocabKey in vocabKeys }

        // Repasos, frases y sesiones solo se añaden; los de una palabra borrada se van con ella.
        val events = union(local.events, remote.events) { it.id }.filter { it.vocabKey in vocabKeys }
        val contexts = union(local.contexts, remote.contexts) { it.id }.filter { it.vocabKey in vocabKeys }
        val sessions = union(local.sessions, remote.sessions) { it.id }

        val profiles = threeWay(
            base?.profiles?.associateBy { it.targetLang },
            local.profiles.associateBy { it.targetLang },
            remote.profiles.associateBy { it.targetLang }
        ) { l, r -> if (r.updatedAt > l.updatedAt) r else l }

        // Cada ajuste por separado: cambiar el tema en un móvil no pisa el nivel elegido en el otro.
        // Sin base (restaurar una copia o un móvil que se une), mandan los ajustes de la copia.
        val settings = threeWay(base?.settings, local.settings, remote.settings) { l, r -> if (base == null) r else l }

        return BackupDoc(
            exportedAt = now,
            feeds = feeds.values.sortedBy { it.id },
            bookmarks = bookmarks.values.sortedByDescending { it.publishedAt },
            vocabulary = mergedVocab.sortedBy { it.key },
            cards = cards.sortedBy { it.vocabKey },
            events = events.sortedBy { it.reviewedAtMillis },
            contexts = contexts.sortedBy { it.createdAt },
            sessions = sessions.sortedBy { it.startedAtMillis },
            profiles = profiles.values.sortedBy { it.targetLang },
            settings = settings
        )
    }

    /**
     * Junta a tres bandas por clave. [conflict] decide cuando la clave cambió aquí y allí
     * (recibe primero lo de este móvil). Sin [base] no se borra nada.
     */
    internal fun <K, V> threeWay(
        base: Map<K, V>?,
        local: Map<K, V>,
        remote: Map<K, V>,
        conflict: (local: V, remote: V) -> V
    ): Map<K, V> {
        val result = LinkedHashMap<K, V>()
        val keys = LinkedHashSet<K>().apply {
            addAll(local.keys)
            addAll(remote.keys)
        }
        for (key in keys) {
            val b = base?.get(key)
            val l = local[key]
            val r = remote[key]
            val value: V? = when {
                l != null && r != null -> when {
                    l == r -> l
                    b != null && l == b -> r
                    b != null && r == b -> l
                    else -> conflict(l, r)
                }
                l != null -> when {
                    // Estaba en el archivo y otro móvil lo quitó: si aquí no se tocó, se quita.
                    base != null && b != null && l == b -> null
                    else -> l
                }
                r != null -> when {
                    // Estaba aquí y lo quitaste: si en el archivo no cambió, sigue quitado.
                    base != null && b != null && r == b -> null
                    else -> r
                }
                else -> null
            }
            if (value != null) result[key] = value
        }
        return result
    }

    private fun <T> union(a: List<T>, b: List<T>, id: (T) -> String): List<T> {
        val seen = LinkedHashMap<String, T>()
        a.forEach { seen.putIfAbsent(id(it), it) }
        b.forEach { seen.putIfAbsent(id(it), it) }
        return seen.values.toList()
    }
}

/** Qué cambió al aplicar una copia: para decírselo al usuario en una línea. */
data class BackupChanges(
    val feedsAdded: Int = 0,
    val feedsRemoved: Int = 0,
    val bookmarksAdded: Int = 0,
    val bookmarksRemoved: Int = 0,
    val wordsAdded: Int = 0,
    val wordsRemoved: Int = 0,
    val reviewsAdded: Int = 0,
    val settingsChanged: Int = 0
) {
    val isEmpty: Boolean
        get() = feedsAdded + feedsRemoved + bookmarksAdded + bookmarksRemoved + wordsAdded + wordsRemoved +
            reviewsAdded + settingsChanged == 0

    companion object {
        fun between(before: BackupDoc, after: BackupDoc): BackupChanges {
            val feedsBefore = before.feeds.map { it.id }.toSet()
            val feedsAfter = after.feeds.map { it.id }.toSet()
            val bmBefore = before.bookmarks.map { it.id }.toSet()
            val bmAfter = after.bookmarks.map { it.id }.toSet()
            val wBefore = before.vocabulary.map { it.key }.toSet()
            val wAfter = after.vocabulary.map { it.key }.toSet()
            val evBefore = before.events.map { it.id }.toSet()
            return BackupChanges(
                feedsAdded = (feedsAfter - feedsBefore).size,
                feedsRemoved = (feedsBefore - feedsAfter).size,
                bookmarksAdded = (bmAfter - bmBefore).size,
                bookmarksRemoved = (bmBefore - bmAfter).size,
                wordsAdded = (wAfter - wBefore).size,
                wordsRemoved = (wBefore - wAfter).size,
                reviewsAdded = after.events.count { it.id !in evBefore },
                settingsChanged = after.settings.count { (k, v) -> before.settings[k] != v }
            )
        }
    }
}
