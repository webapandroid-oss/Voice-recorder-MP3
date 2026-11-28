package com.android.abdullah.voicerecorder.mp3.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.text.HtmlCompat

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock
    data class OrderedItem(val number: String, val indentLevel: Int, val text: String) : MarkdownBlock
    data class BlockQuote(val text: String) : MarkdownBlock
    data class CodeBlock(val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

@Composable
fun MarkdownViewer(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val headingColor = MaterialTheme.colorScheme.onSurface
    val accentColor = MaterialTheme.colorScheme.secondary
    val codeBackground = MaterialTheme.colorScheme.surfaceContainerHighest

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        else -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        text = rememberInlineMarkdown(
                            text = block.text,
                            linkColor = accentColor,
                            codeBackground = codeBackground
                        ),
                        style = style,
                        color = headingColor,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() }
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = rememberInlineMarkdown(
                            text = block.text,
                            linkColor = accentColor,
                            codeBackground = codeBackground
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = bodyColor
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    val bullet = if (block.indentLevel > 0) "◦" else "•"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = bullet,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Text(
                            text = rememberInlineMarkdown(
                                text = block.text,
                                linkColor = accentColor,
                                codeBackground = codeBackground
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.OrderedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 14).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${block.number}.",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor
                        )
                        Text(
                            text = rememberInlineMarkdown(
                                text = block.text,
                                linkColor = accentColor,
                                codeBackground = codeBackground
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(accentColor.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                        )
                        Text(
                            text = rememberInlineMarkdown(
                                text = block.text,
                                linkColor = accentColor,
                                codeBackground = codeBackground
                            ),
                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                            color = bodyColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Surface(
                        color = codeBackground,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = block.code,
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = MaterialTheme.typography.bodySmall.fontSize,
                                lineHeight = MaterialTheme.typography.bodySmall.lineHeight
                            ),
                            color = headingColor,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                is MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberInlineMarkdown(
    text: String,
    linkColor: Color,
    codeBackground: Color
): AnnotatedString = remember(text, linkColor, codeBackground) {
    parseInlineMarkdown(
        input = text,
        linkColor = linkColor,
        codeBackground = codeBackground
    )
}

private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$""")
private val HORIZONTAL_RULE_REGEX = Regex("""^\s{0,3}(?:[-*_]\s*){3,}$""")
private val BULLET_REGEX = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val ORDERED_REGEX = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
private val QUOTE_REGEX = Regex("""^\s{0,3}>\s?(.*)$""")
private val HTML_TAG_REGEX = Regex("""</?(?:h[1-6]|p|div|br|ul|ol|li|strong|b|em|i|code|pre|a|hr|blockquote)\b[^>]*>""", RegexOption.IGNORE_CASE)

private fun normalizeHtmlIfNeeded(raw: String): String {
    val unified = raw.replace("\r\n", "\n").replace("\r", "\n")
    if (!HTML_TAG_REGEX.containsMatchIn(unified)) {
        return unified
    }
    val converted = unified
        .replace(Regex("""(?i)<br\s*/?>"""), "\n")
        .replace(Regex("""(?i)<hr\s*/?>"""), "\n---\n")
        .replace(Regex("""(?i)<h([1-6])[^>]*>(.*?)</h\1>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            val level = m.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 2
            "\n${"#".repeat(level)} ${m.groupValues[2].trim()}\n"
        }
        .replace(Regex("""(?i)<pre[^>]*><code[^>]*>(.*?)</code></pre>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n```\n${m.groupValues[1].trim()}\n```\n"
        }
        .replace(Regex("""(?i)<code[^>]*>(.*?)</code>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "`${m.groupValues[1]}`"
        }
        .replace(Regex("""(?i)<(?:strong|b)[^>]*>(.*?)</(?:strong|b)>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "**${m.groupValues[1]}**"
        }
        .replace(Regex("""(?i)<(?:em|i)[^>]*>(.*?)</(?:em|i)>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "*${m.groupValues[1]}*"
        }
        .replace(Regex("""(?i)<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "[${m.groupValues[2].trim()}](${m.groupValues[1].trim()})"
        }
        .replace(Regex("""(?i)<li[^>]*>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n- ${m.groupValues[1].trim()}"
        }
        .replace(Regex("""(?i)</?(?:ul|ol|p|div|blockquote)[^>]*>"""), "\n")
        .replace(Regex("""<[^>]+>"""), "")

    return runCatching {
        HtmlCompat.fromHtml(converted, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    }.getOrElse { converted }
}

private fun parseMarkdownBlocks(rawMarkdown: String): List<MarkdownBlock> {
    val normalized = normalizeHtmlIfNeeded(rawMarkdown)
    val lines = normalized.lines()
    val blocks = mutableListOf<MarkdownBlock>()

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block (``` or ~~~)
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            val fence = if (trimmed.startsWith("```")) "```" else "~~~"
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MarkdownBlock.CodeBlock(codeLines.joinToString("\n")))
            continue
        }

        // Heading (# .. ######)
        HEADING_REGEX.matchEntire(line)?.let { match ->
            val level = match.groupValues[1].length
            val content = match.groupValues[2].trim()
            if (content.isNotEmpty()) {
                blocks.add(MarkdownBlock.Heading(level, content))
            }
            i++
            continue
        }

        // Horizontal rule
        if (HORIZONTAL_RULE_REGEX.matches(line)) {
            blocks.add(MarkdownBlock.Divider)
            i++
            continue
        }

        // Blockquote
        if (QUOTE_REGEX.matches(line)) {
            val quoteLines = mutableListOf<String>()
            while (i < lines.size) {
                val qm = QUOTE_REGEX.matchEntire(lines[i]) ?: break
                quoteLines.add(qm.groupValues[1].trim())
                i++
            }
            val joined = quoteLines.joinToString(" ").trim()
            if (joined.isNotEmpty()) {
                blocks.add(MarkdownBlock.BlockQuote(joined))
            }
            continue
        }

        // Unordered list item
        BULLET_REGEX.matchEntire(line)?.let { match ->
            val indent = (match.groupValues[1].length / 2).coerceAtMost(3)
            val content = match.groupValues[2].trim()
            blocks.add(MarkdownBlock.BulletItem(indent, content))
            i++
            continue
        }

        // Ordered list item
        ORDERED_REGEX.matchEntire(line)?.let { match ->
            val indent = (match.groupValues[1].length / 2).coerceAtMost(3)
            val number = match.groupValues[2]
            val content = match.groupValues[3].trim()
            blocks.add(MarkdownBlock.OrderedItem(number, indent, content))
            i++
            continue
        }

        // Paragraph: collect contiguous normal lines
        val paraLines = mutableListOf<String>()
        while (i < lines.size) {
            val candidate = lines[i]
            val candidateTrimmed = candidate.trim()
            if (candidateTrimmed.isEmpty() ||
                candidateTrimmed.startsWith("```") ||
                candidateTrimmed.startsWith("~~~") ||
                HEADING_REGEX.matches(candidate) ||
                HORIZONTAL_RULE_REGEX.matches(candidate) ||
                QUOTE_REGEX.matches(candidate) ||
                BULLET_REGEX.matches(candidate) ||
                ORDERED_REGEX.matches(candidate)
            ) {
                break
            }
            paraLines.add(candidateTrimmed)
            i++
        }
        val paragraphText = paraLines.joinToString(" ").trim()
        if (paragraphText.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraphText))
        }
    }

    return blocks
}

private fun parseInlineMarkdown(
    input: String,
    linkColor: Color,
    codeBackground: Color
): AnnotatedString = buildAnnotatedString {
    var index = 0
    val length = input.length

    while (index < length) {
        val ch = input[index]

        // Escaped markdown punctuation
        if (ch == '\\' && index + 1 < length && input[index + 1] in "\\`*_{}[]()#+-.!~") {
            append(input[index + 1])
            index += 2
            continue
        }

        // Inline code spans (`code` or ``code``)
        if (ch == '`') {
            var tickCount = 0
            while (index + tickCount < length && input[index + tickCount] == '`') {
                tickCount++
            }
            val delimiter = "`".repeat(tickCount)
            val closeIdx = input.indexOf(delimiter, startIndex = index + tickCount)
            if (closeIdx != -1) {
                val codeText = input.substring(index + tickCount, closeIdx).trim()
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground
                    )
                )
                append(codeText)
                pop()
                index = closeIdx + tickCount
                continue
            } else {
                // Skip unmatched stray backticks so raw backticks never leak
                index += tickCount
                continue
            }
        }

        // Links [label](url)
        if (ch == '[') {
            val closeBracket = input.indexOf(']', startIndex = index + 1)
            if (closeBracket != -1 && closeBracket + 1 < length && input[closeBracket + 1] == '(') {
                val closeParen = input.indexOf(')', startIndex = closeBracket + 2)
                if (closeParen != -1) {
                    val label = input.substring(index + 1, closeBracket)
                    val url = input.substring(closeBracket + 2, closeParen).trim()
                    if (url.startsWith("https://", ignoreCase = true) ||
                        url.startsWith("http://", ignoreCase = true)
                    ) {
                        pushLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            )
                        )
                        append(parseInlineMarkdown(label, linkColor, codeBackground))
                        pop()
                    } else {
                        append(parseInlineMarkdown(label, linkColor, codeBackground))
                    }
                    index = closeParen + 1
                    continue
                }
            }
        }

        // Bold + Italic (***text*** or ___text___)
        if ((input.startsWith("***", index) || input.startsWith("___", index))) {
            val marker = input.substring(index, index + 3)
            val closeIdx = input.indexOf(marker, startIndex = index + 3)
            if (closeIdx > index + 3) {
                val inner = input.substring(index + 3, closeIdx)
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic))
                append(parseInlineMarkdown(inner, linkColor, codeBackground))
                pop()
                index = closeIdx + 3
                continue
            }
        }

        // Bold (**text** or __text__)
        if ((input.startsWith("**", index) || input.startsWith("__", index))) {
            val marker = input.substring(index, index + 2)
            val closeIdx = input.indexOf(marker, startIndex = index + 2)
            if (closeIdx > index + 2) {
                val inner = input.substring(index + 2, closeIdx)
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                append(parseInlineMarkdown(inner, linkColor, codeBackground))
                pop()
                index = closeIdx + 2
                continue
            }
        }

        // Strikethrough (~~text~~)
        if (input.startsWith("~~", index)) {
            val closeIdx = input.indexOf("~~", startIndex = index + 2)
            if (closeIdx > index + 2) {
                val inner = input.substring(index + 2, closeIdx)
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                append(parseInlineMarkdown(inner, linkColor, codeBackground))
                pop()
                index = closeIdx + 2
                continue
            }
        }

        // Italic (*text*)
        if (ch == '*' && !input.startsWith("**", index)) {
            val closeIdx = findClosingSingleMarker(input, '*', index + 1)
            if (closeIdx > index + 1) {
                val inner = input.substring(index + 1, closeIdx)
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(parseInlineMarkdown(inner, linkColor, codeBackground))
                pop()
                index = closeIdx + 1
                continue
            }
        }

        // Italic (_text_) only on word boundaries so identifiers like version_code stay intact
        if (ch == '_' && !input.startsWith("__", index)) {
            val prevIsWord = index > 0 && input[index - 1].isLetterOrDigit()
            if (!prevIsWord) {
                val closeIdx = findClosingSingleUnderscore(input, index + 1)
                if (closeIdx > index + 1) {
                    val inner = input.substring(index + 1, closeIdx)
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(parseInlineMarkdown(inner, linkColor, codeBackground))
                    pop()
                    index = closeIdx + 1
                    continue
                }
            }
        }

        append(ch)
        index++
    }
}

private fun findClosingSingleMarker(input: String, marker: Char, startIndex: Int): Int {
    var i = startIndex
    while (i < input.length) {
        if (input[i] == '\\') {
            i += 2
            continue
        }
        if (input[i] == marker) {
            if (i + 1 < input.length && input[i + 1] == marker) {
                i += 2
                continue
            }
            if (i > startIndex && !input[i - 1].isWhitespace()) {
                return i
            }
        }
        i++
    }
    return -1
}

private fun findClosingSingleUnderscore(input: String, startIndex: Int): Int {
    var i = startIndex
    while (i < input.length) {
        if (input[i] == '\\') {
            i += 2
            continue
        }
        if (input[i] == '_') {
            val nextIsWord = i + 1 < input.length && input[i + 1].isLetterOrDigit()
            if (!nextIsWord && i > startIndex && !input[i - 1].isWhitespace()) {
                return i
            }
        }
        i++
    }
    return -1
}
