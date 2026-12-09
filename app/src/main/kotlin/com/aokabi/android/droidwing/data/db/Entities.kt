package com.aokabi.android.droidwing.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A directory containing an EPWING CATALOG(S) file. */
@Entity(
    tableName = "books",
    indices = [Index(value = ["path"], unique = true)],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val path: String,
    val appendixPath: String?,
)

enum class DictionaryType { Epwing, Web }

/** Methods a WebView can load a page with. */
enum class HttpMethod { Get, Post }

/**
 * A searchable dictionary: either a subbook of an EPWING book or a web
 * dictionary given by a URL template containing `%s`. A web dictionary may
 * instead POST [httpBody] (also a template), or send [httpHeaders] with a GET.
 */
@Entity(
    tableName = "dictionaries",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId", "subbook"], unique = true),
    ],
)
data class DictionaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: DictionaryType,
    val name: String,
    val enabled: Boolean = true,
    val sortOrder: Int,
    val maxHits: Int = DEFAULT_MAX_HITS,
    val bookId: Long? = null,
    val subbook: Int? = null,
    val urlTemplate: String? = null,
    val openExternally: Boolean = false,
    @ColumnInfo(defaultValue = "Get") val httpMethod: HttpMethod = HttpMethod.Get,
    /** One `Name: value` per line; only sent with GET (WebView cannot add headers to a POST). */
    val httpHeaders: String? = null,
    /** Form-encoded body template for POST. */
    val httpBody: String? = null,
) {
    companion object {
        const val DEFAULT_MAX_HITS = 20
    }
}

/**
 * An entry the user has viewed or bookmarked. For EPWING entries [query] is
 * empty; for web entries the positions are zero.
 */
@Entity(
    tableName = "articles",
    foreignKeys = [
        ForeignKey(
            entity = DictionaryEntity::class,
            parentColumns = ["id"],
            childColumns = ["dictionaryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["dictionaryId", "headingPage", "headingOffset", "query"], unique = true),
        Index(value = ["lastViewedAt"]),
    ],
)
data class ArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dictionaryId: Long,
    val headingPage: Int = 0,
    val headingOffset: Int = 0,
    val textPage: Int = 0,
    val textOffset: Int = 0,
    val query: String = "",
    /** Heading in [com.aokabi.android.droidwing.eb.Heading.encode] form. */
    val title: String,
    val viewCount: Int = 0,
    val lastViewedAt: Long = 0,
    val bookmarked: Boolean = false,
    val bookmarkedAt: Long = 0,
    val note: String? = null,
)
