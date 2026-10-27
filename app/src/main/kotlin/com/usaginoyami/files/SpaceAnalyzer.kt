package com.usaginoyami.files

import java.io.File
import java.util.PriorityQueue

/** Mede quanto cada pasta ocupa e quais são os maiores arquivos (Kotlin puro, testável na JVM). */
object SpaceAnalyzer {

    class Report(
        val root: File,
        private val sizes: Map<File, Long>,
        private val children: Map<File, List<File>>,
        val biggestFiles: List<Pair<File, Long>>,
        val fileCount: Int,
    ) {
        val total: Long get() = sizes[root] ?: 0L

        fun sizeOf(dir: File): Long = sizes[dir] ?: 0L

        /** Subpastas diretas de [dir], da maior para a menor. */
        fun subfolders(dir: File): List<Pair<File, Long>> =
            (children[dir] ?: emptyList()).map { it to (sizes[it] ?: 0L) }.sortedByDescending { it.second }

        /** Bytes de arquivos soltos direto em [dir] (fora das subpastas). */
        fun looseBytes(dir: File): Long = sizeOf(dir) - subfolders(dir).sumOf { it.second }
    }

    /** Devolve null se for cancelado. */
    fun scan(
        root: File,
        topN: Int = 50,
        skipDir: (File) -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
        onProgress: (Int) -> Unit = {},
    ): Report? {
        val sizes = HashMap<File, Long>()
        val children = HashMap<File, MutableList<File>>()
        val top = PriorityQueue<Pair<File, Long>>(compareBy<Pair<File, Long>> { it.second })
        var seen = 0
        sizes[root] = 0L

        val walk = root.walkTopDown().onEnter { it == root || (!skipDir(it) && !it.isLink()) }
        for (f in walk) {
            if (isCancelled()) return null
            if (f == root) continue
            if (f.isDirectory) {
                sizes.putIfAbsent(f, 0L)
                f.parentFile?.let { children.getOrPut(it) { ArrayList() }.add(f) }
                continue
            }
            val len = f.length()
            var d = f.parentFile
            while (d != null) {
                sizes[d] = (sizes[d] ?: 0L) + len
                if (d == root) break
                d = d.parentFile
            }
            if (topN > 0) {
                if (top.size < topN) {
                    top.add(f to len)
                } else if (len > top.peek().second) {
                    top.poll()
                    top.add(f to len)
                }
            }
            seen++
            if (seen % 500 == 0) onProgress(seen)
        }
        onProgress(seen)
        return Report(root, sizes, children, top.sortedByDescending { it.second }, seen)
    }
}
