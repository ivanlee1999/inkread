package me.ash.reader.infrastructure.html

import org.jsoup.Jsoup
import net.dankito.readability4j.extended.Readability4JExtended
import net.dankito.readability4j.extended.util.RegExUtilExtended
import net.dankito.readability4j.model.ReadabilityOptions
import net.dankito.readability4j.processor.MetadataParser
import net.dankito.readability4j.processor.Preprocessor
import org.jsoup.nodes.Element

object Readability {

    fun parseToText(htmlContent: String?, uri: String?): String {
        if (htmlContent.isNullOrBlank()) return ""
        return try {
            Readability4JExtended(uri, htmlContent).parse().textContent?.trim()?.takeIf { it.isNotEmpty() }
                ?: visibleSummary(htmlContent)
        } catch (_: Exception) {
            // A short RSS fragment does not need to look like a full web article.
            // Feed URLs and parser exceptions can contain private subscription tokens.
            visibleSummary(htmlContent)
        }
    }

    private fun visibleSummary(html: String): String {
        val body = Jsoup.parseBodyFragment(html.take(128 * 1024)).body()
        body.select("script,style,noscript,template,nav,[hidden],[aria-hidden=true]").remove()
        return body.text().trim()
    }

    fun parseToElement(htmlContent: String?, uri: String?): Element? {
        htmlContent ?: return null
        return Readability4JExtended(uri, htmlContent).parse().articleContent
    }

    private fun Readability4JExtended(uri: String?, html: String): Readability4JExtended {
        val options = ReadabilityOptions()
        val regExUtil = RegExUtilExtended()
        return Readability4JExtended(
            uri = uri ?: "",
            html = html,
            options = options,
            regExUtil = regExUtil,
            preprocessor = Preprocessor(regExUtil),
            metadataParser = MetadataParser(regExUtil),
            articleGrabber = RYArticleGrabberExtended(options, regExUtil),
            postprocessor = ArticleUrlPostprocessor(),
        )
    }
}
