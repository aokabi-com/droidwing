package com.aokabi.android.droidwing.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aokabi.android.droidwing.data.db.AppDatabase
import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.eb.EbPosition
import com.aokabi.android.droidwing.eb.Heading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var library: DictionaryLibrary
    private lateinit var articles: ArticleRepository
    private lateinit var backup: BackupManager

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(context)
        library = DictionaryLibrary(db, settings, tmp.newFolder("dictionaries"), scope)
        articles = ArticleRepository(db.articles(), library)
        backup = BackupManager(db, settings, library, tmp.newFolder("backup"))
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
    }

    private suspend fun addWeb(name: String, url: String): Long =
        db.dictionaries().insert(
            DictionaryEntity(type = DictionaryType.Web, name = name, sortOrder = db.dictionaries().nextSortOrder(), urlTemplate = url),
        )

    @Test
    fun historyKeepsBookmarksAndNotes() = runBlocking {
        val id = addWeb("W", "https://example.com/?q=%s")
        val a = ArticleRef.Web(id, "alpha")
        val b = ArticleRef.Web(id, "beta")
        articles.recordView(a, Heading.of("alpha"), now = 1)
        articles.recordView(b, Heading.of("beta"), now = 2)
        articles.recordView(a, Heading.of("alpha"), now = 3)
        articles.setBookmarked(b, Heading.of("beta"), true)

        val recent = db.articles().observeRecent(10).first()
        assertEquals(listOf("alpha", "beta"), recent.map { it.query })
        assertEquals(2, recent.first().viewCount)

        articles.clearHistory()
        val remaining = db.articles().all()
        assertEquals(listOf("beta"), remaining.map { it.query })
        assertTrue(remaining.single().bookmarked)

        articles.setBookmarked(b, Heading.of("beta"), false)
        assertTrue(db.articles().all().isEmpty())
    }

    @Test
    fun historyIsTrimmed() = runBlocking {
        val id = addWeb("W", "https://example.com/?q=%s")
        repeat(ArticleRepository.MAX_HISTORY + 5) { i ->
            articles.recordView(ArticleRef.Web(id, "q$i"), Heading.of("q$i"), now = i.toLong())
        }
        assertEquals(ArticleRepository.MAX_HISTORY, db.articles().all().size)
        assertNull(db.articles().find(id, 0, 0, "q0"))
    }

    @Test
    fun reorderingDictionaries() = runBlocking {
        addWeb("A", "https://a/%s")
        addWeb("B", "https://b/%s")
        addWeb("C", "https://c/%s")
        db.dictionaries().move(0, 2)
        assertEquals(listOf("B", "C", "A"), db.dictionaries().all().map { it.name })
        db.dictionaries().move(2, 0)
        assertEquals(listOf("A", "B", "C"), db.dictionaries().all().map { it.name })
    }

    @Test
    fun backupRoundTrip() = runBlocking {
        val web = addWeb("Weblio", "https://www.weblio.jp/content/%s")
        // An EPWING dictionary whose book is not present must survive too.
        val bookId = db.books().insert(com.aokabi.android.droidwing.data.db.BookEntity(path = "/sdcard/EIJIRO", appendixPath = null))
        val epwing = db.dictionaries().insert(
            DictionaryEntity(type = DictionaryType.Epwing, name = "Eijiro", sortOrder = 1, bookId = bookId, subbook = 0),
        )
        val ref = ArticleRef.Epwing(epwing, EbPosition(10, 20), EbPosition(30, 40))
        articles.recordView(ref, Heading.decode("apple\u001bNa121"))
        articles.setNote(ref, Heading.of("apple"), "my note")
        articles.setBookmarked(ArticleRef.Web(web, "test"), Heading.of("test"), true)
        settings.update { it.copy(textZoom = 150, dictionaryFolders = setOf("/sdcard/Dict")) }

        val out = ByteArrayOutputStream()
        backup.export(out)

        // Wipe and restore.
        db.clearAllTables()
        settings.update { Settings() }
        backup.import(ByteArrayInputStream(out.toByteArray()))

        val dicts = db.dictionaries().all()
        assertEquals(listOf("Weblio", "Eijiro"), dicts.map { it.name })
        val restored = db.articles().all().associateBy { it.query }
        assertEquals("my note", restored[""]!!.note)
        assertEquals("apple\u001bNa121", restored[""]!!.title)
        assertEquals(30, restored[""]!!.textPage)
        assertTrue(restored["test"]!!.bookmarked)
        assertEquals(150, settings.current().textZoom)
        assertEquals(setOf("/sdcard/Dict"), settings.current().dictionaryFolders)
    }

    @Test
    fun newDatabaseStartsWithWikipedia() = runBlocking {
        val seeded = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .addCallback(AppDatabase.seedCallback(context))
            .allowMainThreadQueries()
            .build()
        try {
            val dicts = seeded.dictionaries().all()
            assertEquals(1, dicts.size)
            assertEquals(DictionaryType.Web, dicts[0].type)
            assertEquals("https://en.wikipedia.org/w/index.php?search=%s", dicts[0].urlTemplate)
        } finally {
            seeded.close()
        }
    }
}
