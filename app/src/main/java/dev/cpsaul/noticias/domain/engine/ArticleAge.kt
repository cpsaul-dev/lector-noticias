package dev.cpsaul.noticias.domain.engine

/** Antigüedad de una noticia, como se dice junto al medio: ahora, 20 min, 3 h, 2 d; después, la fecha (1.40.0). */
sealed interface ArticleAge {
    data object Unknown : ArticleAge
    data object Now : ArticleAge
    data class Minutes(val value: Int) : ArticleAge
    data class Hours(val value: Int) : ArticleAge
    data class Days(val value: Int) : ArticleAge
    data object Older : ArticleAge

    companion object {
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val DAY = 24 * HOUR

        fun of(publishedAt: Long, nowMs: Long): ArticleAge {
            if (publishedAt <= 0L) return Unknown
            val age = nowMs - publishedAt
            return when {
                age < MINUTE -> Now
                age < HOUR -> Minutes((age / MINUTE).toInt())
                age < DAY -> Hours((age / HOUR).toInt())
                age < 7 * DAY -> Days((age / DAY).toInt())
                else -> Older
            }
        }
    }
}
