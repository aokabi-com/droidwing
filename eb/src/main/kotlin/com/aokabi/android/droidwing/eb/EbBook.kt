package com.aokabi.android.droidwing.eb

import java.io.Closeable
import java.io.File
import java.nio.charset.Charset

enum class SearchMode(internal val code: Int) {
    StartsWith(0),
    EndsWith(1),
    Exact(2),
}

data class EbPosition(val page: Int, val offset: Int)

data class EbHit(val heading: EbPosition, val text: EbPosition)

/** 1 bit per pixel, MSB first, each row padded to a whole byte. */
class FontBitmap(val width: Int, val height: Int, val bits: ByteArray) {
    private val stride = (width + 7) / 8

    fun isSet(x: Int, y: Int): Boolean =
        bits[y * stride + x / 8].toInt() and (0x80 ushr (x % 8)) != 0
}

/** A heading split into plain text and external characters (gaiji). */
data class Heading(val segments: List<Segment>) {
    sealed interface Segment
    data class Text(val text: String) : Segment
    data class Gaiji(val wide: Boolean, val code: Int) : Segment

    /** Text with gaiji replaced by U+FFFD; used for sorting, history and accessibility. */
    val plainText: String
        get() = segments.joinToString("") {
            when (it) {
                is Text -> it.text
                is Gaiji -> "\uFFFD"
            }
        }

    /** Inverse of [decode]; used to persist headings with their gaiji. */
    fun encode(): String = segments.joinToString("") {
        when (it) {
            is Text -> it.text
            is Gaiji -> "%c%c%04x".format(MARKER, if (it.wide) 'W' else 'N', it.code)
        }
    }

    companion object {
        private const val MARKER = '\u001b'

        fun of(text: String): Heading = Heading(listOf(Text(text)))

        /** Parses text where gaiji are written as ESC + 'N'/'W' + 4 hex digits. */
        fun decode(raw: String): Heading {
            val segments = mutableListOf<Segment>()
            val text = StringBuilder()
            var i = 0
            while (i < raw.length) {
                val c = raw[i]
                if (c == MARKER && i + 5 < raw.length && (raw[i + 1] == 'N' || raw[i + 1] == 'W')) {
                    val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                    if (code != null) {
                        if (text.isNotEmpty()) {
                            segments += Text(text.toString())
                            text.clear()
                        }
                        segments += Gaiji(wide = raw[i + 1] == 'W', code = code)
                        i += 6
                        continue
                    }
                }
                text.append(c)
                i++
            }
            if (text.isNotEmpty()) segments += Text(text.toString())
            return Heading(segments)
        }
    }
}

/**
 * An EPWING / EB book bound to a directory that contains a CATALOG(S) file.
 *
 * libeb is single-threaded; calls are serialized in native code, but callers
 * should still avoid issuing them from the main thread.
 */
class EbBook private constructor(
    val path: String,
    val appendixPath: String?,
    private var handle: Long,
    private var appendixHandle: Long,
) : Closeable {

    private val charset: Charset = when (EbNative.characterCode(handle)) {
        EbNative.CHARCODE_ISO8859_1 -> Charsets.ISO_8859_1
        else -> EUC_JP
    }

    val subbooks: List<Int> = EbNative.subbookList(handle).toList()

    fun subbookTitle(subbook: Int): String =
        EbNative.subbookTitle(checkOpen(), subbook)?.toString(charset)?.trim().orEmpty()

    fun searchModes(subbook: Int): Set<SearchMode> {
        val mask = EbNative.searchMethods(checkOpen(), subbook)
        return SearchMode.entries.filterTo(mutableSetOf()) { mask and (1 shl it.code) != 0 }
    }

    fun search(subbook: Int, query: String, mode: SearchMode, maxHits: Int): List<EbHit> {
        if (query.isBlank() || maxHits <= 0) return emptyList()
        val encoded = query.toByteArray(charset)
        val values = EbNative.search(checkOpen(), subbook, encoded, mode.code, maxHits) ?: return emptyList()
        return (values.indices step 4).map {
            EbHit(EbPosition(values[it], values[it + 1]), EbPosition(values[it + 2], values[it + 3]))
        }
    }

    fun readHeading(subbook: Int, position: EbPosition): Heading? =
        EbNative.readHeading(checkOpen(), subbook, appendixHandle, position.page, position.offset)
            ?.let { Heading.decode(it.toString(Charsets.UTF_8)) }

    /**
     * Returns the entry as an HTML fragment. [heading] may be null to render
     * only the text (e.g. for the target of a cross reference).
     */
    fun readArticleHtml(
        subbook: Int,
        heading: EbPosition?,
        text: EbPosition,
        inlineImages: Boolean,
    ): String? {
        var flags = 0
        if (inlineImages) flags = flags or EbNative.ARTICLE_FLAG_INLINE_IMAGES
        if (heading == null) flags = flags or EbNative.ARTICLE_FLAG_SKIP_HEADING
        return EbNative.readArticleHtml(
            checkOpen(), subbook, appendixHandle,
            heading?.page ?: 0, heading?.offset ?: 0, text.page, text.offset, flags,
        )?.toString(Charsets.UTF_8)
    }

    fun fontBitmap(subbook: Int, wide: Boolean, code: Int): FontBitmap? =
        EbNative.readFontBitmap(checkOpen(), subbook, wide, code)?.let {
            FontBitmap(it[0].toInt() and 0xff, it[1].toInt() and 0xff, it.copyOfRange(2, it.size))
        }

    fun colorGraphic(subbook: Int, position: EbPosition): ByteArray? =
        EbNative.readColorGraphic(checkOpen(), subbook, position.page, position.offset)

    fun monoGraphic(subbook: Int, position: EbPosition, width: Int, height: Int): ByteArray? =
        EbNative.readMonoGraphic(checkOpen(), subbook, position.page, position.offset, width, height)

    fun wave(subbook: Int, start: EbPosition, end: EbPosition): ByteArray? =
        EbNative.readWave(checkOpen(), subbook, start.page, start.offset, end.page, end.offset)

    fun moviePath(subbook: Int, codes: IntArray): String? =
        EbNative.moviePath(checkOpen(), subbook, codes)

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            EbNative.closeBook(handle)
            handle = 0
        }
        if (appendixHandle != 0L) {
            EbNative.closeAppendix(appendixHandle)
            appendixHandle = 0
        }
    }

    private fun checkOpen(): Long {
        val h = handle
        check(h != 0L) { "EbBook is closed: $path" }
        return h
    }

    companion object {
        private val EUC_JP: Charset = Charset.forName("EUC-JP")

        private val CATALOG_NAMES = setOf("catalog", "catalogs", "catalog.ebz", "catalogs.ebz")

        /** True if [dir] directly contains a CATALOG(S) file. */
        fun isBookDirectory(dir: File): Boolean =
            dir.list()?.any { it.lowercase() in CATALOG_NAMES } == true

        /** Appendix directory convention used since DroidWing 0.9: `<book>_appendix`. */
        fun findAppendix(bookDir: File): File? =
            File(bookDir.path + "_appendix").takeIf { isBookDirectory(it) }

        /** Opens the book at [path]. Returns null if it is not a readable EB book. */
        fun open(path: String, appendixPath: String? = null): EbBook? {
            val handle = EbNative.openBook(path)
            if (handle == 0L) return null
            val appendix = appendixPath?.let { EbNative.openAppendix(it) } ?: 0L
            return EbBook(path, appendixPath?.takeIf { appendix != 0L }, handle, appendix)
        }
    }
}
