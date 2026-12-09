package com.aokabi.android.droidwing.eb

/** Raw JNI bindings to libeb. Use [EbBook] instead of calling these directly. */
internal object EbNative {
    const val ARTICLE_FLAG_INLINE_IMAGES = 0x1
    const val ARTICLE_FLAG_SKIP_HEADING = 0x2

    const val CHARCODE_ISO8859_1 = 1
    const val CHARCODE_JISX0208 = 2
    const val CHARCODE_JISX0208_GB2312 = 3

    init {
        System.loadLibrary("ebjni")
        check(initialize()) { "Failed to initialize libeb" }
    }

    @JvmStatic external fun initialize(): Boolean

    @JvmStatic external fun openBook(path: String): Long
    @JvmStatic external fun closeBook(book: Long)
    @JvmStatic external fun openAppendix(path: String): Long
    @JvmStatic external fun closeAppendix(appendix: Long)

    @JvmStatic external fun characterCode(book: Long): Int
    @JvmStatic external fun subbookList(book: Long): IntArray
    @JvmStatic external fun subbookTitle(book: Long, subbook: Int): ByteArray?
    @JvmStatic external fun searchMethods(book: Long, subbook: Int): Int

    @JvmStatic external fun search(
        book: Long, subbook: Int, query: ByteArray, mode: Int, maxHits: Int,
    ): IntArray?

    @JvmStatic external fun readHeading(
        book: Long, subbook: Int, appendix: Long, page: Int, offset: Int,
    ): ByteArray?

    @JvmStatic external fun readArticleHtml(
        book: Long, subbook: Int, appendix: Long,
        headingPage: Int, headingOffset: Int, textPage: Int, textOffset: Int, flags: Int,
    ): ByteArray?

    @JvmStatic external fun readFontBitmap(book: Long, subbook: Int, wide: Boolean, code: Int): ByteArray?
    @JvmStatic external fun readColorGraphic(book: Long, subbook: Int, page: Int, offset: Int): ByteArray?
    @JvmStatic external fun readMonoGraphic(
        book: Long, subbook: Int, page: Int, offset: Int, width: Int, height: Int,
    ): ByteArray?
    @JvmStatic external fun readWave(
        book: Long, subbook: Int, startPage: Int, startOffset: Int, endPage: Int, endOffset: Int,
    ): ByteArray?
    @JvmStatic external fun moviePath(book: Long, subbook: Int, codes: IntArray): String?
}
