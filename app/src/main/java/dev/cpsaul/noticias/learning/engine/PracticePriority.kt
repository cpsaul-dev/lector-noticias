package dev.cpsaul.noticias.learning.engine

import kotlin.random.Random

/**
 * Orden de las palabras para el dictado: primero las que más lo necesitan.
 * 1. Ya empezadas y que tocan hoy (el dictado las cuenta como repaso).
 * 2. Las que más has fallado (más lapsos primero).
 * 3. El resto de las que estás aprendiendo.
 * 4. Al final, las consolidadas y las marcadas «Ya la conozco».
 * Dentro de cada grupo se barajan, para que el dictado no sea siempre igual.
 */
object PracticePriority {

    data class Item(
        val id: String,
        val known: Boolean,
        val started: Boolean,
        val due: Boolean,
        val lapses: Int
    )

    fun order(items: List<Item>, random: Random): List<String> {
        val shuffled = items.shuffled(random)
        return shuffled
            .sortedWith(compareBy<Item> { tier(it) }.thenByDescending { if (tier(it) == TIER_LAPSES) it.lapses else 0 })
            .map { it.id }
    }

    private fun tier(item: Item): Int = when {
        item.known -> TIER_KNOWN
        item.started && item.due -> TIER_DUE
        item.lapses > 0 -> TIER_LAPSES
        else -> TIER_LEARNING
    }

    private const val TIER_DUE = 0
    private const val TIER_LAPSES = 1
    private const val TIER_LEARNING = 2
    private const val TIER_KNOWN = 3
}
