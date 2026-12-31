package org.mewx.nc.ui.stream

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

internal sealed interface ReleaseNoteBlock {
    data class Heading(val level: Int, val text: String) : ReleaseNoteBlock
    data class TableRow(val cells: List<String>, val isHeader: Boolean) : ReleaseNoteBlock
    data class Bullet(val text: String) : ReleaseNoteBlock
    data class Paragraph(val text: String) : ReleaseNoteBlock
}

/**
 * Lightweight zero-dependency Markdown cleaner & Compose [AnnotatedString] formatter for GitHub
 * and Forgejo release notes. Formats headings, firmware/asset tables, bullet points, bold text,
 * inline code spans, and links cleanly on compact mobile sheets while stripping raw HTML noise.
 */
object ReleaseNotesFormatter {
    // Trap: match only real HTML tags & comments, NOT generic angle-bracket CLI placeholders like
    // `<host>`, `<port>`, or `<payload.elf>` in netcat usage instructions!
    private val HTML_COMMENT_REGEX = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val HTML_TAG_REGEX = Regex(
        "</?(?:a|abbr|b|blockquote|br|code|details|div|em|font|h[1-6]|hr|i|img|kbd|li|ol|p|pre|s|small|span|strong|sub|summary|sup|table|tbody|td|th|thead|tr|u|ul)(?:\\s[^>]*)?/?>",
        RegexOption.IGNORE_CASE
    )
    private val MD_LINKED_IMAGE_REGEX = Regex("\\[!\\[[^\\]]*\\]\\([^)]*\\)\\]\\([^)]*\\)")
    private val MD_IMAGE_REGEX = Regex("!\\[([^\\]]*)\\]\\([^)]*\\)")
    private val MD_LINK_REGEX = Regex("\\[([^\\]]+)\\]\\(([^)]+)\\)")
    private val TABLE_DIVIDER_REGEX = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)+\\|?$")
    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.*)$")
    private val BULLET_REGEX = Regex("^[-*+]\\s+(.*)$")
    private val HR_REGEX = Regex("^[-*_]{3,}$")
    private val INLINE_TOKEN_REGEX = Regex("(\\*\\*[^*]+\\*\\*|__[^_]+__|`[^`]+`)")

    internal fun parseBlocks(raw: String): List<ReleaseNoteBlock> {
        if (raw.isBlank()) return emptyList()
        val normalized = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(HTML_COMMENT_REGEX, "")
            .replace(MD_LINKED_IMAGE_REGEX, "")
            .replace(MD_IMAGE_REGEX, "")
            .replace(HTML_TAG_REGEX, "")

        val lines = normalized.lines()
        val blocks = mutableListOf<ReleaseNoteBlock>()
        var inTable = false
        var sawTableHeader = false

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || HR_REGEX.matches(trimmed)) {
                inTable = false
                sawTableHeader = false
                continue
            }

            // Markdown table divider row (`|---|---|`)
            if (TABLE_DIVIDER_REGEX.matches(trimmed)) {
                if (blocks.lastOrNull() is ReleaseNoteBlock.TableRow) {
                    val prev = blocks.removeAt(blocks.lastIndex) as ReleaseNoteBlock.TableRow
                    blocks += prev.copy(isHeader = true)
                    inTable = true
                    sawTableHeader = true
                }
                continue
            }

            // Markdown table data/header row (`| col1 | col2 |`)
            if (trimmed.startsWith("|") && trimmed.count { it == '|' } >= 2) {
                val rawCells = trimmed
                    .trim('|')
                    .split('|')
                    .map { cleanLinks(it.trim()) }
                if (rawCells.any { it.isNotEmpty() }) {
                    // Keep empty interior cells aligned instead of shifting columns left
                    val cells = rawCells.map { it.ifEmpty { "—" } }
                    blocks += ReleaseNoteBlock.TableRow(cells = cells, isHeader = false)
                    inTable = true
                }
                continue
            }

            inTable = false
            sawTableHeader = false

            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val text = cleanLinks(headingMatch.groupValues[2].trim())
                if (text.isNotEmpty()) {
                    blocks += ReleaseNoteBlock.Heading(level, text)
                }
                continue
            }

            val bulletMatch = BULLET_REGEX.matchEntire(trimmed)
            if (bulletMatch != null) {
                val text = cleanLinks(bulletMatch.groupValues[1].trim())
                if (text.isNotEmpty()) {
                    blocks += ReleaseNoteBlock.Bullet(text)
                }
                continue
            }

            val cleanParagraph = cleanLinks(trimmed)
            if (cleanParagraph.isNotEmpty()) {
                blocks += ReleaseNoteBlock.Paragraph(cleanParagraph)
            }
        }
        return blocks
    }

    /** Produces a plain-text clean summary suitable for unit assertions and accessibility. */
    fun toPlainText(raw: String): String {
        val blocks = parseBlocks(raw)
        if (blocks.isEmpty()) return ""
        return blocks.joinToString("\n") { block ->
            when (block) {
                is ReleaseNoteBlock.Heading -> stripInlineMarkers(block.text)
                is ReleaseNoteBlock.TableRow -> {
                    val clean = block.cells.map(::stripInlineMarkers)
                    if (block.isHeader) clean.joinToString(" | ")
                    else if (clean.size == 2) "• ${clean[0]} → ${clean[1]}"
                    else "• ${clean.joinToString(" — ")}"
                }
                is ReleaseNoteBlock.Bullet -> "• ${stripInlineMarkers(block.text)}"
                is ReleaseNoteBlock.Paragraph -> stripInlineMarkers(block.text)
            }
        }
    }

    fun toAnnotatedString(
        raw: String,
        headingColor: Color,
        codeBackground: Color,
        codeColor: Color,
        mutedColor: Color
    ): AnnotatedString {
        val blocks = parseBlocks(raw)
        if (blocks.isEmpty()) return AnnotatedString("")

        return buildAnnotatedString {
            blocks.forEachIndexed { idx, block ->
                if (idx > 0) {
                    val prev = blocks[idx - 1]
                    val extraGap = block is ReleaseNoteBlock.Heading ||
                        (prev is ReleaseNoteBlock.TableRow && block !is ReleaseNoteBlock.TableRow)
                    append(if (extraGap) "\n\n" else "\n")
                }
                when (block) {
                    is ReleaseNoteBlock.Heading -> {
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.SemiBold,
                                color = headingColor
                            )
                        ) {
                            appendInlineFormatted(block.text, codeBackground, codeColor)
                        }
                    }
                    is ReleaseNoteBlock.TableRow -> {
                        if (block.isHeader) {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = mutedColor)) {
                                append(block.cells.joinToString("  |  ") { stripInlineMarkers(it) })
                            }
                        } else if (block.cells.size == 2) {
                            append("• ")
                            appendInlineFormatted(block.cells[0], codeBackground, codeColor)
                            withStyle(SpanStyle(color = mutedColor)) { append(" → ") }
                            appendInlineFormatted(block.cells[1], codeBackground, codeColor)
                        } else {
                            append("• ")
                            block.cells.forEachIndexed { cIdx, cell ->
                                if (cIdx > 0) withStyle(SpanStyle(color = mutedColor)) { append(" — ") }
                                appendInlineFormatted(cell, codeBackground, codeColor)
                            }
                        }
                    }
                    is ReleaseNoteBlock.Bullet -> {
                        append("• ")
                        appendInlineFormatted(block.text, codeBackground, codeColor)
                    }
                    is ReleaseNoteBlock.Paragraph -> {
                        appendInlineFormatted(block.text, codeBackground, codeColor)
                    }
                }
            }
        }
    }

    private fun cleanLinks(input: String): String =
        MD_LINK_REGEX.replace(input) { match -> match.groupValues[1] }

    private fun stripInlineMarkers(input: String): String =
        INLINE_TOKEN_REGEX.replace(input) { m ->
            val token = m.value
            when {
                token.startsWith("**") && token.endsWith("**") -> token.substring(2, token.length - 2)
                token.startsWith("__") && token.endsWith("__") -> token.substring(2, token.length - 2)
                token.startsWith("`") && token.endsWith("`") -> token.substring(1, token.length - 1)
                else -> token
            }
        }

    private fun AnnotatedString.Builder.appendInlineFormatted(
        text: String,
        codeBackground: Color,
        codeColor: Color
    ) {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                (token.startsWith("**") && token.endsWith("**")) ||
                    (token.startsWith("__") && token.endsWith("__")) -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(token.substring(2, token.length - 2))
                    }
                }
                token.startsWith("`") && token.endsWith("`") -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            background = codeBackground,
                            color = codeColor
                        )
                    ) {
                        append(" ${token.substring(1, token.length - 1)} ")
                    }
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
