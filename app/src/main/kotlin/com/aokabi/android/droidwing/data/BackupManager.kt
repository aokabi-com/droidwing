package com.aokabi.android.droidwing.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.aokabi.android.droidwing.data.db.AppDatabase
import com.aokabi.android.droidwing.data.db.ArticleEntity
import com.aokabi.android.droidwing.data.db.BookEntity
import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.data.db.HttpMethod
import com.aokabi.android.droidwing.eb.EbPosition
import com.aokabi.android.droidwing.eb.SearchMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = 1,
    val settings: BackupSettings,
    val dictionaries: List<BackupDictionary>,
    val articles: List<BackupArticle>,
) {
    companion object {
        const val FORMAT = "droidwing-backup"
    }
}

@Serializable
data class BackupSettings(
    val searchMode: String,
    val maxHits: Int,
    val voiceSearchLanguage: String,
    val focusSearchOnStart: Boolean,
    val swipeBetweenEntries: Boolean,
    val inlineImages: Boolean,
    val textZoom: Int,
    val themeMode: String,
    val dictionaryFolders: List<String>,
)

/** Dictionaries are matched by book path + subbook, or by name for web dictionaries. */
@Serializable
data class BackupDictionary(
    val type: String,
    val name: String,
    val enabled: Boolean,
    val sortOrder: Int,
    val maxHits: Int,
    val bookPath: String? = null,
    val appendixPath: String? = null,
    val subbook: Int? = null,
    val urlTemplate: String? = null,
    val openExternally: Boolean = false,
    val httpMethod: String = HttpMethod.Get.name,
    val httpHeaders: String? = null,
    val httpBody: String? = null,
) {
    val key: String get() = if (type == DictionaryType.Web.name) "web:$name" else "epwing:$bookPath#$subbook"
}

@Serializable
data class BackupArticle(
    val dictionary: String,
    val headingPage: Int,
    val headingOffset: Int,
    val textPage: Int,
    val textOffset: Int,
    val query: String,
    val title: String,
    val viewCount: Int,
    val lastViewedAt: Long,
    val bookmarked: Boolean,
    val bookmarkedAt: Long,
    val note: String? = null,
)

class BackupManager(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val library: DictionaryLibrary,
    private val tempDir: File,
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun export(out: OutputStream) {
        out.write(json.encodeToString(BackupFile.serializer(), snapshot()).toByteArray(Charsets.UTF_8))
    }

    suspend fun snapshot(): BackupFile {
        val books = db.books().all().associateBy { it.id }
        val dictionaries = db.dictionaries().all()
        val backupDicts = dictionaries.map { d ->
            val book = d.bookId?.let { books[it] }
            BackupDictionary(
                type = d.type.name,
                name = d.name,
                enabled = d.enabled,
                sortOrder = d.sortOrder,
                maxHits = d.maxHits,
                bookPath = book?.path,
                appendixPath = book?.appendixPath,
                subbook = d.subbook,
                urlTemplate = d.urlTemplate,
                openExternally = d.openExternally,
                httpMethod = d.httpMethod.name,
                httpHeaders = d.httpHeaders,
                httpBody = d.httpBody,
            )
        }
        val keyById = dictionaries.zip(backupDicts).associate { (d, b) -> d.id to b.key }
        val articles = db.articles().all().mapNotNull { a ->
            BackupArticle(
                dictionary = keyById[a.dictionaryId] ?: return@mapNotNull null,
                headingPage = a.headingPage,
                headingOffset = a.headingOffset,
                textPage = a.textPage,
                textOffset = a.textOffset,
                query = a.query,
                title = a.title,
                viewCount = a.viewCount,
                lastViewedAt = a.lastViewedAt,
                bookmarked = a.bookmarked,
                bookmarkedAt = a.bookmarkedAt,
                note = a.note,
            )
        }
        val s = settings.current()
        return BackupFile(
            settings = BackupSettings(
                searchMode = s.searchMode.name,
                maxHits = s.maxHits,
                voiceSearchLanguage = s.voiceSearchLanguage,
                focusSearchOnStart = s.focusSearchOnStart,
                swipeBetweenEntries = s.swipeBetweenEntries,
                inlineImages = s.inlineImages,
                textZoom = s.textZoom,
                themeMode = s.themeMode.name,
                dictionaryFolders = s.dictionaryFolders.sorted(),
            ),
            dictionaries = backupDicts,
            articles = articles,
        )
    }

    /**
     * Restores a backup, replacing dictionaries, history and bookmarks.
     * Accepts this app's JSON backup or a database from DroidWing 0.9.
     */
    suspend fun import(input: InputStream) {
        val bytes = input.readBytes()
        if (bytes.size >= 16 && String(bytes, 0, 15, Charsets.US_ASCII) == "SQLite format 3") {
            restore(readLegacy(bytes))
        } else {
            restore(json.decodeFromString(BackupFile.serializer(), bytes.toString(Charsets.UTF_8)))
        }
    }

    suspend fun restore(backup: BackupFile) {
        require(backup.format == BackupFile.FORMAT) { "Not a DroidWing backup" }
        val bs = backup.settings
        settings.update { s ->
            s.copy(
                searchMode = SearchMode.entries.firstOrNull { it.name == bs.searchMode } ?: s.searchMode,
                maxHits = bs.maxHits,
                voiceSearchLanguage = bs.voiceSearchLanguage,
                focusSearchOnStart = bs.focusSearchOnStart,
                swipeBetweenEntries = bs.swipeBetweenEntries,
                inlineImages = bs.inlineImages,
                textZoom = bs.textZoom,
                themeMode = ThemeMode.entries.firstOrNull { it.name == bs.themeMode } ?: s.themeMode,
                dictionaryFolders = bs.dictionaryFolders.toSet(),
            )
        }

        db.withTransaction {
            val articleDao = db.articles()
            val dictDao = db.dictionaries()
            val bookDao = db.books()
            articleDao.deleteAll()

            val idByKey = mutableMapOf<String, Long>()
            for (d in backup.dictionaries) {
                val type = DictionaryType.entries.firstOrNull { it.name == d.type } ?: continue
                val existing: DictionaryEntity?
                var bookId: Long? = null
                if (type == DictionaryType.Web) {
                    if (d.urlTemplate == null) continue
                    existing = dictDao.findWeb(d.name)
                } else {
                    val path = d.bookPath ?: continue
                    val subbook = d.subbook ?: continue
                    val book = bookDao.findByPath(path)
                        ?: BookEntity(path = path, appendixPath = d.appendixPath).let { it.copy(id = bookDao.insert(it)) }
                    bookId = book.id
                    existing = dictDao.findSubbook(book.id, subbook)
                }
                val entity = DictionaryEntity(
                    id = existing?.id ?: 0,
                    type = type,
                    name = d.name,
                    enabled = d.enabled,
                    sortOrder = d.sortOrder,
                    maxHits = d.maxHits,
                    bookId = bookId,
                    subbook = d.subbook,
                    urlTemplate = d.urlTemplate,
                    openExternally = d.openExternally,
                    httpMethod = HttpMethod.entries.firstOrNull { it.name == d.httpMethod } ?: HttpMethod.Get,
                    httpHeaders = d.httpHeaders,
                    httpBody = d.httpBody,
                )
                idByKey[d.key] = if (existing != null) {
                    dictDao.update(entity)
                    existing.id
                } else {
                    dictDao.insert(entity)
                }
            }

            val articles = backup.articles.distinctBy {
                listOf(it.dictionary, it.headingPage, it.headingOffset, it.query)
            }
            for (a in articles) {
                val dictId = idByKey[a.dictionary] ?: continue
                articleDao.insert(
                    ArticleEntity(
                        dictionaryId = dictId,
                        headingPage = a.headingPage,
                        headingOffset = a.headingOffset,
                        textPage = a.textPage,
                        textOffset = a.textOffset,
                        query = a.query,
                        title = a.title,
                        viewCount = a.viewCount,
                        lastViewedAt = a.lastViewedAt,
                        bookmarked = a.bookmarked,
                        bookmarkedAt = a.bookmarkedAt,
                        note = a.note,
                    ),
                )
            }
        }

        library.refresh()
        fillMissingTitles()
    }

    /** Legacy backups do not store headings; read them from the books. */
    private suspend fun fillMissingTitles() {
        val types = db.dictionaries().all().associate { it.id to it.type }
        for (a in db.articles().all()) {
            if (a.title.isNotEmpty() || types[a.dictionaryId] != DictionaryType.Epwing) continue
            val ref = ArticleRef.Epwing(a.dictionaryId, EbPosition(a.headingPage, a.headingOffset), EbPosition(a.textPage, a.textOffset))
            val heading = library.heading(ref) ?: continue
            db.articles().update(a.copy(title = heading.encode()))
        }
    }

    /** Converts a DroidWing 0.9 database (droidwing.db / droidwing.backup). */
    private suspend fun readLegacy(bytes: ByteArray): BackupFile {
        tempDir.mkdirs()
        val file = File.createTempFile("legacy", ".db", tempDir)
        try {
            file.writeBytes(bytes)
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
                val books = mutableMapOf<Long, Pair<String, String?>>()
                old.rawQuery("SELECT _id, path, appendix FROM books", null).use { c ->
                    while (c.moveToNext()) books[c.getLong(0)] = c.getString(1) to c.getString(2)
                }
                val dicts = mutableMapOf<Long, BackupDictionary>()
                old.rawQuery(
                    "SELECT _id, dict_type, enable, search_order, name, max_hits, book_id, sub_book_code, uri, ext_browser FROM dicts",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val web = c.getInt(1) == 1
                        val book = books[c.getLong(6)]
                        if (!web && book == null) continue
                        dicts[c.getLong(0)] = BackupDictionary(
                            type = if (web) DictionaryType.Web.name else DictionaryType.Epwing.name,
                            name = c.getString(4).orEmpty(),
                            enabled = c.getInt(2) != 0,
                            sortOrder = c.getInt(3),
                            maxHits = c.getInt(5).takeIf { it > 0 } ?: DictionaryEntity.DEFAULT_MAX_HITS,
                            bookPath = book?.first,
                            appendixPath = book?.second,
                            subbook = if (web) null else c.getInt(7),
                            urlTemplate = if (web) c.getString(8) else null,
                            openExternally = web && !c.isNull(9) && c.getInt(9) != 0,
                        )
                    }
                }
                val articles = mutableListOf<BackupArticle>()
                old.rawQuery(
                    "SELECT dict_id, count, timestamp, bookmarked, heading_page, heading_offset, text_page, text_offset, query FROM articles",
                    null,
                ).use { c ->
                    while (c.moveToNext()) {
                        val dict = dicts[c.getLong(0)] ?: continue
                        val query = c.getString(8).orEmpty()
                        val bookmarked = c.getInt(3) != 0
                        articles += BackupArticle(
                            dictionary = dict.key,
                            headingPage = c.getInt(4),
                            headingOffset = c.getInt(5),
                            textPage = c.getInt(6),
                            textOffset = c.getInt(7),
                            query = query,
                            title = query,
                            viewCount = c.getInt(1),
                            lastViewedAt = c.getLong(2),
                            bookmarked = bookmarked,
                            bookmarkedAt = if (bookmarked) c.getLong(2) else 0,
                        )
                    }
                }
                val current = snapshot().settings
                return BackupFile(settings = current, dictionaries = dicts.values.toList(), articles = articles)
            }
        } finally {
            file.delete()
        }
    }
}
