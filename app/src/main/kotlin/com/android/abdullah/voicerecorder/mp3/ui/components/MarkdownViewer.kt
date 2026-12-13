package com.android.abdullah.voicerecorder.mp3.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat

@Composable
fun MarkdownViewer(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEachIndexed { index, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val topPad = if (index == 0) 0.dp else 8.dp
                    Text(
                        text = block.text,
                        style = if (block.level <= 2) {
                            MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 22.sp
                            )
                        } else {
                            MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 20.sp
                            )
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topPad)
                            .semantics { heading() }
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    val prefix = if (block.indentLevel > 0) "  ".repeat(block.indentLevel) else ""
                    Text(
                        text = "$prefix- ${block.text}",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 12).dp)
                    )
                }

                is MarkdownBlock.OrderedItem -> {
                    val prefix = if (block.indentLevel > 0) "  ".repeat(block.indentLevel) else ""
                    Text(
                        text = "$prefix${block.number}. ${block.text}",
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indentLevel * 12).dp)
                    )
                }

                is MarkdownBlock.Quote -> {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp)
                    )
                }

                is MarkdownBlock.CodeLine -> {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 20.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 8.dp)
                    )
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

internal sealed interface MarkdownBlock {
    data class Heading(val text: String, val level: Int) : MarkdownBlock
    data class BulletItem(val text: String, val indentLevel: Int) : MarkdownBlock
    data class OrderedItem(val number: String, val text: String, val indentLevel: Int) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class CodeLine(val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
}

private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s*(.+?)\s*#*\s*$""")
private val HORIZONTAL_RULE_REGEX = Regex("""^\s{0,3}(?:[-*_=\u2500-\u257F]\s*){3,}$""")
private val TABLE_DIVIDER_REGEX = Regex("""^\s*\|?(?:\s*:?-{2,}:?\s*\|)+\s*(?:\s*:?-{2,}:?\s*)?\|?\s*$""")
private val BULLET_REGEX = Regex("""^(\s*)(?:[-*+\u2022\u25E6])\s+(.*)$""")
private val ORDERED_REGEX = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")
private val QUOTE_REGEX = Regex("""^\s{0,3}>\s?(.*)$""")
private val INLINE_HEADING_REGEX = Regex("""([^\n])\s+(#{1,6}\s+)""")
private val INLINE_BULLET_DOT_REGEX = Regex("""\s*[•\u25E6]\s+""")
private val SENTENCE_SPLIT_REGEX = Regex("""(?<=[.!?।])\s+(?=[\p{L}\p{N}-])""")
private val BENGALI_CHAR_REGEX = Regex("""[\u0980-\u09FF]""")
private val TERMINAL_PUNCTUATION = setOf('.', '!', '?', '।', '…', ':', ';')
private val HTML_TAG_REGEX = Regex(
    """</?(?:h[1-6]|p|div|br|ul|ol|li|strong|b|em|i|code|pre|a|hr|blockquote|span|table|tr|td|th)\b[^>]*>""",
    RegexOption.IGNORE_CASE
)

internal fun formatMarkdownAsPlainText(raw: String): String {
    val blocks = parseMarkdownBlocks(raw)
    if (blocks.isEmpty()) return ""

    val out = mutableListOf<String>()
    var prevWasList = false

    for (block in blocks) {
        val isList = block is MarkdownBlock.BulletItem || block is MarkdownBlock.OrderedItem
        val formattedLine = when (block) {
            is MarkdownBlock.Heading -> {
                if (out.isNotEmpty() && out.last().isNotEmpty()) {
                    out.add("")
                }
                block.text
            }

            is MarkdownBlock.BulletItem -> {
                if (out.isNotEmpty() && !prevWasList && out.last().isNotEmpty()) {
                    out.add("")
                }
                "${"  ".repeat(block.indentLevel)}- ${block.text}"
            }

            is MarkdownBlock.OrderedItem -> {
                if (out.isNotEmpty() && !prevWasList && out.last().isNotEmpty()) {
                    out.add("")
                }
                "${"  ".repeat(block.indentLevel)}${block.number}. ${block.text}"
            }

            is MarkdownBlock.Quote -> block.text
            is MarkdownBlock.CodeLine -> block.text
            is MarkdownBlock.Paragraph -> {
                if (out.isNotEmpty() && prevWasList && out.last().isNotEmpty()) {
                    out.add("")
                }
                block.text
            }
        }
        out.add(formattedLine)
        prevWasList = isList
    }

    return out.joinToString("\n")
}

internal fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    if (raw.isBlank()) return emptyList()

    val normalized = normalizeContinuousText(normalizeHtmlForPlainText(raw))
    val lines = normalized.lines()
    val blocks = mutableListOf<MarkdownBlock>()
    var inCodeFence = false

    for (rawLine in lines) {
        val trimmed = rawLine.trim()

        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            inCodeFence = !inCodeFence
            continue
        }

        if (trimmed.isEmpty()) {
            continue
        }

        if (inCodeFence) {
            blocks.add(MarkdownBlock.CodeLine(rawLine.trimEnd()))
            continue
        }

        // Remove horizontal rules and markdown table divider lines completely
        if (HORIZONTAL_RULE_REGEX.matches(trimmed) || TABLE_DIVIDER_REGEX.matches(trimmed)) {
            continue
        }

        // Headings: strip all # symbols, render as standalone heading with terminal punctuation for TTS
        HEADING_REGEX.matchEntire(rawLine)?.let { match ->
            val level = match.groupValues[1].length
            val headingText = stripInlineMarkdown(match.groupValues[2]).trim()
            if (headingText.isNotEmpty()) {
                blocks.add(
                    MarkdownBlock.Heading(
                        text = ensureTerminalPunctuation(headingText),
                        level = level
                    )
                )
            }
            continue
        }

        // Blockquotes: drop leading > and split into punctuated readable sentences
        QUOTE_REGEX.matchEntire(rawLine)?.let { match ->
            val quoteText = stripInlineMarkdown(match.groupValues[1]).trim()
            if (quoteText.isNotEmpty()) {
                splitForSpeechReadability(quoteText).forEach { sentence ->
                    blocks.add(MarkdownBlock.Quote(sentence))
                }
            }
            continue
        }

        // Bullet lists -> consistent '-' dash items ending cleanly with period/dari
        BULLET_REGEX.matchEntire(rawLine)?.let { match ->
            val indentLevel = if (match.groupValues[1].length >= 2) 1 else 0
            val itemText = stripInlineMarkdown(match.groupValues[2]).trim()
            if (itemText.isNotEmpty()) {
                val segments = splitContinuousRunOnLine(itemText, allowShortCommaSplit = false)
                segments.forEach { segment ->
                    blocks.add(
                        MarkdownBlock.BulletItem(
                            text = ensureTerminalPunctuation(segment),
                            indentLevel = indentLevel
                        )
                    )
                }
            }
            continue
        }

        // Ordered lists -> clean '1. ...' items ending cleanly with period/dari
        ORDERED_REGEX.matchEntire(rawLine)?.let { match ->
            val indentLevel = if (match.groupValues[1].length >= 2) 1 else 0
            val num = match.groupValues[2]
            val itemText = stripInlineMarkdown(match.groupValues[3]).trim()
            if (itemText.isNotEmpty()) {
                blocks.add(
                    MarkdownBlock.OrderedItem(
                        number = num,
                        text = ensureTerminalPunctuation(itemText),
                        indentLevel = indentLevel
                    )
                )
            }
            continue
        }

        // Pipe-delimited Markdown table rows -> comma-separated plain text with terminal punctuation
        if (trimmed.contains('|') && (trimmed.startsWith('|') || trimmed.count { it == '|' } >= 2)) {
            val cells = trimmed
                .trim('|')
                .split('|')
                .map { stripInlineMarkdown(it).trim() }
                .filter { it.isNotEmpty() }
            if (cells.isNotEmpty()) {
                blocks.add(
                    MarkdownBlock.Paragraph(
                        ensureTerminalPunctuation(cells.joinToString(", "))
                    )
                )
            }
            continue
        }

        val cleaned = stripInlineMarkdown(trimmed).trim()
        if (cleaned.isNotEmpty()) {
            splitForSpeechReadability(cleaned).forEach { sentence ->
                blocks.add(MarkdownBlock.Paragraph(sentence))
            }
        }
    }

    return blocks
}

private fun normalizeContinuousText(input: String): String {
    var text = input

    // Unescape literal \n / \r\n sequences when release notes arrive single-line escaped
    if (!text.contains('\n') && text.contains("\\n")) {
        text = text.replace("\\r\\n", "\n").replace("\\n", "\n")
    }

    // Separate inline markdown headings onto their own lines
    text = INLINE_HEADING_REGEX.replace(text) { m ->
        "${m.groupValues[1]}\n${m.groupValues[2]}"
    }

    // Separate inline bullet dots (• or ◦) onto their own markdown bullet lines
    if (INLINE_BULLET_DOT_REGEX.containsMatchIn(text)) {
        text = text.lines().joinToString("\n") { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                line
            } else if (INLINE_BULLET_DOT_REGEX.containsMatchIn(line)) {
                val parts = line.split(INLINE_BULLET_DOT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
                if (parts.size >= 2) {
                    parts.mapIndexed { idx, part ->
                        if (idx == 0 && !line.trimStart().startsWith("•") && !line.trimStart().startsWith("\u25E6")) {
                            part
                        } else {
                            "- $part"
                        }
                    }.joinToString("\n")
                } else {
                    line
                }
            } else {
                line
            }
        }
    }

    // If a plain line packs multiple dash-separated clauses ("Item A - Item B - Item C"),
    // break it into individual bullet lines so TalkBack/TTS never receives a giant run-on line.
    return text.lines().joinToString("\n") { line ->
        val trimmed = line.trim()
        val isMarkdownStructured = trimmed.startsWith("#") ||
            trimmed.startsWith(">") ||
            trimmed.startsWith("```") ||
            trimmed.startsWith("~~~") ||
            trimmed.startsWith("|") ||
            BULLET_REGEX.matches(line) ||
            ORDERED_REGEX.matches(line)

        if (isMarkdownStructured) {
            line
        } else {
            val dashParts = splitOnSpacedDashes(trimmed)
            if (dashParts.size >= 3) {
                dashParts.joinToString("\n") { "- $it" }
            } else {
                line
            }
        }
    }
}

private fun splitOnSpacedDashes(line: String): List<String> {
    if (!line.contains(" - ") && !line.contains(" — ") && !line.contains(" – ")) {
        return listOf(line)
    }
    return line.split(Regex("""\s+[-\u2013\u2014]\s+"""))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

private fun splitForSpeechReadability(text: String): List<String> {
    // First break at genuine sentence boundaries (.!?। followed by whitespace + start token)
    val sentenceParts = text.split(SENTENCE_SPLIT_REGEX)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val result = mutableListOf<String>()
    for (part in sentenceParts) {
        val subParts = splitContinuousRunOnLine(part, allowShortCommaSplit = true)
        for (sub in subParts) {
            val punctuated = ensureTerminalPunctuation(sub)
            if (punctuated.isNotEmpty()) {
                result.add(punctuated)
            }
        }
    }
    return result
}

private fun splitContinuousRunOnLine(text: String, allowShortCommaSplit: Boolean): List<String> {
    val trimmed = text.trim()
    if (trimmed.length <= 105) {
        return listOf(trimmed)
    }

    // Check if the long run-on line uses spaced dashes (e.g., "Added A — Fixed B — Updated C")
    val dashParts = splitOnSpacedDashes(trimmed)
    if (dashParts.size >= 2 && dashParts.all { it.length >= 8 }) {
        return dashParts.flatMap { splitLongCommaClause(it, allowShortCommaSplit) }
    }

    return splitLongCommaClause(trimmed, allowShortCommaSplit)
}

private fun splitLongCommaClause(text: String, allowCommaSplit: Boolean): List<String> {
    val trimmed = text.trim()
    if (trimmed.length <= 115) return listOf(trimmed)

    // Prefer splitting at semicolons first
    if (trimmed.contains("; ")) {
        val semiParts = trimmed.split("; ").map { it.trim() }.filter { it.isNotEmpty() }
        if (semiParts.size >= 2) {
            return semiParts.flatMap { splitLongCommaClause(it, allowCommaSplit) }
        }
    }

    if (!allowCommaSplit) return listOf(trimmed)

    // Split overly long comma-only run-on text (>115 chars without sentence punctuation)
    // into breathable TTS-sized chunks around ~75-110 chars.
    val chunks = mutableListOf<String>()
    var remaining = trimmed
    while (remaining.length > 115) {
        var splitIdx = -1
        for (i in 65 until minOf(115, remaining.length - 12)) {
            if (remaining[i] == ',' && i + 1 < remaining.length && remaining[i + 1] == ' ') {
                val prevIsDigit = i > 0 && remaining[i - 1].isDigit()
                val nextIsDigit = i + 2 < remaining.length && remaining[i + 2].isDigit()
                if (!prevIsDigit || !nextIsDigit) {
                    splitIdx = i
                }
            }
        }
        if (splitIdx == -1) {
            // Look slightly further if no comma found in 65..115
            val nextComma = remaining.indexOf(", ", startIndex = 50)
            if (nextComma != -1 && nextComma < remaining.length - 12) {
                splitIdx = nextComma
            }
        }
        if (splitIdx == -1) break

        val head = remaining.substring(0, splitIdx).trim()
        if (head.isNotEmpty()) {
            chunks.add(head)
        }
        remaining = remaining.substring(splitIdx + 2).trim()
    }
    if (remaining.isNotEmpty()) {
        chunks.add(remaining)
    }
    return chunks.ifEmpty { listOf(trimmed) }
}

internal fun ensureTerminalPunctuation(raw: String): String {
    var trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""

    // Replace trailing dangling comma/dash with a proper sentence stop
    while (trimmed.isNotEmpty() && trimmed.last() in setOf(',', '-', '\u2013', '\u2014')) {
        trimmed = trimmed.dropLast(1).trimEnd()
    }
    if (trimmed.isEmpty()) return ""

    val lastChar = trimmed.last()
    if (lastChar in TERMINAL_PUNCTUATION) {
        return trimmed
    }

    val stopMark = if (BENGALI_CHAR_REGEX.containsMatchIn(trimmed)) '।' else '.'
    return "$trimmed$stopMark"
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
            "\n## ${m.groupValues[1].trim()}\n"
        }
        .replace(Regex("""(?i)<pre[^>]*><code[^>]*>(.*?)</code></pre>""", RegexOption.DOT_MATCHES_ALL)) { m ->
            "\n```\n${m.groupValues[1].trim()}\n```\n"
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
