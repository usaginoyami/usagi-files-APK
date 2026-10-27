package com.usaginoyami.files

import java.io.File

/** Procura o que costuma ser lixo: cache, miniaturas, APKs, arquivos e pastas vazias (Kotlin puro). */
object Cleanup {

    enum class Category(val emoji: String, val title: String, val hint: String) {
        CACHE("🧹", "Cache e temporários", "Pastas .thumbnails, .cache, cache, tmp e arquivos .tmp"),
        APK("🤖", "APKs", "Instaladores que você provavelmente já instalou"),
        EMPTY_FILE("📄", "Arquivos vazios", "Arquivos com 0 bytes"),
        EMPTY_DIR("📁", "Pastas vazias", "Sem nada dentro (as pastas padrão do Android ficam de fora)"),
    }

    data class Found(val category: Category, val items: List<File>, val bytes: Long)

    private val cacheDirNames = setOf(".thumbnails", ".cache", "cache", ".tmp", "tmp")

    /** Pastas que o Android/apps esperam que existam, mesmo vazias. */
    private val protectedDirNames = setOf(
        "android", "dcim", "download", "pictures", "movies", "music", "documents",
        "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings", "screenshots",
    )

    fun scan(
        root: File,
        isCancelled: () -> Boolean = { false },
        onProgress: (Int) -> Unit = {},
    ): Map<Category, Found>? {
        val items = Category.entries.associateWith { ArrayList<File>() }
        val bytes = Category.entries.associateWith { 0L }.toMutableMap()
        var seen = 0
        var cancelled = false

        fun walk(dir: File) {
            val children = dir.listFiles() ?: return
            for (c in children) {
                if (cancelled || isCancelled()) {
                    cancelled = true
                    return
                }
                if (c.isLink()) continue
                if (c.isDirectory) {
                    val name = c.name.lowercase()
                    if (dir == root && name == "android") continue
                    if (name == ".usagitrash") continue
                    if (name in cacheDirNames) {
                        items.getValue(Category.CACHE).add(c)
                        bytes[Category.CACHE] = bytes.getValue(Category.CACHE) + FileOps.sizeOf(c)
                        continue
                    }
                    walk(c)
                    if (!cancelled && name !in protectedDirNames && c.listFiles()?.isEmpty() == true) {
                        items.getValue(Category.EMPTY_DIR).add(c)
                    }
                } else {
                    val ext = c.extension.lowercase()
                    val len = c.length()
                    when {
                        ext == "apk" -> {
                            items.getValue(Category.APK).add(c)
                            bytes[Category.APK] = bytes.getValue(Category.APK) + len
                        }
                        ext == "tmp" -> {
                            items.getValue(Category.CACHE).add(c)
                            bytes[Category.CACHE] = bytes.getValue(Category.CACHE) + len
                        }
                        len == 0L -> items.getValue(Category.EMPTY_FILE).add(c)
                    }
                    seen++
                    if (seen % 500 == 0) onProgress(seen)
                }
            }
        }

        walk(root)
        if (cancelled) return null
        onProgress(seen)
        return Category.entries.associateWith { Found(it, items.getValue(it), bytes.getValue(it)) }
    }
}
