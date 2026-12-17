package dev.cpsaul.noticias.digest

import android.content.Context
import dev.cpsaul.noticias.R

/** El informe semanal en frases cortas, en el idioma de la app (notificación y Ajustes). */
object WeeklyReportText {
    fun lines(context: Context, r: WeeklyReport): List<String> {
        if (r.isEmpty) return listOf(context.getString(R.string.resumen_weekly_empty))
        val res = context.resources
        fun list(items: List<Pair<String, Int>>) =
            items.joinToString(", ") { (name, n) -> context.getString(R.string.resumen_item_count, name, n) }
        return buildList {
            add(res.getQuantityString(R.plurals.resumen_read, r.articlesRead, r.articlesRead, r.articlesReadPreviousWeek))
            if (r.topCategories.isNotEmpty()) add(context.getString(R.string.resumen_top_categories, list(r.topCategories)))
            if (r.topSources.isNotEmpty()) add(context.getString(R.string.resumen_top_sources, list(r.topSources)))
            add(context.getString(R.string.resumen_active_days, r.activeDays))
            if (r.cardReviews + r.practiceExercises + r.newWords > 0) {
                add(context.getString(R.string.resumen_learning, r.cardReviews, r.practiceExercises, r.newWords))
            }
            if (r.reviewStreakDays > 0) {
                add(res.getQuantityString(R.plurals.resumen_streak, r.reviewStreakDays, r.reviewStreakDays))
            }
            if (r.learningMinutes + r.listeningMinutes > 0) {
                add(context.getString(R.string.resumen_minutes, r.learningMinutes, r.listeningMinutes))
            }
        }
    }
}
