package com.aokabi.android.droidwing.data

import com.aokabi.android.droidwing.eb.EbBook
import java.io.File

/** Finds EPWING book directories under the given roots. */
object DictionaryScanner {
    private const val MAX_DEPTH = 6

    data class FoundBook(val dir: File, val appendix: File?)

    fun scan(roots: Collection<File>): List<FoundBook> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<FoundBook>()
        for (root in roots) {
            walk(root, 0) { dir ->
                val canonical = runCatching { dir.canonicalFile }.getOrDefault(dir)
                if (seen.add(canonical.path)) {
                    result += FoundBook(canonical, EbBook.findAppendix(canonical))
                }
            }
        }
        return result.sortedBy { it.dir.path }
    }

    private fun walk(dir: File, depth: Int, onBook: (File) -> Unit) {
        if (depth > MAX_DEPTH || !dir.isDirectory || isAppendixDir(dir)) return
        if (EbBook.isBookDirectory(dir)) {
            onBook(dir)
            return
        }
        dir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name }
            ?.forEach { walk(it, depth + 1, onBook) }
    }

    private fun isAppendixDir(dir: File) = dir.name.endsWith("_appendix", ignoreCase = true)
}
