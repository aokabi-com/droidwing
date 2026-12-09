package com.aokabi.android.droidwing.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DictionaryScannerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun book(path: String, catalog: String = "CATALOGS"): File =
        File(tmp.root, path).apply { mkdirs(); File(this, catalog).writeText("") }

    @Test
    fun findsNestedBooksAndAppendixes() {
        book("a/EIJIRO")
        book("b/genius")
        book("b/genius_appendix")
        book("c/d/e/nested", "catalog")
        File(tmp.root, "empty/dir").mkdirs()

        val found = DictionaryScanner.scan(listOf(tmp.root))

        assertEquals(listOf("EIJIRO", "genius", "nested"), found.map { it.dir.name })
        val genius = found.single { it.dir.name == "genius" }
        assertNotNull(genius.appendix)
        assertNull(found.single { it.dir.name == "EIJIRO" }.appendix)
    }

    @Test
    fun doesNotDescendIntoBooksOrDuplicateRoots() {
        book("x")
        book("x/inner")
        val found = DictionaryScanner.scan(listOf(tmp.root, File(tmp.root, "x")))
        assertEquals(listOf("x"), found.map { it.dir.name })
    }

    @Test
    fun ignoresMissingRoots() {
        assertEquals(emptyList<DictionaryScanner.FoundBook>(), DictionaryScanner.scan(listOf(File(tmp.root, "nope"))))
    }

    @Test
    fun scansTestDictionaries() {
        val dict = File(System.getProperty("droidwing.dictDir") ?: "dict")
        assumeTrue(dict.isDirectory)
        val found = DictionaryScanner.scan(listOf(dict))
        val names = found.map { it.dir.name }.toSet()
        assertTrue("missing test dictionaries in $names", names.containsAll(setOf("eijiro124", "genius4")))
        assertNotNull(found.single { it.dir.name == "genius4" }.appendix)
    }
}
