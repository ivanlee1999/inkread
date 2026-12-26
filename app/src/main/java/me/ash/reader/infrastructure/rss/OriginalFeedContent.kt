package me.ash.reader.infrastructure.rss

import com.rometools.rome.feed.synd.SyndEntry
import com.rometools.rome.feed.synd.SyndFeed
import java.io.IOException
import java.net.URLDecoder
import java.util.UUID
import org.jsoup.Jsoup

private val imageAttributes = listOf("src", "srcset", "data-src", "data-srcset", "data-lazy-src", "data-lazy-srcset", "data-original")

// Some Atom publishers emit an empty content element alongside a useful summary.
// Inspect a copy only. The chosen source keeps its original markup and signed links.
internal fun String?.usableFeedPart(): String? {
    val raw = this?.takeUnless { it.isBlank() } ?: return null
    if (raw.length > 64 * 1024 || '<' !in raw && '&' !in raw && '\u200b' !in raw) return raw
    val body = Jsoup.parseBodyFragment(raw).body()
    body.select("script,style,noscript,template,[hidden],[aria-hidden=true]").remove()
    return raw.takeIf {
        body.text().any { !it.isWhitespace() && it != '\u200b' && it != '\ufeff' } ||
            body.selectFirst("video,audio,iframe,svg") != null ||
            body.select("img,picture source").any { image ->
                imageAttributes.any { attribute ->
                    val value = image.attr(attribute).trim()
                    value.isNotEmpty() && !value.equals("null", ignoreCase = true)
                }
            }
    }
}

internal fun SyndEntry.feedBody(): String? {
    val parts = contents.orEmpty().mapNotNull { it?.value.usableFeedPart() }.distinct()
    return if (parts.isEmpty()) description?.value.usableFeedPart() else parts.joinToString("\n")
}

/** Exact source links only: never substitute a newer entry, summary, or fuzzy title match. */
internal fun originalFeedBody(feed: SyndFeed, sourceUrl: String): String {
    val entry = feed.entries.filter { it.link == sourceUrl }.singleOrNull()
        ?: throw IOException("Original feed content is unavailable for this article")
    val html = entry.feedBody()
    if (html.isNullOrBlank()) throw IOException("Original feed content is unavailable for this article")
    boundedFeedBodyBytes(html)
    return html
}

/** Conservative automatic-fetch consent guard; explicit Original selection may read this feed. */
internal fun isPrivateOriginalFeedUrl(value: String): Boolean {
    val url = publicArticleUrl(value) ?: return true
    if (url.fragment != null) return true
    if (url.queryParameterNames.any { name ->
            name.lowercase() !in setOf("feed", "format", "type", "output") ||
                url.queryParameterValues(name).any { it?.lowercase() !in setOf("rss", "rss2", "atom", "xml") }
        }) return true
    var path = url.encodedPath
    repeat(2) {
        path = runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrElse { return true }
    }
    if (path.any { it == '%' || it == ';' || it == '=' }) return true
    return path.split('/').filter { it.isNotEmpty() }.any { segment ->
        segment.substringBefore('.').lowercase() in setOf("private", "token", "secret", "auth", "access-token", "access_token", "api-key", "api_key", "key", "personal", "subscriber", "password") ||
            runCatching { UUID.fromString(segment) }.isSuccess ||
            segment.length >= 24 && segment.all { it.isLetterOrDigit() || it in "-._=" } &&
                (segment.any(Char::isDigit) && segment.any(Char::isLowerCase) && segment.any(Char::isUpperCase) ||
                    segment.length >= 32 && segment.any(Char::isDigit) && !segment.contains('-') ||
                    segment.count { it == '.' } == 2)
    }
}
