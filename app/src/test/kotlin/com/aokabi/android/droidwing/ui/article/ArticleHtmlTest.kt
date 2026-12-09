package com.aokabi.android.droidwing.ui.article

import com.aokabi.android.droidwing.eb.EbPosition
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleHtmlTest {
    private val base = ArticleHtml.baseUrl(7)

    @Test
    fun parsesEveryLinkKindEmittedByNativeRenderer() {
        assertEquals(ArticleHtml.Target.Font(7, wide = false, code = 0xa121), ArticleHtml.parse(base + "font/n/a121"))
        assertEquals(ArticleHtml.Target.Font(7, wide = true, code = 0xb430), ArticleHtml.parse(base + "font/w/b430"))
        assertEquals(
            ArticleHtml.Target.ColorGraphic(7, jpeg = true, position = EbPosition(28044, 8)),
            ArticleHtml.parse(base + "img/jpeg/28044/8"),
        )
        assertEquals(
            ArticleHtml.Target.ColorGraphic(7, jpeg = false, position = EbPosition(1, 2)),
            ArticleHtml.parse(base + "img/bmp/1/2"),
        )
        assertEquals(
            ArticleHtml.Target.MonoGraphic(7, EbPosition(1, 2), 64, 32),
            ArticleHtml.parse(base + "img/mono/1/2/64/32"),
        )
        assertEquals(ArticleHtml.Target.Reference(7, EbPosition(100, 20)), ArticleHtml.parse(base + "ref/100/20"))
        assertEquals(
            ArticleHtml.Target.Sound(7, EbPosition(148659, 1072), EbPosition(148673, 1051)),
            ArticleHtml.parse(base + "wave/148659/1072/148673/1051"),
        )
        val movie = ArticleHtml.parse(base + "mpeg/1/2/3/4") as ArticleHtml.Target.Movie
        assertArrayEquals(intArrayOf(1, 2, 3, 4), movie.codes)
    }

    @Test
    fun rejectsForeignAndMalformedUrls() {
        assertNull(ArticleHtml.parse("https://example.com/d/7/ref/1/2"))
        assertNull(ArticleHtml.parse(base + "ref/1"))
        assertNull(ArticleHtml.parse(base + "font/x/a121"))
        assertNull(ArticleHtml.parse(base + "unknown/1/2"))
        assertNull(ArticleHtml.parse("https://${ArticleHtml.HOST}/d/notanumber/ref/1/2"))
    }

    @Test
    fun pageEscapesNoteAndAppliesTheme() {
        val colors = ArticleHtml.Colors("#111111", "#FFFFFF", "#0000FF", "#FF0000", "#CCCCCC", dark = true)
        val page = ArticleHtml.page("<div class=\"text\">x</div>", colors, "a<b>&\nc")
        assertTrue(page.contains("<div class=\"text\">x</div>"))
        assertTrue(page.contains("a&lt;b&gt;&amp;<br>c"))
        assertTrue(page.contains("color-scheme: dark"))
        assertTrue(page.contains("filter: invert(1)"))
        assertFalse(ArticleHtml.page("", colors.copy(dark = false), null).contains("class=\"note\""))
    }
}
