package com.aokabi.android.droidwing.data

import com.aokabi.android.droidwing.data.db.DictionaryEntity
import com.aokabi.android.droidwing.data.db.DictionaryType
import com.aokabi.android.droidwing.data.db.HttpMethod
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsTest {
    @Test
    fun urlTemplateEncodesQuery() {
        assertEquals(
            "https://www.weblio.jp/content/%E8%BE%9E%E6%9B%B8",
            expandUrlTemplate("https://www.weblio.jp/content/%s", "辞書"),
        )
        assertEquals(
            "https://example.com/?q=a%20b%26c",
            expandUrlTemplate("https://example.com/?q=%s", "a b&c"),
        )
    }

    @Test
    fun headersAreParsedPerLine() {
        assertEquals(
            mapOf("Accept-Language" to "ja", "X-Token" to "a:b"),
            parseHeaders("Accept-Language: ja\n\n: no name\nnot a header\n X-Token : a:b "),
        )
    }

    @Test
    fun postSendsFormBodyWithoutHeaders() {
        val dict = DictionaryEntity(
            type = DictionaryType.Web, name = "x", sortOrder = 0,
            urlTemplate = "https://example.com/search", httpMethod = HttpMethod.Post,
            httpHeaders = "X-Token: t", httpBody = "q=%s&lang=ja",
        )
        assertEquals(
            WebRequest("https://example.com/search", postBody = "q=a%20b&lang=ja"),
            dict.webRequest("a b"),
        )
    }
}
