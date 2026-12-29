package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import android.graphics.Typeface
import android.text.Layout
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.URLSpan
import android.text.style.UnderlineSpan
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import androidx.core.text.HtmlCompat
import vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits

/**
 * Safe, zero-WebView rich text formatters for:
 * - ASPIRE AI assistant replies (Markdown -> AnnotatedString)
 * - Config notes/messages (HTML -> AnnotatedString via HtmlCompat)
 */
object RichTextFormatter {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val MALFORMED_STYLE_SEMI = Regex("""(?i)(style\s*=\s*(?:"[^"]*"|'[^']*'))\s*;+\s*>""")
    private val CENTER_STYLE_TAG = Regex(
        """(?i)<(h[1-6]|p|div|span)([^>]*?)style\s*=\s*["'][^"']*text-align\s*:\s*center[^"']*["']([^>]*)>"""
    )

    private fun isSafeExternalUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val trimmed = raw.trim().lowercase()
        return trimmed.startsWith("https://") || trimmed.startsWith("http://")
    }

    fun looksLikeHtml(raw: String): Boolean =
        (raw.contains('<') && raw.contains('>')) || raw.contains('&')

    internal fun sanitizeNoteHtml(raw: String): String {
        var html = NoteLimits.cap(raw)
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), "")
            .replace(Regex("(?is)<iframe[^>]*>.*?</iframe>"), "")
            .replace(Regex("(?is)<object[^>]*>.*?</object>"), "")
            .replace(Regex("(?is)<embed[^>]*>.*?</embed>"), "")
            .replace(Regex("(?is)<video[^>]*>.*?</video>"), "")
            .replace(Regex("(?i)<img\\b[^>]*>"), "")
            .replace(Regex("(?i)\\bon\\w+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)"), "")
            .replace(MALFORMED_STYLE_SEMI, "$1>")
            .replace(Regex("(?i)<center\\b[^>]*>"), "<div align=\"center\">")
            .replace(Regex("(?i)</center>"), "</div>")

        html = CENTER_STYLE_TAG.replace(html) { match ->
            val tag = match.groupValues[1]
            val before = match.groupValues[2]
            val after = match.groupValues[3]
            if (before.contains("align=", ignoreCase = true) || after.contains("align=", ignoreCase = true)) {
                match.value
            } else {
                "<$tag align=\"center\"$before$after>"
            }
        }

        // Html.fromHtml does not always honour align= on headings; wrap those blocks.
        html = html.replace(
            Regex("""(?is)<(h[1-6])([^>]*align\s*=\s*["']?center["']?[^>]*)>(.*?)</\1>""")
        ) { match ->
            "<div align=\"center\"><${match.groupValues[1]}${match.groupValues[2]}>${match.groupValues[3]}</${match.groupValues[1]}></div>"
        }
        return html
    }

    /**
     * Converts a subset of HTML (bold, italic, underline, strike, font color,
     * big/small, headings, center alignment, br/p, safe http/https links, and
     * entities) into an AnnotatedString. Plain text is returned unchanged
     * except for auto-linked http(s) URLs.
     */
    fun parseSafeHtml(
        raw: String,
        linkColor: Color = Color(0xFF3B82F6)
    ): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")
        val capped = NoteLimits.cap(raw)
        if (!looksLikeHtml(capped)) {
            return autoLinkPlain(capped, linkColor)
        }

        val sanitized = sanitizeNoteHtml(capped)
        val spanned: Spanned = HtmlCompat.fromHtml(sanitized, HtmlCompat.FROM_HTML_MODE_LEGACY)
        val formatted = buildAnnotatedString {
            val fullText = spanned.toString().trimEnd('\n')
            append(fullText)
            val maxLen = fullText.length

            spanned.getSpans(0, spanned.length, Any::class.java).forEach { span ->
                val start = spanned.getSpanStart(span).coerceIn(0, maxLen)
                val end = spanned.getSpanEnd(span).coerceIn(0, maxLen)
                if (start >= end) return@forEach

                when (span) {
                    is StyleSpan -> when (span.style) {
                        Typeface.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                        Typeface.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                        Typeface.BOLD_ITALIC -> addStyle(
                            SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic),
                            start,
                            end
                        )
                    }
                    is UnderlineSpan -> addStyle(
                        SpanStyle(textDecoration = TextDecoration.Underline),
                        start,
                        end
                    )
                    is StrikethroughSpan -> addStyle(
                        SpanStyle(textDecoration = TextDecoration.LineThrough),
                        start,
                        end
                    )
                    is ForegroundColorSpan -> addStyle(
                        SpanStyle(color = Color(span.foregroundColor)),
                        start,
                        end
                    )
                    is RelativeSizeSpan -> {
                        val factor = span.sizeChange.coerceIn(0.75f, 1.6f)
                        addStyle(SpanStyle(fontSize = factor.em), start, end)
                    }
                    is AlignmentSpan -> {
                        val align = when (span.alignment) {
                            Layout.Alignment.ALIGN_CENTER -> TextAlign.Center
                            Layout.Alignment.ALIGN_OPPOSITE -> TextAlign.End
                            else -> TextAlign.Start
                        }
                        addStyle(ParagraphStyle(textAlign = align), start, end)
                    }
                    is URLSpan -> {
                        val url = span.url
                        if (isSafeExternalUrl(url)) {
                            addLink(
                                LinkAnnotation.Url(
                                    url = url.trim(),
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = linkColor,
                                            textDecoration = TextDecoration.Underline
                                        )
                                    )
                                ),
                                start,
                                end
                            )
                        }
                    }
                }
            }
        }
        return autoLinkAnnotated(formatted, linkColor)
    }

    private fun autoLinkPlain(raw: String, linkColor: Color): AnnotatedString {
        if (!URL_REGEX.containsMatchIn(raw)) return AnnotatedString(raw)
        return buildAnnotatedString {
            append(raw)
            addAutoLinks(raw, linkColor)
        }
    }

    private fun autoLinkAnnotated(source: AnnotatedString, linkColor: Color): AnnotatedString {
        val text = source.text
        if (!URL_REGEX.containsMatchIn(text)) return source
        return buildAnnotatedString {
            append(source)
            addAutoLinks(text, linkColor, existing = source)
        }
    }

    private fun AnnotatedString.Builder.addAutoLinks(
        text: String,
        linkColor: Color,
        existing: AnnotatedString? = null
    ) {
        URL_REGEX.findAll(text).forEach { match ->
            val url = match.value.trimEnd('.', ',', ';', ')', ']')
            if (!isSafeExternalUrl(url)) return@forEach
            val start = match.range.first
            val end = start + url.length
            val alreadyLinked = existing?.getLinkAnnotations(start, end)?.isNotEmpty() == true
            if (alreadyLinked) return@forEach
            addLink(
                LinkAnnotation.Url(
                    url = url,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                ),
                start,
                end
            )
        }
    }

    /**
     * Converts Markdown (headings, fenced code blocks, bold, italic, strikethrough,
     * inline code, bullets, numbered lists, and safe http/https links) into an AnnotatedString.
     */
    fun parseMarkdown(
        raw: String,
        codeBackground: Color = Color(0x2294A3B8),
        linkColor: Color = Color(0xFF3B82F6),
        headingColor: Color? = null
    ): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")
        val normalized = raw.replace("\r\n", "\n")
        val lines = normalized.split("\n")

        return buildAnnotatedString {
            var inCodeBlock = false
            lines.forEachIndexed { idx, line ->
                val trimmedStart = line.trimStart()
                if (trimmedStart.startsWith("```")) {
                    inCodeBlock = !inCodeBlock
                    if (idx < lines.lastIndex) append("\n")
                    return@forEachIndexed
                }

                if (inCodeBlock) {
                    val s = length
                    append(line)
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBackground,
                            fontSize = 0.92.em
                        ),
                        s,
                        length
                    )
                } else {
                    when {
                        trimmedStart.startsWith("### ") -> {
                            val s = length
                            appendInlineMarkdown(trimmedStart.removePrefix("### "), codeBackground, linkColor)
                            addStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 1.05.em,
                                    color = headingColor ?: Color.Unspecified
                                ),
                                s,
                                length
                            )
                        }
                        trimmedStart.startsWith("## ") -> {
                            val s = length
                            appendInlineMarkdown(trimmedStart.removePrefix("## "), codeBackground, linkColor)
                            addStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 1.12.em,
                                    color = headingColor ?: Color.Unspecified
                                ),
                                s,
                                length
                            )
                        }
                        trimmedStart.startsWith("# ") -> {
                            val s = length
                            appendInlineMarkdown(trimmedStart.removePrefix("# "), codeBackground, linkColor)
                            addStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 1.2.em,
                                    color = headingColor ?: Color.Unspecified
                                ),
                                s,
                                length
                            )
                        }
                        trimmedStart.startsWith("- ") || trimmedStart.startsWith("* ") -> {
                            append("• ")
                            appendInlineMarkdown(trimmedStart.substring(2), codeBackground, linkColor)
                        }
                        trimmedStart.startsWith("> ") -> {
                            val s = length
                            append("▎ ")
                            appendInlineMarkdown(trimmedStart.removePrefix("> "), codeBackground, linkColor)
                            addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, length)
                        }
                        else -> {
                            appendInlineMarkdown(line, codeBackground, linkColor)
                        }
                    }
                }

                if (idx < lines.lastIndex) append("\n")
            }
        }
    }

    private val inlineRegex = Regex(
        """(`[^`\n]+`)|(\[[^\]]+]\((https?://[^)\s]+)\))|(\*\*[^*\n]+\*\*)|(__[^_\n]+__)|(~~[^~\n]+~~)|(\*[^*\n]+\*)|(_[^_\n]+_)"""
    )

    private fun AnnotatedString.Builder.appendInlineMarkdown(
        text: String,
        codeBackground: Color,
        linkColor: Color
    ) {
        var cursor = 0
        for (match in inlineRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") && token.length >= 2 -> {
                    val s = length
                    append(token.substring(1, token.length - 1))
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBackground,
                            fontSize = 0.92.em
                        ),
                        s,
                        length
                    )
                }
                match.groupValues[2].isNotEmpty() -> {
                    val label = token.substring(1, token.indexOf("]("))
                    val url = match.groupValues[3]
                    val s = length
                    append(label)
                    if (isSafeExternalUrl(url)) {
                        addLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            ),
                            s,
                            length
                        )
                    }
                }
                (token.startsWith("**") && token.endsWith("**")) ||
                    (token.startsWith("__") && token.endsWith("__")) -> {
                    val s = length
                    append(token.substring(2, token.length - 2))
                    addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, length)
                }
                token.startsWith("~~") && token.endsWith("~~") -> {
                    val s = length
                    append(token.substring(2, token.length - 2))
                    addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), s, length)
                }
                (token.startsWith("*") && token.endsWith("*")) ||
                    (token.startsWith("_") && token.endsWith("_")) -> {
                    val s = length
                    append(token.substring(1, token.length - 1))
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), s, length)
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}
