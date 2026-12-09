package com.aokabi.android.droidwing.data

import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import com.aokabi.android.droidwing.eb.FontBitmap
import java.io.ByteArrayOutputStream

/**
 * Renders external characters (gaiji) as black-on-transparent bitmaps.
 * Callers tint them (Compose) or invert them with CSS (WebView) as needed.
 */
class GaijiCache(private val library: DictionaryLibrary) {
    private data class Key(val dictionaryId: Long, val wide: Boolean, val code: Int)

    private val bitmaps = LruCache<Key, Bitmap>(512)
    private val pngs = LruCache<Key, ByteArray>(512)

    suspend fun bitmap(dictionaryId: Long, wide: Boolean, code: Int): Bitmap? {
        val key = Key(dictionaryId, wide, code)
        bitmaps.get(key)?.let { return it }
        val font = library.font(dictionaryId, wide, code) ?: return null
        return toBitmap(font).also { bitmaps.put(key, it) }
    }

    suspend fun png(dictionaryId: Long, wide: Boolean, code: Int): ByteArray? {
        val key = Key(dictionaryId, wide, code)
        pngs.get(key)?.let { return it }
        val bitmap = bitmap(dictionaryId, wide, code) ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray().also { pngs.put(key, it) }
    }

    private fun toBitmap(font: FontBitmap): Bitmap {
        val pixels = IntArray(font.width * font.height) { i ->
            if (font.isSet(i % font.width, i / font.width)) Color.BLACK else Color.TRANSPARENT
        }
        return Bitmap.createBitmap(pixels, font.width, font.height, Bitmap.Config.ARGB_8888)
    }
}
