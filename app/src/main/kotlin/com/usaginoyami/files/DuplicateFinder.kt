package com.usaginoyami.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

/** Acha arquivos idênticos: agrupa por tamanho, depois hash dos primeiros 64 KB, depois hash completo. */
object DuplicateFinder {

    private const val QUICK_BYTES = 64L * 1024

    data class Group(val size: Long, val files: List<File>) {
        /** Espaço que dá pra liberar mantendo uma cópia. */
        val wasted: Long get() = size * (files.size - 1)
    }

    fun find(
        root: File,
        minSize: Long = 1,
        skipDir: (File) -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onProgress: (Int) -> Unit = {},
    ): List<Group> {
        val bySize = HashMap<Long, MutableList<File>>()
        var seen = 0
        val walk = root.walkTopDown().onEnter { it == root || (!skipDir(it) && !Files.isSymbolicLink(it.toPath())) }
        for (f in walk) {
            if (isCancelled()) return emptyList()
            if (!f.isFile) continue
            val len = f.length()
            if (len >= minSize) bySize.getOrPut(len) { ArrayList() }.add(f)
            seen++
            if (seen % 200 == 0) onProgress(seen)
        }
        onProgress(seen)

        val result = ArrayList<Group>()
        for ((size, files) in bySize) {
            if (files.size < 2) continue
            if (isCancelled()) return emptyList()
            val quick = files.mapNotNull { f -> hash(f, QUICK_BYTES)?.let { it to f } }.groupBy({ it.first }, { it.second })
            for (candidates in quick.values) {
                if (candidates.size < 2) continue
                val finalGroups: Collection<List<File>> =
                    if (size <= QUICK_BYTES) listOf(candidates)
                    else candidates.mapNotNull { f -> hash(f)?.let { it to f } }.groupBy({ it.first }, { it.second }).values
                for (g in finalGroups) {
                    if (g.size >= 2) result.add(Group(size, g.sortedBy { it.lastModified() }))
                }
            }
        }
        return result.sortedByDescending { it.wasted }
    }

    fun hash(file: File, limit: Long = Long.MAX_VALUE): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            var left = limit
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                left -= n
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: IOException) {
        null
    }
}
