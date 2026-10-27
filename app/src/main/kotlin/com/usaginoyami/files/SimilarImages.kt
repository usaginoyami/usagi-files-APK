package com.usaginoyami.files

import java.io.File

/** Agrupa imagens parecidas a partir de hashes perceptuais de 64 bits (dHash). Kotlin puro. */
object SimilarImages {

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /**
     * Junta quem tem distância ≤ [maxDistance] (direta ou por correntes de parecidas).
     * Cada grupo vem com a maior imagem (em bytes) primeiro, e só grupos com 2+.
     */
    fun cluster(items: List<Pair<File, Long>>, maxDistance: Int): List<List<File>> {
        val n = items.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var r = x
            while (parent[r] != r) r = parent[r]
            var c = x
            while (parent[c] != r) {
                val next = parent[c]
                parent[c] = r
                c = next
            }
            return r
        }
        for (i in 0 until n) {
            val hi = items[i].second
            for (j in i + 1 until n) {
                if (distance(hi, items[j].second) <= maxDistance) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[a] = b
                }
            }
        }
        val groups = HashMap<Int, MutableList<File>>()
        for (i in 0 until n) groups.getOrPut(find(i)) { ArrayList() }.add(items[i].first)
        return groups.values
            .filter { it.size >= 2 }
            .map { g -> g.sortedWith(compareByDescending<File> { it.length() }.thenBy { it.name.lowercase() }) }
            .sortedWith(compareByDescending<List<File>> { it.size }.thenBy { it.first().name.lowercase() })
    }
}
