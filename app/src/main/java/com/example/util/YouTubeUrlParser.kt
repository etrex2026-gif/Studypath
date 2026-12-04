package com.example.util

import java.net.URI

/**
 * Validates YouTube URLs strictly and extracts the 11-character video ID.
 * Rejects non-HTTPS URLs, unknown hosts, and arbitrary embedded websites.
 */
object YouTubeUrlParser {
    private val ALLOWED_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "youtube-nocookie.com",
        "www.youtube-nocookie.com",
        "youtu.be",
    )

    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun extractVideoId(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }

        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ALLOWED_HOSTS) return null

        val pathSegments = (uri.path ?: "")
            .split('/')
            .filter { it.isNotBlank() }

        val candidateId = when {
            host == "youtu.be" -> pathSegments.firstOrNull()
            pathSegments.firstOrNull() == "watch" -> parseQueryParam(uri.rawQuery, "v")
            pathSegments.size >= 2 && pathSegments[0] in setOf("embed", "shorts", "live") -> pathSegments[1]
            else -> parseQueryParam(uri.rawQuery, "v")
        } ?: return null

        return candidateId.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun isValidYouTubeUrl(rawUrl: String?): Boolean = extractVideoId(rawUrl) != null

    fun buildEmbedUrl(videoId: String): String {
        require(VIDEO_ID_REGEX.matches(videoId)) { "Invalid YouTube video ID" }
        return "https://www.youtube.com/embed/$videoId?enablejsapi=1&rel=0&modestbranding=1&playsinline=1"
    }

    fun isTrustedNavigationHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val lower = host.lowercase()
        return lower in ALLOWED_HOSTS ||
            lower.endsWith(".youtube.com") ||
            lower.endsWith(".youtube-nocookie.com") ||
            lower.endsWith(".ytimg.com") ||
            lower.endsWith(".googlevideo.com") ||
            lower == "google.com" ||
            lower.endsWith(".google.com")
    }

    private fun parseQueryParam(rawQuery: String?, key: String): String? {
        if (rawQuery.isNullOrBlank()) return null
        return rawQuery.split('&')
            .mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null
                else part.substring(0, idx) to part.substring(idx + 1)
            }
            .firstOrNull { it.first == key }
            ?.second
    }
}
