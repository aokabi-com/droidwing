package com.aokabi.android.droidwing.data

import com.aokabi.android.droidwing.data.db.ArticleEntity
import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.data.db.HttpMethod
import com.aokabi.android.droidwing.eb.EbPosition
import com.aokabi.android.droidwing.eb.Heading
import com.aokabi.android.droidwing.eb.SearchMode

/** Identifies an entry independently of how it was found. */
sealed interface ArticleRef {
    val dictionaryId: Long

    data class Epwing(
        override val dictionaryId: Long,
        val heading: EbPosition,
        val text: EbPosition,
    ) : ArticleRef

    data class Web(
        override val dictionaryId: Long,
        val query: String,
    ) : ArticleRef
}

/** An entry shown in a list (search results, bookmarks, history). */
data class ArticleItem(
    val ref: ArticleRef,
    val title: Heading,
    val dictionaryName: String,
)

data class DictionaryInfo(
    val entity: DictionaryEntity,
    /** False when the book is missing (e.g. storage removed). Always true for web. */
    val available: Boolean,
    /** Book path or URL template. */
    val location: String,
    val searchModes: Set<SearchMode>,
) {
    val id: Long get() = entity.id
    val isWeb: Boolean get() = entity.type == DictionaryType.Web
}

fun ArticleEntity.toRef(type: DictionaryType): ArticleRef = when (type) {
    DictionaryType.Epwing -> ArticleRef.Epwing(
        dictionaryId,
        EbPosition(headingPage, headingOffset),
        EbPosition(textPage, textOffset),
    )
    DictionaryType.Web -> ArticleRef.Web(dictionaryId, query)
}

/** What a web dictionary loads for a query; [postBody] is non-null for POST. */
data class WebRequest(val url: String, val headers: Map<String, String> = emptyMap(), val postBody: String? = null)

fun DictionaryEntity.webRequest(query: String): WebRequest {
    val url = expandUrlTemplate(urlTemplate.orEmpty(), query)
    return when (httpMethod) {
        HttpMethod.Get -> WebRequest(url, headers = parseHeaders(httpHeaders))
        HttpMethod.Post -> WebRequest(url, postBody = expandUrlTemplate(httpBody.orEmpty(), query))
    }
}

/** True if the request cannot be handed to a browser as a plain link. */
val DictionaryEntity.usesAdvancedRequest: Boolean
    get() = httpMethod != HttpMethod.Get || !httpHeaders.isNullOrBlank()

/** Parses `Name: value` lines, skipping lines without a name. */
fun parseHeaders(text: String?): Map<String, String> =
    text.orEmpty().lines().mapNotNull { line ->
        val colon = line.indexOf(':')
        val name = if (colon > 0) line.substring(0, colon).trim() else ""
        if (name.isEmpty()) null else name to line.substring(colon + 1).trim()
    }.toMap()

/** Fills a URL template: `%s` is replaced by the URL-encoded query. */
fun expandUrlTemplate(template: String, query: String): String =
    template.replace("%s", java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20"))
