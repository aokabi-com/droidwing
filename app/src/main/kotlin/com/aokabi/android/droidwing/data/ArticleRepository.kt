package com.aokabi.android.droidwing.data

import com.aokabi.android.droidwing.data.db.ArticleDao
import com.aokabi.android.droidwing.data.db.ArticleEntity
import com.aokabi.android.droidwing.eb.Heading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** History, bookmarks and notes. */
class ArticleRepository(
    private val dao: ArticleDao,
    private val library: DictionaryLibrary,
) {
    val bookmarks: Flow<List<ArticleItem>> = dao.observeBookmarks().toItems()
    val recent: Flow<List<ArticleItem>> = dao.observeRecent(MAX_HISTORY).toItems()
    val mostViewed: Flow<List<ArticleItem>> = dao.observeMostViewed(MAX_HISTORY).toItems()

    private fun Flow<List<ArticleEntity>>.toItems(): Flow<List<ArticleItem>> =
        combine(this, library.dictionaries) { articles, dicts ->
            val byId = dicts.associateBy { it.id }
            articles.mapNotNull { a ->
                val dict = byId[a.dictionaryId] ?: return@mapNotNull null
                ArticleItem(a.toRef(dict.entity.type), Heading.decode(a.title), dict.entity.name)
            }
        }

    fun observe(ref: ArticleRef): Flow<ArticleEntity?> = when (ref) {
        is ArticleRef.Epwing -> dao.observe(ref.dictionaryId, ref.heading.page, ref.heading.offset, "")
        is ArticleRef.Web -> dao.observe(ref.dictionaryId, 0, 0, ref.query)
    }

    private suspend fun find(ref: ArticleRef): ArticleEntity? = when (ref) {
        is ArticleRef.Epwing -> dao.find(ref.dictionaryId, ref.heading.page, ref.heading.offset, "")
        is ArticleRef.Web -> dao.find(ref.dictionaryId, 0, 0, ref.query)
    }

    private fun newEntity(ref: ArticleRef, title: Heading): ArticleEntity = when (ref) {
        is ArticleRef.Epwing -> ArticleEntity(
            dictionaryId = ref.dictionaryId,
            headingPage = ref.heading.page,
            headingOffset = ref.heading.offset,
            textPage = ref.text.page,
            textOffset = ref.text.offset,
            title = title.encode(),
        )
        is ArticleRef.Web -> ArticleEntity(dictionaryId = ref.dictionaryId, query = ref.query, title = ref.query)
    }

    private suspend fun upsert(ref: ArticleRef, title: Heading, change: (ArticleEntity) -> ArticleEntity) {
        val existing = find(ref)
        if (existing == null) {
            dao.insert(change(newEntity(ref, title)))
        } else {
            dao.update(change(existing))
        }
    }

    suspend fun recordView(ref: ArticleRef, title: Heading, now: Long = System.currentTimeMillis()) {
        upsert(ref, title) { it.copy(viewCount = it.viewCount + 1, lastViewedAt = now) }
        dao.trimHistory(MAX_HISTORY)
    }

    suspend fun setBookmarked(ref: ArticleRef, title: Heading, bookmarked: Boolean) {
        upsert(ref, title) {
            it.copy(bookmarked = bookmarked, bookmarkedAt = if (bookmarked) System.currentTimeMillis() else 0)
        }
        dao.deleteUnused()
    }

    suspend fun setNote(ref: ArticleRef, title: Heading, note: String?) {
        upsert(ref, title) { it.copy(note = note?.takeIf { n -> n.isNotBlank() }) }
        dao.deleteUnused()
    }

    suspend fun removeFromHistory(ref: ArticleRef) {
        find(ref)?.let { dao.removeFromHistory(it.id) }
    }

    suspend fun clearHistory() = dao.clearHistory()

    companion object {
        const val MAX_HISTORY = 200
    }
}
