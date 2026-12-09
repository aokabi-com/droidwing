package com.aokabi.android.droidwing.data

import android.util.Log
import androidx.room.withTransaction
import com.aokabi.android.droidwing.data.db.AppDatabase
import com.aokabi.android.droidwing.data.db.BookEntity
import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.eb.EbBook
import com.aokabi.android.droidwing.eb.EbHit
import com.aokabi.android.droidwing.eb.EbPosition
import com.aokabi.android.droidwing.eb.FontBitmap
import com.aokabi.android.droidwing.eb.Heading
import com.aokabi.android.droidwing.eb.SearchMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Owns the opened EPWING books and the dictionary list.
 *
 * libeb is not thread safe, so every call into an [EbBook] runs on
 * [ebDispatcher], a single background thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DictionaryLibrary(
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val defaultFolder: File,
    scope: CoroutineScope,
) {
    val ebDispatcher = kotlinx.coroutines.Dispatchers.IO.limitedParallelism(1)

    private data class OpenBook(val entity: BookEntity, val book: EbBook, val modes: Map<Int, Set<SearchMode>>)

    private val openBooks = ConcurrentHashMap<Long, OpenBook>()
    private val openBooksState = MutableStateFlow<Map<Long, OpenBook>>(emptyMap())
    private val refreshLock = Mutex()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    val dictionaries: StateFlow<List<DictionaryInfo>> =
        combine(db.dictionaries().observeAll(), openBooksState) { entities, books ->
            entities.map { entity -> toInfo(entity, books) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private fun toInfo(entity: DictionaryEntity, books: Map<Long, OpenBook>): DictionaryInfo =
        when (entity.type) {
            DictionaryType.Web -> DictionaryInfo(
                entity, available = true, location = entity.urlTemplate.orEmpty(),
                searchModes = SearchMode.entries.toSet(),
            )
            DictionaryType.Epwing -> {
                val open = entity.bookId?.let { books[it] }
                DictionaryInfo(
                    entity,
                    available = open != null,
                    location = open?.entity?.path.orEmpty(),
                    searchModes = open?.modes?.get(entity.subbook).orEmpty(),
                )
            }
        }

    /** Folders that are scanned for books: app storage plus user-added ones. */
    suspend fun scanRoots(): List<File> =
        listOf(defaultFolder) + settings.current().dictionaryFolders.map(::File)

    /**
     * Scans the dictionary folders, opens newly found books and registers
     * their subbooks. Books that disappeared are closed but kept in the
     * database so that bookmarks survive a temporarily missing SD card.
     */
    suspend fun refresh() = refreshLock.withLock {
        _scanning.value = true
        try {
            defaultFolder.mkdirs()
            val found = withContext(kotlinx.coroutines.Dispatchers.IO) { DictionaryScanner.scan(scanRoots()) }
            val bookDao = db.books()
            val dictDao = db.dictionaries()
            val foundPaths = found.map { it.dir.path }.toSet()

            for (f in found) {
                val appendix = f.appendix?.path
                var entity = bookDao.findByPath(f.dir.path)
                if (entity == null) {
                    entity = BookEntity(path = f.dir.path, appendixPath = appendix)
                    entity = entity.copy(id = bookDao.insert(entity))
                } else if (entity.appendixPath != appendix) {
                    entity = entity.copy(appendixPath = appendix)
                    bookDao.update(entity)
                    close(entity.id)
                }
                val open = openBooks[entity.id] ?: open(entity) ?: continue
                for (subbook in open.book.subbooks) {
                    if (dictDao.findSubbook(entity.id, subbook) == null) {
                        // Titles often use full-width alphanumerics ("Ｖｅｒ．１２４").
                        val title = withContext(ebDispatcher) {
                            Normalizer.normalize(open.book.subbookTitle(subbook), Normalizer.Form.NFKC)
                        }
                        // Keep new books ahead of web dictionaries such as the
                        // default Wikipedia, so they don't push real entries down.
                        db.withTransaction {
                            val order = dictDao.nextEpwingSortOrder()
                            dictDao.shiftSortOrders(order)
                            dictDao.insert(
                                DictionaryEntity(
                                    type = DictionaryType.Epwing,
                                    name = title.ifEmpty { File(entity.path).name },
                                    sortOrder = order,
                                    bookId = entity.id,
                                    subbook = subbook,
                                ),
                            )
                        }
                    }
                }
            }

            // Re-open known books outside the scanned folders (e.g. added
            // before a folder was removed) and close missing ones.
            for (entity in bookDao.all()) {
                if (entity.path in foundPaths) continue
                if (EbBook.isBookDirectory(File(entity.path))) {
                    if (openBooks[entity.id] == null) open(entity)
                } else {
                    close(entity.id)
                }
            }
        } finally {
            _scanning.value = false
        }
    }

    private suspend fun open(entity: BookEntity): OpenBook? = withContext(ebDispatcher) {
        val book = EbBook.open(entity.path, entity.appendixPath)
        if (book == null) {
            Log.w(TAG, "Cannot open ${entity.path}")
            return@withContext null
        }
        val modes = book.subbooks.associateWith { book.searchModes(it) }
        OpenBook(entity, book, modes).also {
            openBooks[entity.id] = it
            publish()
        }
    }

    private suspend fun close(bookId: Long) = withContext(ebDispatcher) {
        openBooks.remove(bookId)?.book?.close()
        publish()
    }

    private fun publish() {
        openBooksState.update { HashMap(openBooks) }
    }

    /** Deletes a dictionary. Deleting the last subbook of a book forgets the book. */
    suspend fun deleteDictionary(id: Long) {
        val entity = db.dictionaries().get(id) ?: return
        db.dictionaries().delete(id)
        val bookId = entity.bookId ?: return
        val remaining = db.dictionaries().all().any { it.bookId == bookId }
        if (!remaining) {
            close(bookId)
            db.books().all().firstOrNull { it.id == bookId }?.let { db.books().delete(it) }
        }
    }

    private fun bookFor(dictionary: DictionaryInfo): Pair<EbBook, Int>? {
        val entity = dictionary.entity
        val open = entity.bookId?.let { openBooks[it] } ?: return null
        return open.book to (entity.subbook ?: return null)
    }

    private fun bookFor(dictionaryId: Long): Pair<EbBook, Int>? =
        dictionaries.value.firstOrNull { it.id == dictionaryId }?.let(::bookFor)

    /**
     * Searches all enabled dictionaries in order. Web dictionaries produce a
     * single entry for the query. Cancellation is honored between dictionaries.
     */
    suspend fun search(query: String, mode: SearchMode, maxHitsOverride: Int): List<ArticleItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val dicts = dictionaries.value.filter { it.entity.enabled && it.available }
        return withContext(ebDispatcher) {
            val results = mutableListOf<ArticleItem>()
            for (dict in dicts) {
                coroutineContext.ensureActive()
                if (dict.isWeb) {
                    results += ArticleItem(ArticleRef.Web(dict.id, trimmed), Heading.of(trimmed), dict.entity.name)
                    continue
                }
                if (mode !in dict.searchModes) continue
                val (book, subbook) = bookFor(dict) ?: continue
                val maxHits = if (maxHitsOverride > 0) maxHitsOverride else dict.entity.maxHits
                val hits = runCatching { book.search(subbook, trimmed, mode, maxHits) }
                    .onFailure { Log.e(TAG, "search failed in ${dict.entity.name}", it) }
                    .getOrDefault(emptyList())
                    .distinctBy(EbHit::text)
                for (hit in hits) {
                    val heading = book.readHeading(subbook, hit.heading) ?: continue
                    results += ArticleItem(
                        ArticleRef.Epwing(dict.id, hit.heading, hit.text),
                        heading,
                        dict.entity.name,
                    )
                }
            }
            results
        }
    }

    suspend fun heading(ref: ArticleRef.Epwing): Heading? = withContext(ebDispatcher) {
        val (book, subbook) = bookFor(ref.dictionaryId) ?: return@withContext null
        book.readHeading(subbook, ref.heading)
    }

    /** Returns the entry as an HTML fragment, or null if the book is unavailable. */
    suspend fun articleHtml(
        dictionaryId: Long,
        heading: EbPosition?,
        text: EbPosition,
        inlineImages: Boolean,
    ): String? = withContext(ebDispatcher) {
        val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
        book.readArticleHtml(subbook, heading, text, inlineImages)
    }

    suspend fun font(dictionaryId: Long, wide: Boolean, code: Int): FontBitmap? = withContext(ebDispatcher) {
        val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
        book.fontBitmap(subbook, wide, code)
    }

    suspend fun colorGraphic(dictionaryId: Long, position: EbPosition): ByteArray? = withContext(ebDispatcher) {
        val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
        book.colorGraphic(subbook, position)
    }

    suspend fun monoGraphic(dictionaryId: Long, position: EbPosition, width: Int, height: Int): ByteArray? =
        withContext(ebDispatcher) {
            val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
            book.monoGraphic(subbook, position, width, height)
        }

    suspend fun wave(dictionaryId: Long, start: EbPosition, end: EbPosition): ByteArray? =
        withContext(ebDispatcher) {
            val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
            book.wave(subbook, start, end)
        }

    suspend fun moviePath(dictionaryId: Long, codes: IntArray): String? = withContext(ebDispatcher) {
        val (book, subbook) = bookFor(dictionaryId) ?: return@withContext null
        book.moviePath(subbook, codes)
    }

    companion object {
        private const val TAG = "DictionaryLibrary"
    }
}
