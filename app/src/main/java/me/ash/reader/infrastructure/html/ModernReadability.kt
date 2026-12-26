package me.ash.reader.infrastructure.html

import java.io.StringReader
import java.nio.charset.StandardCharsets
import java.util.concurrent.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Entities
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined

/**
 * Mozilla Readability 0.6.0 in an isolated, interpreter-only Rhino context.
 *
 * Publisher HTML is only a string passed to JSDOMParser. It is never evaluated and there is no
 * browser, network, Android/Java object bridge, or shared JS global. The return value is NOT
 * sanitized: callers must retain their existing render sanitizer and access-eligibility checks.
 * Run off the main thread and pass coroutineContext.ensureActive through [checkCancelled].
 *
 * Input size bounds the Jsoup parse; traversal and JS execution also have node/depth, instruction,
 * and cooperative elapsed-time limits. The deadline is checked during Reader reads and at JS
 * instruction checkpoints, not a process-level memory limit or a hard real-time guarantee.
 */
class ModernReadability(private val limits: Limits = Limits()) {
    data class Limits(
        val maxInputBytes: Int = 4 * 1024 * 1024,
        val maxNodes: Int = 20_000,
        val maxDepth: Int = 128,
        val maxMillis: Long = 8_000,
        val maxInstructions: Long = 500_000_000,
        val maxOutputChars: Int = 4 * 1024 * 1024,
    ) {
        init {
            require(maxInputBytes > 0 && maxNodes > 0 && maxDepth > 0)
            require(maxMillis > 0 && maxMillis <= 60_000 && maxInstructions > 0)
            require(maxOutputChars > 0)
        }
    }

    data class Article(
        val content: String,
        val title: String?,
        val byline: String?,
        val excerpt: String?,
        val siteName: String?,
        val lang: String?,
        val dir: String?,
        val publishedTime: String?,
        val textContent: String,
        val baseUri: String,
    )

    enum class Failure { INPUT_LIMIT, NODE_LIMIT, DEPTH_LIMIT, TIME_LIMIT, INSTRUCTION_LIMIT, OUTPUT_LIMIT, ENGINE }

    class ExtractionException(val reason: Failure, cause: Throwable? = null) :
        RuntimeException("Article extraction failed: $reason", cause)

    fun extract(html: String, finalUrl: String, checkCancelled: () -> Unit = {}): Article? =
        extract(html, finalUrl, preservedContent = null, checkCancelled = checkCancelled)

    fun extract(html: String, finalUrl: String, preservedContent: String?, checkCancelled: () -> Unit = {}): Article? {
        val budget = Budget(limits, checkCancelled)
        budget.check()
        // UTF-8 byte counting avoids allocating another potentially oversized byte array.
        if (html.length > limits.maxInputBytes || utf8Length(html, budget) > limits.maxInputBytes) {
            throw ExtractionException(Failure.INPUT_LIMIT)
        }
        try {
            val document = Parser.htmlParser().parseInput(CheckedReader(html, budget), finalUrl)
            checkTree(document, budget)
            val baseUri = document.baseUri().ifBlank { finalUrl }
            // JSON-LD is metadata, not code. Escape it as XML text so '<'/'&' cannot corrupt the DOM.
            document.select("script").forEach { script ->
                budget.check()
                if (script.attr("type").equals("application/ld+json", ignoreCase = true)) {
                    val json = script.data()
                    script.empty().appendChild(TextNode(json))
                } else {
                    script.remove()
                }
            }
            // Remove non-editorial UI before it can outscore a short story. Access
            // decisions are made on the original page by ArticleExtractionPreparation.
            document.select("style,template,nav,[role=navigation],[role=toolbar],[role=menu]").remove()
            normalizeLazyImages(document, budget)
            resolveUrls(document, baseUri, finalUrl, budget)
            document.outputSettings()
                .syntax(Document.OutputSettings.Syntax.xml)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false)
            val normalized = document.outerHtml()
            if (normalized.length > limits.maxOutputChars) throw ExtractionException(Failure.OUTPUT_LIMIT)
            budget.check()

            val result = BoundedContextFactory(budget).call { cx ->
                val scope = cx.initSafeStandardObjects()
                // Only primitive strings/numbers enter JS. Do not use javaToJS or initStandardObjects.
                ScriptableObject.putProperty(scope, "__inkreadHtml", normalized)
                ScriptableObject.putProperty(scope, "__inkreadUrl", finalUrl)
                ScriptableObject.putProperty(scope, "__inkreadBase", baseUri)
                ScriptableObject.putProperty(scope, "__inkreadMaxNodes", limits.maxNodes)
                cx.evaluateString(scope, domSource, "JSDOMParser-0.6.0.js", 1, null)
                cx.evaluateString(scope, readabilitySource, "Readability-0.6.0.js", 1, null)
                val parsed = cx.evaluateString(scope, ADAPTER, "InkReadReadabilityAdapter.js", 1, null)
                if (parsed !is Scriptable) null else {
                    fun field(name: String): String? {
                        val value = ScriptableObject.getProperty(parsed, name)
                        return if (value == null || value === Scriptable.NOT_FOUND || value is Undefined) null
                        else Context.toString(value)
                    }
                    val content = field("content") ?: return@call null
                    if (content.length > limits.maxOutputChars) throw ExtractionException(Failure.OUTPUT_LIMIT)
                    Article(content, field("title"), field("byline"), field("excerpt"), field("siteName"),
                        field("lang"), field("dir"), field("publishedTime"), field("textContent") ?: "", baseUri)
                }
            } ?: if (preservedContent != null) {
                Article("", document.title().takeIf { it.isNotBlank() }, null, null, null, null, null, null, "", baseUri)
            } else return null
            budget.check()
            // Mozilla may promote data-src/data-srcset during extraction. Resolve again after promotion.
            // Only the access-checked preparation layer supplies a publisher body. Keep the
            // same DOM/output limits, lazy-image normalization and URL resolution on that body.
            if (preservedContent != null &&
                (preservedContent.length > limits.maxInputBytes || utf8Length(preservedContent, budget) > limits.maxInputBytes)) {
                throw ExtractionException(Failure.INPUT_LIMIT)
            }
            val output = Jsoup.parseBodyFragment(preservedContent ?: result.content, baseUri)
            checkTree(output, budget)
            if (preservedContent != null) normalizeLazyImages(output, budget)
            resolveUrls(output, baseUri, finalUrl, budget)
            output.outputSettings().prettyPrint(false)
            val content = output.body().html()
            if (content.length > limits.maxOutputChars) throw ExtractionException(Failure.OUTPUT_LIMIT)
            budget.check()
            return result.copy(content = content, textContent = if (preservedContent != null) output.body().text() else result.textContent)
        } catch (e: Abort) {
            throw e.failure
        } catch (e: CancellationException) {
            throw e
        } catch (e: ExtractionException) {
            throw e
        } catch (e: StackOverflowError) {
            throw ExtractionException(Failure.DEPTH_LIMIT, e)
        } catch (e: LinkageError) {
            // Unsupported runtime APIs/resources must preserve the caller's legacy/feed fallback.
            throw ExtractionException(Failure.ENGINE, e)
        } catch (e: Exception) {
            throw ExtractionException(Failure.ENGINE, e)
        }
    }

    private fun checkTree(document: Document, budget: Budget) {
        var nodes = 0
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: Node, depth: Int) {
                budget.check()
                if (++nodes > limits.maxNodes) throw ExtractionException(Failure.NODE_LIMIT)
                if (depth > limits.maxDepth) throw ExtractionException(Failure.DEPTH_LIMIT)
            }
            override fun tail(node: Node, depth: Int) = Unit
        }, document)
    }

    private fun resolveUrls(document: Document, baseUri: String, finalUrl: String, budget: Budget) {
        document.setBaseUri(baseUri)
        for (element in document.allElements) {
            budget.check()
            for (attribute in listOf("href", "src", "poster")) {
                if (!element.hasAttr(attribute)) continue
                val value = element.attr(attribute)
                if (value.startsWith("#") && baseUri == finalUrl) continue
                val absolute = element.absUrl(attribute)
                if (absolute.isNotBlank()) element.attr(attribute, absolute)
            }
            if (element.hasAttr("srcset")) {
                element.attr("srcset", SRCSET.replace(element.attr("srcset")) { match ->
                    val url = org.jsoup.internal.StringUtil.resolve(baseUri, match.groupValues[1])
                    (url.ifBlank { match.groupValues[1] }) + match.groupValues[2] + match.groupValues[3]
                })
            }
        }
    }

    private fun normalizeLazyImages(document: Document, budget: Budget) {
        // Readability's lazy-image fallback recognizes filename extensions. Known publisher
        // attributes also carry extensionless/signed URLs; promote them before it drops the img.
        // Match the reader's existing attribute priority and keep the original retry attributes.
        for (image in document.select("img")) {
            budget.check()
            val source = image.attr("src").trim()
            if (source.isNotEmpty() && !source.equals("null", ignoreCase = true) &&
                !TINY_RASTER_PLACEHOLDER.matches(source)) continue
            fun resolved(value: String): String? =
                if (value.isEmpty() || value.equals("null", ignoreCase = true) ||
                    value.any { it <= '\u001f' || it == '\u007f' }) null
                else if (value.toHttpUrlOrNull() != null) value // Preserve signed absolute URLs.
                else image.baseUri().toHttpUrlOrNull()?.resolve(value)?.toString()
            val responsive = listOf("srcset", "data-srcset", "data-lazy-srcset")
                .firstNotNullOfOrNull { attribute -> image.attr(attribute).takeIf(String::isNotBlank) }
            val lazySource = LAZY_IMAGE_ATTRIBUTES.firstNotNullOfOrNull { resolved(image.attr(it).trim()) }
                ?: responsive?.takeIf { it.length <= 16 * 1024 }
                    ?.let { me.ash.reader.infrastructure.rss.imageSourceSetUrls(it) }
                    ?.firstNotNullOfOrNull { budget.check(); resolved(it) }
                ?: continue
            image.attr("src", lazySource)
            // Having src makes Mozilla skip its lazy-image loop. Preserve the responsive
            // alternative that loop would otherwise promote, including extensionless URLs.
            if (image.attr("srcset").isBlank() && responsive != null) {
                image.attr("srcset", responsive)
            }
        }
    }

    private fun utf8Length(value: String, budget: Budget): Long {
        var bytes = 0L
        var index = 0
        while (index < value.length) {
            if (index % 4096 == 0) budget.check()
            val char = value[index++]
            bytes += when {
                char.code < 0x80 -> 1
                char.code < 0x800 -> 2
                Character.isHighSurrogate(char) && index < value.length && Character.isLowSurrogate(value[index]) -> { index++; 4 }
                Character.isSurrogate(char) -> 1 // UTF-8 encoder replacement byte
                else -> 3
            }
            if (bytes > limits.maxInputBytes) return bytes
        }
        return bytes
    }

    private class CheckedReader(html: String, private val budget: Budget) : StringReader(html) {
        override fun read(buffer: CharArray, offset: Int, length: Int): Int {
            budget.check()
            return super.read(buffer, offset, minOf(length, 4096))
        }
        override fun read(): Int { budget.check(); return super.read() }
    }

    private class Budget(private val limits: Limits, private val checkCancelled: () -> Unit) {
        private val started = System.nanoTime()
        private var instructions = 0L
        fun check() {
            checkCancelled()
            if (Thread.currentThread().isInterrupted) throw CancellationException("Article extraction interrupted")
            if (System.nanoTime() - started >= limits.maxMillis * 1_000_000L) throw ExtractionException(Failure.TIME_LIMIT)
        }
        fun instructions(count: Int) {
            try {
                check()
                instructions += count
                if (instructions > limits.maxInstructions) throw ExtractionException(Failure.INSTRUCTION_LIMIT)
            } catch (failure: RuntimeException) {
                // Error escapes JS catch clauses, unlike ordinary script exceptions.
                throw Abort(failure)
            }
        }
    }

    private class Abort(val failure: RuntimeException) : Error()

    private class BoundedContextFactory(private val budget: Budget) : ContextFactory() {
        @Suppress("DEPRECATION")
        override fun makeContext(): Context = super.makeContext().apply {
            languageVersion = Context.VERSION_ES6
            optimizationLevel = -1 // No generated bytecode/classes on Android; observer always runs.
            maximumInterpreterStackDepth = 1_000
            instructionObserverThreshold = 10_000
            setClassShutter { false }
            // Never enter Rhino's optional JavaBean JSON converter (java.beans is absent on Android).
            // This is a fail-closed Java-side policy, not an object or callback exposed to the JS scope.
            setJavaToJSONConverter { throw SecurityException("Java object conversion is disabled") }
        }
        override fun observeInstructionCount(cx: Context, instructionCount: Int) = budget.instructions(instructionCount)
    }

    companion object {
        const val ENGINE_VERSION = "mozilla-readability-0.6.0-rhino-2"
        // Same srcset tokenization as pinned Readability 0.6.0, including commas in image URLs.
        private val SRCSET = Regex("(\\S+)(\\s+[\\d.]+[xw])?(\\s*(?:,|$))")
        private val LAZY_IMAGE_ATTRIBUTES = listOf("data-src", "data-original", "data-lazy-src")
        // Same small-raster heuristic as Mozilla's 133-byte base64 threshold. SVG can be
        // meaningful at this size, and ordinary image URLs are never guessed to be placeholders.
        private val TINY_RASTER_PLACEHOLDER = Regex(
            "data:image/(?:gif|png|jpe?g|webp|avif);base64,[a-z0-9+/=]{1,132}", RegexOption.IGNORE_CASE,
        )
        private val domSource: String by lazy { resource("JSDOMParser.js") }
        private val readabilitySource: String by lazy { resource("Readability.js") }
        private fun resource(name: String): String = checkNotNull(
            ModernReadability::class.java.getResourceAsStream("/readability/$name")
        ) { "Missing bundled Readability resource: $name" }.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }

        private val ADAPTER = """
            // Rhino has no browser URL class. Jsoup resolves document URLs before and after parsing.
            // This absolute-only helper supplies the one remaining use: rejecting URL-valued bylines.
            // Relative links are returned untouched by Readability and resolved in Kotlin afterward.
            function URL(value) {
                value = String(value);
                if (!/^[a-z][a-z0-9+.-]*:/i.test(value)) throw new TypeError('Relative URL');
                this.href = value;
            }
            var document = new JSDOMParser().parse(__inkreadHtml, __inkreadUrl);
            document._baseURI = __inkreadBase;
            new Readability(document, {maxElemsToParse: __inkreadMaxNodes}).parse();
        """.trimIndent()
    }
}
