package com.esum.learnfarmore.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

sealed interface RichBlock {
    data class Paragraph(val text: String) : RichBlock
    data class Heading(val level: Int, val text: String) : RichBlock
    data class CodeBlock(val language: String, val code: String) : RichBlock
    data class BulletList(val items: List<String>) : RichBlock
    data class NumberedList(val items: List<String>) : RichBlock
}

private val OPEN_FENCE_REGEX = Regex("""^\s{0,3}(`{3,})(.*)$""")
private val HEADING_REGEX = Regex("""^\s{0,3}(#{1,6})\s+(.+)$""")
private val BULLET_REGEX = Regex("""^\s*[-*]\s+(.+)$""")
private val NUMBERED_REGEX = Regex("""^\s*\d+[.)]\s+(.+)$""")

/**
 * Parses markdown into block elements for rendering in Compose.
 * Supports headings, paragraphs, bullet/numbered lists, and fenced code blocks
 * (including unclosed fences while streaming so raw backticks never flicker).
 */
fun parseRichBlocks(input: String): List<RichBlock> {
    if (input.isBlank()) return emptyList()
    val normalized = input.replace("\r\n", "\n").replace('\r', '\n')
    val lines = normalized.split('\n')

    val blocks = mutableListOf<RichBlock>()
    val paragraphLines = mutableListOf<String>()
    val bulletItems = mutableListOf<String>()
    val numberedItems = mutableListOf<String>()

    var inCodeFence = false
    var fenceLength = 0
    var fenceLanguage = ""
    val codeLines = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphLines.isNotEmpty()) {
            val joined = paragraphLines.joinToString("\n").trimEnd()
            if (joined.isNotBlank()) {
                blocks += RichBlock.Paragraph(joined)
            }
            paragraphLines.clear()
        }
    }

    fun flushBullets() {
        if (bulletItems.isNotEmpty()) {
            blocks += RichBlock.BulletList(bulletItems.toList())
            bulletItems.clear()
        }
    }

    fun flushNumbered() {
        if (numberedItems.isNotEmpty()) {
            blocks += RichBlock.NumberedList(numberedItems.toList())
            numberedItems.clear()
        }
    }

    fun flushAllTextBlocks() {
        flushParagraph()
        flushBullets()
        flushNumbered()
    }

    for (line in lines) {
        if (inCodeFence) {
            if (isClosingFence(line, fenceLength)) {
                blocks += RichBlock.CodeBlock(
                    language = fenceLanguage,
                    code = codeLines.joinToString("\n"),
                )
                inCodeFence = false
                fenceLength = 0
                fenceLanguage = ""
                codeLines.clear()
            } else {
                codeLines += line
            }
            continue
        }

        val fenceMatch = OPEN_FENCE_REGEX.matchEntire(line)
        if (fenceMatch != null) {
            val ticks = fenceMatch.groupValues[1]
            val info = fenceMatch.groupValues[2].trim()
            // Inline code spans on a single line like ```foo``` should only stay paragraph if info has backticks.
            if (!info.contains('`')) {
                flushAllTextBlocks()
                inCodeFence = true
                fenceLength = ticks.length
                fenceLanguage = info.substringBefore(' ').trim()
                continue
            }
        }

        if (line.isBlank()) {
            flushAllTextBlocks()
            continue
        }

        val headingMatch = HEADING_REGEX.matchEntire(line)
        if (headingMatch != null) {
            flushAllTextBlocks()
            val level = headingMatch.groupValues[1].length.coerceAtMost(3)
            val content = headingMatch.groupValues[2].trim()
            blocks += RichBlock.Heading(level = level, text = content)
            continue
        }

        val bulletMatch = BULLET_REGEX.matchEntire(line)
        if (bulletMatch != null) {
            flushParagraph()
            flushNumbered()
            bulletItems += bulletMatch.groupValues[1].trimEnd()
            continue
        }

        val numberedMatch = NUMBERED_REGEX.matchEntire(line)
        if (numberedMatch != null) {
            flushParagraph()
            flushBullets()
            numberedItems += numberedMatch.groupValues[1].trimEnd()
            continue
        }

        flushBullets()
        flushNumbered()
        paragraphLines += line
    }

    if (inCodeFence) {
        blocks += RichBlock.CodeBlock(
            language = fenceLanguage,
            code = codeLines.joinToString("\n"),
        )
    } else {
        flushAllTextBlocks()
    }

    return blocks
}

private fun isClosingFence(line: String, minBackticks: Int): Boolean {
    val trimmedEnd = line.trimEnd()
    var leadingSpaces = 0
    while (leadingSpaces < trimmedEnd.length && trimmedEnd[leadingSpaces] == ' ') {
        leadingSpaces++
    }
    if (leadingSpaces > 3) return false
    val rest = trimmedEnd.substring(leadingSpaces)
    return rest.length >= minBackticks && rest.all { it == '`' }
}

fun parseInlineMarkdown(text: String, colors: ColorScheme): AnnotatedString =
    parseInlineMarkdown(
        text = text,
        codeBackground = colors.surfaceVariant,
        codeColor = colors.onSurface,
    )

fun parseInlineMarkdown(
    text: String,
    codeBackground: Color,
    codeColor: Color,
): AnnotatedString = buildAnnotatedString {
    appendInlineMarkdown(
        text = text,
        start = 0,
        end = text.length,
        codeBackground = codeBackground,
        codeColor = codeColor,
    )
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    start: Int,
    end: Int,
    codeBackground: Color,
    codeColor: Color,
) {
    var i = start
    while (i < end) {
        val ch = text[i]

        // 1. Inline code: `code` (verbatim, no nested markdown)
        if (ch == '`') {
            val close = text.indexOf('`', startIndex = i + 1)
            if (close in (i + 2) until end) {
                withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBackground,
                        color = codeColor,
                    ),
                ) {
                    append(text, i + 1, close)
                }
                i = close + 1
                continue
            }
            append('`')
            i++
            continue
        }

        // 2. Bold + italic: ***text***
        if (ch == '*' && i + 2 < end && text[i + 1] == '*' && text[i + 2] == '*') {
            val contentStart = i + 3
            if (contentStart < end && !text[contentStart].isWhitespace()) {
                val close = findClosingTripleStar(text, contentStart, end)
                if (close > contentStart) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) {
                        appendInlineMarkdown(text, contentStart, close, codeBackground, codeColor)
                    }
                    i = close + 3
                    continue
                }
            }
        }

        // 3. Bold: **text**
        if (ch == '*' && i + 1 < end && text[i + 1] == '*') {
            val contentStart = i + 2
            if (contentStart < end && !text[contentStart].isWhitespace()) {
                val close = findClosingDoubleStar(text, contentStart, end)
                if (close > contentStart) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        appendInlineMarkdown(text, contentStart, close, codeBackground, codeColor)
                    }
                    i = close + 2
                    continue
                }
            }
        }

        // 4. Italic: *text* (avoid matching ** or math expressions like 2*3*4 or 2 * 3 * 4)
        if (ch == '*' && !(i + 1 < end && text[i + 1] == '*')) {
            val contentStart = i + 1
            val betweenDigits = i > start && contentStart < end &&
                text[i - 1].isDigit() && text[contentStart].isDigit()
            if (!betweenDigits && contentStart < end && !text[contentStart].isWhitespace()) {
                val close = findClosingSingleStar(text, contentStart, end)
                if (close > contentStart) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInlineMarkdown(text, contentStart, close, codeBackground, codeColor)
                    }
                    i = close + 1
                    continue
                }
            }
        }

        // 5. Italic: _text_ (strict word boundaries to protect snake_case and __init__)
        if (ch == '_' && isWordBoundaryBefore(text, i)) {
            val contentStart = i + 1
            if (contentStart < end && !text[contentStart].isWhitespace() && text[contentStart] != '_') {
                val close = findClosingUnderscore(text, contentStart, end)
                if (close > contentStart) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        appendInlineMarkdown(text, contentStart, close, codeBackground, codeColor)
                    }
                    i = close + 1
                    continue
                }
            }
        }

        append(ch)
        i++
    }
}

private fun isWordBoundaryBefore(text: String, index: Int): Boolean {
    if (index == 0) return true
    val prev = text[index - 1]
    return !prev.isLetterOrDigit() && prev != '_'
}

private fun isWordBoundaryAfter(text: String, index: Int): Boolean {
    if (index + 1 >= text.length) return true
    val next = text[index + 1]
    return !next.isLetterOrDigit() && next != '_'
}

private fun skipInlineCode(text: String, index: Int, end: Int): Int {
    val close = text.indexOf('`', startIndex = index + 1)
    return if (close in (index + 2) until end) close + 1 else index + 1
}

private fun findClosingTripleStar(text: String, start: Int, end: Int): Int {
    var i = start
    while (i + 2 < end) {
        if (text[i] == '`') {
            i = skipInlineCode(text, i, end)
            continue
        }
        if (text[i] == '*' && text[i + 1] == '*' && text[i + 2] == '*' &&
            i > start && !text[i - 1].isWhitespace()
        ) {
            return i
        }
        i++
    }
    return -1
}

private fun findClosingDoubleStar(text: String, start: Int, end: Int): Int {
    var i = start
    while (i + 1 < end) {
        if (text[i] == '`') {
            i = skipInlineCode(text, i, end)
            continue
        }
        if (text[i] == '*' && text[i + 1] == '*') {
            var runEnd = i + 2
            while (runEnd < end && text[runEnd] == '*') runEnd++
            // If closing a bold+italic tail like **bold *italic***, use the trailing ** so * closes inner italic.
            val closePos = if (runEnd - i >= 3) runEnd - 2 else i
            if (closePos > start && !text[closePos - 1].isWhitespace()) {
                return closePos
            }
            i = runEnd
            continue
        }
        i++
    }
    return -1
}

private fun findClosingSingleStar(text: String, start: Int, end: Int): Int {
    var i = start
    while (i < end) {
        if (text[i] == '`') {
            i = skipInlineCode(text, i, end)
            continue
        }
        if (text[i] == '*') {
            var runEnd = i + 1
            while (runEnd < end && text[runEnd] == '*') runEnd++
            val runLen = runEnd - i
            if (runLen == 1 || runLen == 3) {
                val closePos = runEnd - 1
                val betweenDigits = closePos > start && closePos + 1 < end &&
                    text[closePos - 1].isDigit() && text[closePos + 1].isDigit()
                if (!betweenDigits && closePos > start && !text[closePos - 1].isWhitespace()) {
                    return closePos
                }
            }
            i = runEnd
            continue
        }
        i++
    }
    return -1
}

private fun findClosingUnderscore(text: String, start: Int, end: Int): Int {
    var i = start
    while (i < end) {
        if (text[i] == '`') {
            i = skipInlineCode(text, i, end)
            continue
        }
        if (text[i] == '_' &&
            i > start &&
            !text[i - 1].isWhitespace() &&
            text[i - 1] != '_' &&
            isWordBoundaryAfter(text, i)
        ) {
            return i
        }
        i++
    }
    return -1
}


@Composable
fun RichText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = MaterialTheme.colorScheme.onBackground,
    textAlign: TextAlign? = null,
) {
    val colors = MaterialTheme.colorScheme
    val blocks = remember(text) { parseRichBlocks(text) }
    if (blocks.isEmpty()) return

    val first = blocks.firstOrNull()
    if (blocks.size == 1 && first is RichBlock.Paragraph) {
        val annotated = remember(first.text, colors.surfaceVariant, colors.onSurface) {
            parseInlineMarkdown(first.text, colors)
        }
        Text(
            text = annotated,
            style = style,
            color = color,
            textAlign = textAlign,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEachIndexed { blockIndex, block ->
            key(blockIndex, block::class) {
                when (block) {
                    is RichBlock.Paragraph -> {
                        val annotated = remember(block.text, colors.surfaceVariant, colors.onSurface) {
                            parseInlineMarkdown(block.text, colors)
                        }
                        Text(
                            text = annotated,
                            style = style,
                            color = color,
                            textAlign = textAlign,
                            modifier = if (textAlign != null) Modifier.fillMaxWidth() else Modifier,
                        )
                    }

                    is RichBlock.Heading -> {
                        val headingStyle = when (block.level) {
                            1 -> MaterialTheme.typography.titleMedium
                            2 -> MaterialTheme.typography.titleSmall
                            else -> MaterialTheme.typography.labelLarge
                        }
                        val annotated = remember(block.text, colors.surfaceVariant, colors.onSurface) {
                            parseInlineMarkdown(block.text, colors)
                        }
                        Text(
                            text = annotated,
                            style = headingStyle,
                            color = color,
                            textAlign = textAlign,
                            modifier = if (textAlign != null) Modifier.fillMaxWidth() else Modifier,
                        )
                    }

                    is RichBlock.BulletList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.items.forEachIndexed { itemIndex, item ->
                                key(itemIndex) {
                                    val annotated = remember(item, colors.surfaceVariant, colors.onSurface) {
                                        parseInlineMarkdown(item, colors)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Text(
                                            text = "•",
                                            style = style,
                                            color = colors.primary,
                                        )
                                        Text(
                                            text = annotated,
                                            style = style,
                                            color = color,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is RichBlock.NumberedList -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.items.forEachIndexed { index, item ->
                                key(index) {
                                    val annotated = remember(item, colors.surfaceVariant, colors.onSurface) {
                                        parseInlineMarkdown(item, colors)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Text(
                                            text = "${index + 1}.",
                                            style = style,
                                            fontWeight = FontWeight.Medium,
                                            color = colors.primary,
                                        )
                                        Text(
                                            text = annotated,
                                            style = style,
                                            color = color,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is RichBlock.CodeBlock -> RichCodeBlock(
                        language = block.language,
                        code = block.code,
                    )
                }
            }
        }
    }
}

@Composable
private fun RichCodeBlock(
    language: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language.ifBlank { "code" },
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.onSurfaceVariant,
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (copied) colors.tertiaryContainer else colors.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            clipboardManager.setText(AnnotatedString(code))
                            copied = true
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (copied) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = colors.onTertiaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) colors.onTertiaryContainer else colors.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Text(
                text = code,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.onSurface,
                softWrap = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
