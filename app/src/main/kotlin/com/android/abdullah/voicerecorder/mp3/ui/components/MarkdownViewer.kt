package com.android.abdullah.voicerecorder.mp3.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat

@Composable
fun MarkdownViewer(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val plainText = remember(markdown) { formatMarkdownAsPlainText(markdown) }

    Text(
        text = plainText,
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth()
    )
}

private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s*(.+?)\s*#*\s*$""")
private val HORIZONTAL_RULE_REGEX = Regex("""^\s{0,3}(?:[-*_=\u2500-\u257F]\s*){3,}$""")
private val TABLE_DIVIDER_REGEX = Regex("""^\s*\|?(?:\s*:?-{2,}:?\s*\|)+\s*(?:\s*:?-{2,}:?\s*)?\|?\s*$""")
private val BULLET_REGEX = Regex("""^(\s*)(?:[-*+\u2022\u25E6])\s+(.*)$""")
private val ORDERED_REGEX = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
private val QUOTE_REGEX = Regex("""^\s{0,3}>\s?(.*)$""")
private val HTML_TAG_REGEX = Regex(
    """</?(?:h[1-6]|p|div|br|ul|ol|li|strong|b|em|i|code|pre|a|hr|blockquote|span|table|tr|td|th)\b[^>]*>""",
    RegexOption.IGNORE_CASE
)

internal fun formatMarkdownAsPlainText(raw: String): String {
    if (raw.isBlank()) return ""

    val normalized = normalizeHtmlForPlainText(raw)
    val lines = normalized.lines()
    val outLines = mutableListOf<String>()
    var inCodeFence = false

    for (rawLine in lines) {
        val trimmed = rawLine.trim()

        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            inCodeFence = !inCodeFence
            continue
        }

        if (trimmed.isEmpty()) {
            if (outLines.isNotEmpty() && outLines.last().isNotEmpty()) {
                outLines.add("")
            }
            continue
        }

        if (inCodeFence) {
            outLines.add(rawLine.trimEnd())
            continue
        }

        // Remove horizontal rules and markdown table divider lines completely
        if (HORIZONTAL_RULE_REGEX.matches(trimmed) || TABLE_DIVIDER_REGEX.matches(trimmed)) {
            continue
        }

        // Headings: strip all # symbols and render as clean standalone title lines
        HEADING_REGEX.matchEntire(rawLine)?.let { match ->
            val headingText = stripInlineMarkdown(match.groupValues[2]).trim()
            if (headingText.isNotEmpty()) {
                if (outLines.isNotEmpty() && outLines.last().isNotEmpty()) {
                    outLines.add("")
                }
                outLines.add(headingText)
            }
            continue
        }

        // Blockquotes: drop leading >
        QUOTE_REGEX.matchEntire(rawLine)?.let { match ->
            val quoteText = stripInlineMarkdown(match.groupValues[1]).trim()
            if (quoteText.isNotEmpty()) {
                outLines.add(quoteText)
            }
            continue
        }

        // Bullet lists -> consistent clean '-' dash format
        BULLET_REGEX.matchEntire(rawLine)?.let { match ->
            val indentPrefix = if (match.groupValues[1].length >= 2) "  " else ""
            val itemText = stripInlineMarkdown(match.groupValues[2]).trim()
            if (itemText.isNotEmpty()) {
                outLines.add("$indentPrefix- $itemText")
            }
            continue
        }

        // Ordered lists -> clean '1. ...' format
        ORDERED_REGEX.matchEntire(rawLine)?.let { match ->
            val indentPrefix = if (match.groupValues[1].length >= 2) "  " else ""
            val num = match.groupValues[2]
            val itemText = stripInlineMarkdown(match.groupValues[3]).trim()
            if (itemText.isNotEmpty()) {
                outLines.add("$indentPrefix$num. $itemText")
            }
            continue
        }

        // Pipe-delimited Markdown table rows -> comma-separated plain text
        if (trimmed.contains('|') && (trimmed.startsWith('|') || trimmed.count { it == '|' } >= 2)) {
            val cells = trimmed
                .trim('|')
                .split('|')
                .map { stripInlineMarkdown(it).trim() }
                .filter { it.isNotEmpty() }
            if (cells.isNotEmpty()) {
                outLines.add(cells.joinToString(", "))
            }
            continue
        }

        val cleaned = stripInlineMarkdown(trimmed).trim()
        if (cleaned.isNotEmpty()) {
            outLines.add(cleaned)
        }
    }

    while (outLines.isNotEmpty() && outLines.first().isEmpty()) {
        outLines.removeAt(0)
    }
    while (outLines.isNotEmpty() && outLines.last().isEmpty()) {
        outLines.removeAt(outLines.lastIndex)
    }

    return outLines.joinToString("\n")
}

private fun normalizeHtmlForPlainText(raw: String): String {
    val unified = raw.replace("\r\n", "\n").replace("\r", "\n")
    if (!HTML_TAG_REGEX.containsMatchIn(unified) && !unified.contains('&')) {
        return unified
    }
    val converted = unified
        .replace(Regex("""(?i)<br\s*/?>"""), "\n")
        .replace(Regex("""(?i)<hr\s*/?>"""), "\n")
        .replace(Regex("""(?i)<h[1-6][^>]*>(.*?)</h[1-6]>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n${m.groupValues[1].trim()}\n"
        }
        .replace(Regex("""(?i)<pre[^>]*><code[^>]*>(.*?)</code></pre>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n${m.groupValues[1].trim()}\n"
        }
        .replace(Regex("""(?i)<code[^>]*>(.*?)</code>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            m.groupValues[1]
        }
        .replace(Regex("""(?i)<(?:strong|b|em|i|span)[^>]*>(.*?)</(?:strong|b|em|i|span)>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            m.groupValues[1]
        }
        .replace(Regex("""(?i)<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            val label = m.groupValues[2].trim()
            val href = m.groupValues[1].trim()
            label.ifEmpty { href }
        }
        .replace(Regex("""(?i)<li[^>]*>(.*?)</li>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n- ${m.groupValues[1].trim()}"
        }
        .replace(Regex("""(?i)</?(?:ul|ol|p|div|blockquote|table|tr|th|td)[^>]*>"""), "\n")
        .replace(Regex("""<[^>]+>"""), "")

    return runCatching {
        HtmlCompat.fromHtml(converted, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    }.getOrElse { converted }
        .replace('\u00A0', ' ')
}

private fun stripInlineMarkdown(input: String): String {
    val sb = StringBuilder(input.length)
    var index = 0
    val length = input.length

    while (index < length) {
        val ch = input[index]

        if (ch == '\\' && index + 1 < length && input[index + 1] in "\\`*_{}[]()#+-.!~") {
            sb.append(input[index + 1])
            index += 2
            continue
        }

        if (ch == '`') {
            var tickCount = 0
            while (index + tickCount < length && input[index + tickCount] == '`') {
                tickCount++
            }
            val delimiter = "`".repeat(tickCount)
            val closeIdx = input.indexOf(delimiter, startIndex = index + tickCount)
            if (closeIdx != -1) {
                sb.append(input.substring(index + tickCount, closeIdx).trim())
                index = closeIdx + tickCount
            } else {
                index += tickCount
            }
            continue
        }

        if (ch == '!' && index + 1 < length && input[index + 1] == '[') {
            val closeBracket = input.indexOf(']', startIndex = index + 2)
            if (closeBracket != -1 && closeBracket + 1 < length && input[closeBracket + 1] == '(') {
                val closeParen = input.indexOf(')', startIndex = closeBracket + 2)
                if (closeParen != -1) {
                    val alt = input.substring(index + 2, closeBracket).trim()
                    if (alt.isNotEmpty()) sb.append(stripInlineMarkdown(alt))
                    index = closeParen + 1
                    continue
                }
            }
        }

        if (ch == '[') {
            val closeBracket = input.indexOf(']', startIndex = index + 1)
            if (closeBracket != -1 && closeBracket + 1 < length && input[closeBracket + 1] == '(') {
                val closeParen = input.indexOf(')', startIndex = closeBracket + 2)
                if (closeParen != -1) {
                    val label = input.substring(index + 1, closeBracket).trim()
                    val url = input.substring(closeBracket + 2, closeParen).trim()
                    sb.append(stripInlineMarkdown(label.ifEmpty { url }))
                    index = closeParen + 1
                    continue
                }
            }
        }

        if (input.startsWith("***", index) || input.startsWith("___", index)) {
            val marker = input.substring(index, index + 3)
            val closeIdx = input.indexOf(marker, startIndex = index + 3)
            if (closeIdx > index + 3) {
                sb.append(stripInlineMarkdown(input.substring(index + 3, closeIdx)))
                index = closeIdx + 3
                continue
            }
        }

        if (input.startsWith("**", index) || input.startsWith("__", index)) {
            val marker = input.substring(index, index + 2)
            val closeIdx = input.indexOf(marker, startIndex = index + 2)
            if (closeIdx > index + 2) {
                sb.append(stripInlineMarkdown(input.substring(index + 2, closeIdx)))
                index = closeIdx + 2
                continue
            }
        }

        if (input.startsWith("~~", index)) {
            val closeIdx = input.indexOf("~~", startIndex = index + 2)
            if (closeIdx > index + 2) {
                sb.append(stripInlineMarkdown(input.substring(index + 2, closeIdx)))
                index = closeIdx + 2
                continue
            }
        }

        if (ch == '*' && !input.startsWith("**", index)) {
            val closeIdx = findClosingSingleMarker(input, '*', index + 1)
            if (closeIdx > index + 1) {
                sb.append(stripInlineMarkdown(input.substring(index + 1, closeIdx)))
                index = closeIdx + 1
                continue
            }
        }

        if (ch == '_' && !input.startsWith("__", index)) {
            val prevIsWord = index > 0 && input[index - 1].isLetterOrDigit()
            if (!prevIsWord) {
                val closeIdx = findClosingSingleUnderscore(input, index + 1)
                if (closeIdx > index + 1) {
                    sb.append(stripInlineMarkdown(input.substring(index + 1, closeIdx)))
                    index = closeIdx + 1
                    continue
                }
            }
        }

        sb.append(ch)
        index++
    }

    return sb.toString()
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
