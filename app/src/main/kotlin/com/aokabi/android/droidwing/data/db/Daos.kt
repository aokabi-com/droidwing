package com.aokabi.android.droidwing.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books")
    suspend fun all(): List<BookEntity>

    @Query("SELECT * FROM books WHERE path = :path")
    suspend fun findByPath(path: String): BookEntity?

    @Insert
    suspend fun insert(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Delete
    suspend fun delete(book: BookEntity)
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM dictionaries ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<DictionaryEntity>>

    @Query("SELECT * FROM dictionaries ORDER BY sortOrder, id")
    suspend fun all(): List<DictionaryEntity>

    @Query("SELECT * FROM dictionaries WHERE id = :id")
    suspend fun get(id: Long): DictionaryEntity?

    @Query("SELECT * FROM dictionaries WHERE bookId = :bookId AND subbook = :subbook")
    suspend fun findSubbook(bookId: Long, subbook: Int): DictionaryEntity?

    @Query("SELECT * FROM dictionaries WHERE type = 'Web' AND name = :name LIMIT 1")
    suspend fun findWeb(name: String): DictionaryEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM dictionaries")
    suspend fun nextSortOrder(): Int

    /** The position just after the last EPWING dictionary, or the top if there is none. */
    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM dictionaries WHERE type = 'Epwing'")
    suspend fun nextEpwingSortOrder(): Int

    @Query("UPDATE dictionaries SET sortOrder = sortOrder + 1 WHERE sortOrder >= :from")
    suspend fun shiftSortOrders(from: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(dictionary: DictionaryEntity): Long

    @Update
    suspend fun update(dictionary: DictionaryEntity)

    @Update
    suspend fun updateAll(dictionaries: List<DictionaryEntity>)

    @Query("DELETE FROM dictionaries WHERE id = :id")
    suspend fun delete(id: Long)

    /** Moves the dictionary at [from] to [to] in the current order. */
    @Transaction
    suspend fun move(from: Int, to: Int) {
        val list = all().toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        updateAll(list.mapIndexed { i, d -> d.copy(sortOrder = i) })
    }
}

@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles WHERE bookmarked ORDER BY bookmarkedAt DESC")
    fun observeBookmarks(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE viewCount > 0 ORDER BY lastViewedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE viewCount > 0 ORDER BY viewCount DESC, lastViewedAt DESC LIMIT :limit")
    fun observeMostViewed(limit: Int): Flow<List<ArticleEntity>>

    @Query(
        "SELECT * FROM articles WHERE dictionaryId = :dictionaryId AND headingPage = :headingPage " +
            "AND headingOffset = :headingOffset AND query = :query",
    )
    suspend fun find(dictionaryId: Long, headingPage: Int, headingOffset: Int, query: String): ArticleEntity?

    @Query(
        "SELECT * FROM articles WHERE dictionaryId = :dictionaryId AND headingPage = :headingPage " +
            "AND headingOffset = :headingOffset AND query = :query",
    )
    fun observe(dictionaryId: Long, headingPage: Int, headingOffset: Int, query: String): Flow<ArticleEntity?>

    @Query("SELECT * FROM articles")
    suspend fun all(): List<ArticleEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(article: ArticleEntity): Long

    @Update
    suspend fun update(article: ArticleEntity)

    /** Removes the entry from history; it is deleted unless bookmarked or noted. */
    @Transaction
    suspend fun removeFromHistory(id: Long) {
        clearViews(id)
        deleteUnused()
    }

    @Transaction
    suspend fun clearHistory() {
        clearAllViews()
        deleteUnused()
    }

    /** Keeps at most [max] history entries that are not otherwise referenced. */
    @Query(
        "DELETE FROM articles WHERE NOT bookmarked AND note IS NULL AND id NOT IN " +
            "(SELECT id FROM articles ORDER BY lastViewedAt DESC LIMIT :max)",
    )
    suspend fun trimHistory(max: Int)

    @Query("UPDATE articles SET viewCount = 0, lastViewedAt = 0 WHERE id = :id")
    suspend fun clearViews(id: Long)

    @Query("UPDATE articles SET viewCount = 0, lastViewedAt = 0")
    suspend fun clearAllViews()

    @Query("DELETE FROM articles WHERE viewCount = 0 AND NOT bookmarked AND note IS NULL")
    suspend fun deleteUnused()

    @Query("DELETE FROM articles")
    suspend fun deleteAll()
}
