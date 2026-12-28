package me.rerere.rikkahub.ui.components.richtext

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParsingTest {
    @Test
    fun `math source is escaped before HTML parsing`() {
        val formulas = listOf("a<b", "x<y>z", "a&b", "\\lambda(x)<k")
        val markdown = formulas.joinToString(" and ") { "$" + it + "$" }
        assertEquals(formulas, Jsoup.parse(generateMarkdownHtml(markdown)).select("span.math").map { it.text() })
    }

    @Test
    fun `display math keeps cases comparisons and backslash line breaks`() {
        val formula = """\begin{cases}1/2, & 0<x<1\\ \infty, & 1\le x<2\end{cases}"""
        val span = Jsoup.parse(generateMarkdownHtml("$$\n$formula\n$$")).selectFirst("span.math")!!
        assertEquals(formula, span.text())
        assertEquals("false", span.attr("inline"))
    }

    @Test
    fun `normalization preserves escaped slashes and trims formula delimiters`() {
        assertEquals("${'$'}x${'$'} and ${'$'}${'$'}a b${'$'}${'$'}", preprocessMarkdown("\\( x \\) and \\[a\nb\\]"))
        assertEquals("${'$'}${'$'}a\\\\[4pt]b${'$'}${'$'} and ${'$'}${'$'}c${'$'}${'$'}", preprocessMarkdown("${'$'}${'$'}a\\\\[4pt]b${'$'}${'$'} and \\[c\\]"))
    }

    @Test
    fun `earlier replacements cannot shift code protection`() {
        val code = "`\\[do not change\\]`"
        assertEquals("${'$'}x${'$'} $code ${'$'}${'$'}y${'$'}${'$'}", preprocessMarkdown("\\(x\\) $code \\[y\\]"))
    }

    @Test
    fun `fenced inline indented and unfinished code remain literal`() {
        for (code in listOf("```\n\\[a\\]\n```", "~~~\n\\[a\\]\n~~~", "`\\(a\\)`", "    \\[a\\]", "```\n\\[a\\]")) {
            assertEquals(code, preprocessMarkdown(code))
            assertTrue(Jsoup.parse(generateMarkdownHtml(code)).select("span.math").isEmpty())
        }
    }

    @Test
    fun `CRLF fenced code closes and following formula parses`() {
        val html = Jsoup.parse(generateMarkdownHtml("```\r\ncode\r\n```\r\n\r\n\\( x<y \\)"))
        assertEquals("code\n", html.selectFirst("code")!!.wholeText())
        assertEquals("x<y", html.selectFirst("span.math")!!.text())
    }

    @Test
    fun `images preserve non ASCII alt text and ordered list start`() {
        val html = Jsoup.parse(generateMarkdownHtml("![小猫](https://example.invalid/cat.png)\n\n4. four\n5. five"))
        assertEquals("小猫", html.selectFirst("img")!!.attr("alt"))
        assertEquals("https://example.invalid/cat.png", html.selectFirst("img")!!.attr("src"))
        assertEquals("4", html.selectFirst("ol")!!.attr("start"))
    }

    @Test
    fun `inline and reference images preserve query parameters and escape attribute quotes`() {
        val source = "https://example.invalid/image?width=10&signature=a%2Bb&literal=a&amp;amp;b"
        val expected = "https://example.invalid/image?width=10&signature=a%2Bb&literal=a&amp;b"
        val title = "相册 &amp; &quot;封面&quot;"
        val inline = "![小猫]($source \"$title\")"
        val reference = "![小猫][photo]\n\n[photo]: $source \"$title\""
        for (markdown in listOf(inline, reference)) {
            val image = Jsoup.parse(generateMarkdownHtml(markdown)).selectFirst("img")!!
            assertEquals(expected, image.attr("src"))
            assertEquals("相册 & \"封面\"", image.attr("title"))
            assertEquals("小猫", image.attr("alt"))
            assertEquals(3, image.attributes().size())
        }
    }

    @Test
    fun `linked list image retains its link destination`() {
        val html = Jsoup.parse(generateMarkdownHtml("- [![小猫](https://example.invalid/cat.png)](https://example.invalid/page)"))
        val image = html.selectFirst("li img")!!

        assertEquals("小猫", image.attr("alt"))
        assertEquals("https://example.invalid/page", image.parent()!!.attr("href"))
    }

    @Test
    fun `LaTeX renderer removes only supported row spacing suffixes`() {
        assertEquals("a\\\\b", processLatex("a\\\\[4pt]b"))
        assertEquals("a\\\\b", processLatex("${'$'}${'$'} a\\\\[-.5em]b ${'$'}${'$'}"))
        assertEquals("[4pt]", processLatex("[4pt]"))
        assertEquals("a\\\\[label]b", processLatex("a\\\\[label]b"))
    }

    @Test
    fun `markdown image link url validation allows safe web schemes and blocks unsafe ones`() {
        assertTrue(isSafeMarkdownLinkUrl("https://example.invalid/album"))
        assertTrue(isSafeMarkdownLinkUrl("http://example.invalid/album"))
        assertTrue(isSafeMarkdownLinkUrl("mailto:user@example.invalid"))
        assertFalse(isSafeMarkdownLinkUrl("javascript:alert(1)"))
        assertFalse(isSafeMarkdownLinkUrl("file:///etc/passwd"))
        assertFalse(isSafeMarkdownLinkUrl("intent://scan/#Intent"))
        assertFalse(isSafeMarkdownLinkUrl("   "))
    }
}
