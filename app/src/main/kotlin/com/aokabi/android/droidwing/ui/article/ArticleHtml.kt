package com.aokabi.android.droidwing.ui.article

import com.aokabi.android.droidwing.eb.EbPosition

/**
 * Builds the page loaded into the article WebView and parses the relative
 * links the native renderer emits (see eb_jni.c).
 *
 * Pages are loaded with base URL `https://droidwing.invalid/d/<dictId>/`, so
 * `font/n/a121` resolves to a URL the WebView client can intercept.
 */
object ArticleHtml {
    const val HOST = "droidwing.invalid"

    fun baseUrl(dictionaryId: Long) = "https://$HOST/d/$dictionaryId/"

    data class Colors(
        val text: String,
        val background: String,
        val link: String,
        val keyword: String,
        val divider: String,
        val dark: Boolean,
    )

    fun page(fragment: String, colors: Colors, note: String?): String = buildString {
        append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
        append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        append("<style>").append(css(colors)).append("</style></head><body>")
        append(fragment)
        if (!note.isNullOrBlank()) {
            append("<aside class=\"note\">").append(escape(note).replace("\n", "<br>")).append("</aside>")
        }
        append("</body></html>")
    }

    private fun css(c: Colors) = """
        :root { color-scheme: ${if (c.dark) "dark" else "light"}; }
        html { -webkit-text-size-adjust: none; }
        body { margin: 12px 16px 48px; color: ${c.text}; background: ${c.background};
               font-family: sans-serif; line-height: 1.6; overflow-wrap: anywhere; }
        a { color: ${c.link}; text-decoration: none; }
        a:active { opacity: .6; }
        .heading { font-size: 1.25em; font-weight: bold; padding-bottom: 6px; margin-bottom: 10px;
                   border-bottom: 1px solid ${c.divider}; }
        .keyword { color: ${c.keyword}; }
        img.gaiji { height: 1em; vertical-align: -0.125em; ${if (c.dark) "filter: invert(1);" else ""} }
        img.graphic, img.mono { max-width: 100%; height: auto; display: block; margin: 8px 0; }
        ${if (c.dark) "img.mono { filter: invert(1); }" else ""}
        a.sound::before { content: "\25B6\FE0E\00A0"; }
        a.movie::before { content: "\1F3AC\00A0"; }
        .note { margin-top: 24px; padding: 12px; border-radius: 12px; border: 1px solid ${c.divider};
                white-space: normal; }
    """.trimIndent()

    fun escape(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                else -> append(ch)
            }
        }
    }

    /** A link or resource inside an article page. */
    sealed interface Target {
        val dictionaryId: Long

        data class Font(override val dictionaryId: Long, val wide: Boolean, val code: Int) : Target
        data class ColorGraphic(override val dictionaryId: Long, val jpeg: Boolean, val position: EbPosition) : Target
        data class MonoGraphic(
            override val dictionaryId: Long,
            val position: EbPosition,
            val width: Int,
            val height: Int,
        ) : Target
        data class Reference(override val dictionaryId: Long, val position: EbPosition) : Target
        data class Sound(override val dictionaryId: Long, val start: EbPosition, val end: EbPosition) : Target
        data class Movie(override val dictionaryId: Long, val codes: IntArray) : Target
    }

    /** Parses `https://droidwing.invalid/d/<id>/<kind>/...`; null for anything else. */
    fun parse(url: String): Target? {
        val prefix = "https://$HOST/d/"
        if (!url.startsWith(prefix)) return null
        val parts = url.removePrefix(prefix).substringBefore('?').split('/')
        val id = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val args = parts.drop(2)
        fun int(i: Int) = args.getOrNull(i)?.toIntOrNull()
        fun pos(i: Int): EbPosition? {
            return EbPosition(int(i) ?: return null, int(i + 1) ?: return null)
        }
        return when (parts.getOrNull(1)) {
            "font" -> {
                val code = args.getOrNull(1)?.toIntOrNull(16) ?: return null
                when (args.getOrNull(0)) {
                    "n" -> Target.Font(id, wide = false, code = code)
                    "w" -> Target.Font(id, wide = true, code = code)
                    else -> null
                }
            }
            "img" -> {
                val kind = args.getOrNull(0)
                val rest = args.drop(1)
                fun rint(i: Int) = rest.getOrNull(i)?.toIntOrNull()
                val position = EbPosition(rint(0) ?: return null, rint(1) ?: return null)
                when (kind) {
                    "bmp" -> Target.ColorGraphic(id, jpeg = false, position = position)
                    "jpeg" -> Target.ColorGraphic(id, jpeg = true, position = position)
                    "mono" -> Target.MonoGraphic(id, position, rint(2) ?: return null, rint(3) ?: return null)
                    else -> null
                }
            }
            "ref" -> Target.Reference(id, pos(0) ?: return null)
            "wave" -> Target.Sound(id, pos(0) ?: return null, pos(2) ?: return null)
            "mpeg" -> {
                val codes = (0 until 4).map { int(it) ?: return null }.toIntArray()
                Target.Movie(id, codes)
            }
            else -> null
        }
    }
}
