package dev.cpsaul.noticias.domain.engine

import dev.cpsaul.noticias.data.local.AiSourceMode
import dev.cpsaul.noticias.data.local.FeedEntity
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ola 5 — Generador de diagnóstico técnico por lista permitida (allowlist),
 * sin PII, revisable en pantalla y sin subida automática.
 */
object DiagnosticReportBuilder {

    fun buildAllowlistedReport(
        appVersion: String,
        feeds: List<FeedEntity>,
        articleCount: Int,
        aiSourceMode: AiSourceMode,
        aiReady: Boolean,
        cloudGranted: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): String {
        val failingFeeds = JSONArray()
        feeds.filter { it.consecutiveFailures > 0 || it.backoffUntil > nowMs }.forEach { feed ->
            val host = feed.url.toHttpUrlOrNull()?.host ?: "unknown-host"
            failingFeeds.put(
                JSONObject()
                    .put("host", host)
                    .put("consecutive_failures", feed.consecutiveFailures)
                    .put("in_backoff", feed.backoffUntil > nowMs)
            )
        }

        return JSONObject()
            .put("app_version", appVersion)
            .put("feed_count", feeds.size)
            .put("article_count", articleCount)
            .put("ai_source_mode", aiSourceMode.name)
            .put("ai_ready", aiReady)
            .put("cloud_granted", cloudGranted)
            .put("feeds_with_errors", failingFeeds)
            .toString(2)
    }
}
