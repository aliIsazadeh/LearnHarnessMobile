package com.esum.learnfarmore.ui.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.esum.learnfarmore.ui.theme.LearnHarnessLightColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RichTextParserTest {

    @Test
    fun blankAndEmptyInputsProduceNoBlocks() {
        assertEquals(emptyList(), parseRichBlocks(""))
        assertEquals(emptyList(), parseRichBlocks("   \n\t\r\n  "))
    }

    @Test
    fun parsesParagraphsAndNormalizesLineEndings() {
        val input = "First line.\r\nSecond line.\r\n\r\nNext paragraph."
        assertEquals(
            listOf(
                RichBlock.Paragraph("First line.\nSecond line."),
                RichBlock.Paragraph("Next paragraph."),
            ),
            parseRichBlocks(input),
        )
    }

    @Test
    fun parsesHeadingsAndClampsLevelToThree() {
        val input = """
            # Title One
            ## Title Two
            ### Title Three
            #### Title Four
        """.trimIndent()
        assertEquals(
            listOf(
                RichBlock.Heading(1, "Title One"),
                RichBlock.Heading(2, "Title Two"),
                RichBlock.Heading(3, "Title Three"),
                RichBlock.Heading(3, "Title Four"),
            ),
            parseRichBlocks(input),
        )
    }

    @Test
    fun parsesBulletAndNumberedListsWithoutConfusingLeadingItalic() {
        val input = """
            *italic line* is a paragraph.

            - First bullet
            * Second bullet

            1. Step one
            2) Step two
        """.trimIndent()
        assertEquals(
            listOf(
                RichBlock.Paragraph("*italic line* is a paragraph."),
                RichBlock.BulletList(listOf("First bullet", "Second bullet")),
                RichBlock.NumberedList(listOf("Step one", "Step two")),
            ),
            parseRichBlocks(input),
        )
    }

    @Test
    fun parsesClosedFencedCodeBlockPreservingIndentationAndBlankLines() {
        val input = """
            Before code.
            ```kotlin
            fun greet(name: String) {
                println("Hi, ${'$'}name")

            }
            ```
            After code.
        """.trimIndent()
        assertEquals(
            listOf(
                RichBlock.Paragraph("Before code."),
                RichBlock.CodeBlock(
                    language = "kotlin",
                    code = "fun greet(name: String) {\n    println(\"Hi, ${'$'}name\")\n\n}",
                ),
                RichBlock.Paragraph("After code."),
            ),
            parseRichBlocks(input),
        )
    }

    @Test
    fun treatsUnclosedStreamingFenceAsOpenCodeBlock() {
        val streamingWithBody = "```python\ndef add(a, b):\n    return a + b"
        assertEquals(
            listOf(
                RichBlock.CodeBlock(
                    language = "python",
                    code = "def add(a, b):\n    return a + b",
                ),
            ),
            parseRichBlocks(streamingWithBody),
        )

        val streamingHeaderOnly = "```kotlin"
        assertEquals(
            listOf(RichBlock.CodeBlock(language = "kotlin", code = "")),
            parseRichBlocks(streamingHeaderOnly),
        )
    }

    @Test
    fun parsesMixedDocumentWithListsHeadingsAndCode() {
        val input = """
            ## Summary
            Here is **why** it matters:
            - Fast lookups
            - Clean API
            ```sql
            SELECT * FROM users;
            ```
            1. Measure first
            2. Optimize second
        """.trimIndent()
        assertEquals(
            listOf(
                RichBlock.Heading(2, "Summary"),
                RichBlock.Paragraph("Here is **why** it matters:"),
                RichBlock.BulletList(listOf("Fast lookups", "Clean API")),
                RichBlock.CodeBlock("sql", "SELECT * FROM users;"),
                RichBlock.NumberedList(listOf("Measure first", "Optimize second")),
            ),
            parseRichBlocks(input),
        )
    }

    @Test
    fun parsesInlineBoldItalicAndInlineCode() {
        val rendered = parseInlineMarkdown(
            "Use **bold**, *star italic*, _word italic_, (_paren_), and `val x = a_b * 2`.",
            LearnHarnessLightColors,
        )
        assertEquals(
            "Use bold, star italic, word italic, (paren), and val x = a_b * 2.",
            rendered.text,
        )
        assertHasStyle(rendered, "bold") { it.fontWeight == FontWeight.Bold }
        assertHasStyle(rendered, "star italic") { it.fontStyle == FontStyle.Italic }
        assertHasStyle(rendered, "word italic") { it.fontStyle == FontStyle.Italic }
        assertHasStyle(rendered, "paren") { it.fontStyle == FontStyle.Italic }
        assertHasStyle(rendered, "val x = a_b * 2") {
            it.fontFamily == FontFamily.Monospace && it.background == LearnHarnessLightColors.surfaceVariant
        }
        // Inline code contents must not be formatted as italic.
        assertTrue(rendered.spanStyles.none { span ->
            span.item.fontStyle == FontStyle.Italic &&
                rendered.text.substring(span.start, span.end).contains("a_b")
        })
    }

    @Test
    fun protectsSnakeCaseDunderAndMathExpressions() {
        val text = "Call snake_case_name, foo_bar_baz, __init__, 2 * 3 * 4 = 24, and 2*3*4."
        val rendered = parseInlineMarkdown(text, LearnHarnessLightColors)
        assertEquals(text, rendered.text)
        assertTrue(rendered.spanStyles.none { it.item.fontStyle == FontStyle.Italic })
        assertTrue(rendered.spanStyles.none { it.item.fontWeight == FontWeight.Bold })
    }

    @Test
    fun supportsNestedFormattingAndBoldItalic() {
        val rendered = parseInlineMarkdown(
            "This is **bold with *italic* and `code`** plus ***both***.",
            LearnHarnessLightColors,
        )
        assertEquals("This is bold with italic and code plus both.", rendered.text)
        assertHasStyle(rendered, "italic") { it.fontStyle == FontStyle.Italic }
        assertHasStyle(rendered, "code") { it.fontFamily == FontFamily.Monospace }
        assertHasStyle(rendered, "bold with italic and code") { it.fontWeight == FontWeight.Bold }
        assertHasStyle(rendered, "both") {
            it.fontWeight == FontWeight.Bold && it.fontStyle == FontStyle.Italic
        }
    }

    @Test
    fun leavesUnclosedDelimitersLiteralWithoutThrowing() {
        val text = "Unclosed **bold and *italic and `code and _under"
        val rendered = parseInlineMarkdown(text, LearnHarnessLightColors)
        assertEquals(text, rendered.text)
        assertTrue(rendered.spanStyles.isEmpty())
    }

    private fun assertHasStyle(
        annotated: AnnotatedString,
        substring: String,
        predicate: (SpanStyle) -> Boolean,
    ) {
        val start = annotated.text.indexOf(substring)
        assertTrue(start >= 0, "Expected '$substring' in '${annotated.text}'")
        val end = start + substring.length
        assertTrue(
            annotated.spanStyles.any { it.start == start && it.end == end && predicate(it.item) },
            "Missing expected span for '$substring' in ${annotated.spanStyles}",
        )
    }
}
