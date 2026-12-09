package com.aokabi.android.droidwing.eb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs libeb (host build) against the test dictionaries in `dict/`.
 * Tests are skipped when a dictionary is not present.
 */
class EbBookTest {
    private val dictDir = File(System.getProperty("droidwing.dictDir") ?: "dict")
    private val opened = mutableListOf<EbBook>()

    @After
    fun tearDown() {
        opened.forEach { it.close() }
    }

    private fun open(name: String): EbBook {
        val dir = File(dictDir, name)
        assumeTrue("$dir is not available", EbBook.isBookDirectory(dir))
        val book = EbBook.open(dir.path, EbBook.findAppendix(dir)?.path)
        assertNotNull("failed to open $dir", book)
        return book!!.also { opened += it }
    }

    @Test
    fun headingParserSplitsGaiji() {
        val h = Heading.decode("a\u001bNa121b\u001bWb0a0")
        assertEquals(
            listOf(
                Heading.Text("a"),
                Heading.Gaiji(wide = false, code = 0xa121),
                Heading.Text("b"),
                Heading.Gaiji(wide = true, code = 0xb0a0),
            ),
            h.segments,
        )
        assertEquals("a\uFFFDb\uFFFD", h.plainText)
        assertEquals("a\u001bNa121b\u001bWb0a0", h.encode())
    }

    @Test
    fun opensAllDictionaries() {
        for (name in listOf("eijiro124", "genius4")) {
            val book = open(name)
            assertTrue("$name has no subbooks", book.subbooks.isNotEmpty())
            for (sub in book.subbooks) {
                val title = book.subbookTitle(sub)
                println("$name[$sub] = $title modes=${book.searchModes(sub)}")
                assertTrue(title.isNotEmpty())
            }
        }
    }

    @Test
    fun rejectsNonBookDirectory() {
        assertNull(EbBook.open(File(dictDir, "does-not-exist").path))
    }

    @Test
    fun appendixIsFoundForGenius() {
        val book = open("genius4")
        assertNotNull(book.appendixPath)
    }

    @Test
    fun searchesEnglishWord() {
        val book = open("eijiro124")
        val sub = book.subbooks.first()
        val hits = book.search(sub, "apple", SearchMode.StartsWith, 10)
        assertTrue(hits.isNotEmpty())
        val headings = hits.map { book.readHeading(sub, it.heading)!!.plainText }
        println(headings)
        assertTrue(headings.any { it.startsWith("apple") })

        val html = book.readArticleHtml(sub, hits.first().heading, hits.first().text, inlineImages = false)!!
        println(html.take(500))
        assertTrue(html.contains("<div class=\"text\">"))
    }

    @Test
    fun readsGaijiBitmap() {
        val book = open("genius4")
        val sub = book.subbooks.first()
        val narrow = book.fontBitmap(sub, wide = false, code = 0xa26f)!!
        assertEquals(8, narrow.width)
        assertEquals(16, narrow.height)
        assertTrue("glyph is blank", (0 until 16).any { y -> (0 until 8).any { x -> narrow.isSet(x, y) } })
        val wide = book.fontBitmap(sub, wide = true, code = 0xb430)!!
        assertEquals(16, wide.width)
    }

    @Test
    fun readsSoundData() {
        val book = open("genius4")
        val sub = book.subbooks.first()
        val hit = book.search(sub, "dictionary", SearchMode.Exact, 1).first()
        val html = book.readArticleHtml(sub, hit.heading, hit.text, inlineImages = false)!!
        val (sp, so, ep, eo) = Regex("""wave/(\d+)/(\d+)/(\d+)/(\d+)""").find(html)!!.destructured
        val wave = book.wave(sub, EbPosition(sp.toInt(), so.toInt()), EbPosition(ep.toInt(), eo.toInt()))!!
        assertEquals("RIFF", String(wave, 0, 4, Charsets.US_ASCII))
    }

    @Test
    fun readsGeniusArticleWithAppendix() {
        val book = open("genius4")
        for (sub in book.subbooks) {
            val hits = book.search(sub, "dictionary", SearchMode.Exact, 3)
            if (hits.isEmpty()) continue
            val html = book.readArticleHtml(sub, hits.first().heading, hits.first().text, inlineImages = false)!!
            println(html.take(1500))
            assertTrue(html.length > 100)
            return
        }
        error("no hits for 'dictionary' in genius4")
    }
}
