package com.usaginoyami.files

import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

enum class SortBy(val label: String) {
    NAME("NOME"), SIZE("TAMANHO"), DATE("DATA"), TYPE("TIPO");

    fun next() = entries[(ordinal + 1) % entries.size]
}

enum class FileKind(val emoji: String) {
    FOLDER("📁"), IMAGE("🖼️"), VIDEO("🎬"), AUDIO("🎵"), DOC("📄"), ARCHIVE("🗜️"), APK("🤖"), OTHER("📦");

    companion object {
        private val images = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")
        private val videos = setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v")
        private val audios = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "opus")
        private val docs = setOf("pdf", "txt", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "md", "json", "html")
        private val archives = setOf("zip", "rar", "7z", "tar", "gz")

        fun of(file: File): FileKind {
            if (file.isDirectory) return FOLDER
            return when (file.extension.lowercase()) {
                in images -> IMAGE
                in videos -> VIDEO
                in audios -> AUDIO
                in docs -> DOC
                in archives -> ARCHIVE
                "apk" -> APK
                else -> OTHER
            }
        }
    }
}

fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var i = -1
    do {
        value /= 1024
        i++
    } while (value >= 1024 && i < units.lastIndex)
    return String.format(Locale.forLanguageTag("pt-BR"), "%.1f %s", value, units[i])
}

/** Operações de arquivo puras (sem Android), para poder testar na JVM. */
object FileOps {

    fun list(dir: File, showHidden: Boolean, sortBy: SortBy, ascending: Boolean = true): List<File> {
        val children = dir.listFiles() ?: return emptyList()
        val visible = children.filter { showHidden || !it.name.startsWith(".") }
        val byName = compareBy<File, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        val cmp: Comparator<File> = when (sortBy) {
            SortBy.NAME -> byName
            SortBy.SIZE -> compareBy<File> { if (it.isDirectory) 0L else it.length() }.then(byName)
            SortBy.DATE -> compareBy<File> { it.lastModified() }.then(byName)
            SortBy.TYPE -> compareBy<File> { it.extension.lowercase() }.then(byName)
        }
        val ordered = if (ascending) cmp else cmp.reversed()
        // Pastas sempre primeiro.
        return visible.sortedWith(compareByDescending<File> { it.isDirectory }.then(ordered))
    }

    /** "foto.png" → "foto (1).png" se já existir. */
    fun uniqueTarget(dir: File, name: String): File {
        var target = File(dir, name)
        if (!target.exists()) return target
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var n = 1
        while (target.exists()) {
            target = File(dir, "$base ($n)$ext")
            n++
        }
        return target
    }

    private fun isInside(child: File, parent: File): Boolean {
        val c = child.canonicalPath
        val p = parent.canonicalPath
        return c == p || c.startsWith(p + File.separator)
    }

    private fun copyExact(src: File, target: File) {
        if (src.isDirectory) src.copyRecursively(target) else src.copyTo(target)
    }

    fun copy(src: File, destDir: File): File {
        if (!destDir.isDirectory) throw IOException("O destino não é uma pasta")
        if (src.isDirectory && isInside(destDir, src)) {
            throw IOException("Não dá pra copiar uma pasta para dentro dela mesma")
        }
        val target = uniqueTarget(destDir, src.name)
        copyExact(src, target)
        return target
    }

    /** Move para outro lugar (renameTo; se for outro volume, copia e apaga). */
    fun moveExact(src: File, target: File) {
        if (src.renameTo(target)) return
        copyExact(src, target)
        if (!src.deleteRecursively()) throw IOException("Copiou, mas não conseguiu apagar o original de ${src.name}")
    }

    fun move(src: File, destDir: File): File {
        if (!destDir.isDirectory) throw IOException("O destino não é uma pasta")
        if (src.parentFile?.canonicalPath == destDir.canonicalPath) return src
        if (src.isDirectory && isInside(destDir, src)) {
            throw IOException("Não dá pra mover uma pasta para dentro dela mesma")
        }
        val target = uniqueTarget(destDir, src.name)
        moveExact(src, target)
        return target
    }

    fun rename(file: File, newName: String): File {
        val name = newName.trim()
        if (name.isEmpty() || name == "." || name == ".." || name.contains('/')) throw IOException("Nome inválido")
        if (name == file.name) return file
        val target = File(file.parentFile, name)
        if (target.exists()) throw IOException("Já existe um item chamado \"$name\"")
        if (!file.renameTo(target)) throw IOException("Não foi possível renomear")
        return target
    }

    fun createFolder(parent: File, name: String): File {
        val n = name.trim()
        if (n.isEmpty() || n.contains('/')) throw IOException("Nome inválido")
        val target = File(parent, n)
        if (target.exists()) throw IOException("Já existe um item chamado \"$n\"")
        if (!target.mkdir()) throw IOException("Não foi possível criar a pasta")
        return target
    }

    fun sizeOf(file: File): Long =
        if (file.isDirectory) file.walkTopDown().filter { it.isFile }.sumOf { it.length() } else file.length()

    /** Busca por nome (sem diferenciar maiúsculas) dentro da pasta e subpastas. */
    fun search(
        root: File,
        query: String,
        showHidden: Boolean = false,
        maxResults: Int = 300,
        isCancelled: () -> Boolean = { false },
    ): List<File> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<File>()
        val walk = root.walkTopDown().onEnter { it == root || showHidden || !it.name.startsWith(".") }
        for (f in walk) {
            if (isCancelled() || out.size >= maxResults) break
            if (f != root && f.name.lowercase().contains(q)) out.add(f)
        }
        return out
    }
}

/** Lixeira própria: cada item vira "<id>" + "<id>.meta" (caminho original e data). */
class Trash(private val dir: File) {

    data class Item(
        val id: String,
        val originalPath: String,
        val deletedAt: Long,
        val stored: File,
        val size: Long,
    ) {
        val name: String get() = File(originalPath).name
        val isDir: Boolean get() = stored.isDirectory
    }

    private fun meta(id: String) = File(dir, "$id.meta")

    fun moveToTrash(file: File): Item {
        if (!file.exists()) throw IOException("${file.name} não existe mais")
        dir.mkdirs()
        val id = UUID.randomUUID().toString()
        val stored = File(dir, id)
        val now = System.currentTimeMillis()
        FileOps.moveExact(file, stored)
        meta(id).writeText(file.absolutePath + "\n" + now + "\n")
        return Item(id, file.absolutePath, now, stored, FileOps.sizeOf(stored))
    }

    fun list(): List<Item> {
        val metas = dir.listFiles { f -> f.name.endsWith(".meta") } ?: return emptyList()
        return metas.mapNotNull { m ->
            val id = m.name.removeSuffix(".meta")
            val stored = File(dir, id)
            val lines = runCatching { m.readLines() }.getOrNull()
            if (!stored.exists() || lines == null || lines.size < 2) return@mapNotNull null
            Item(id, lines[0], lines[1].toLongOrNull() ?: 0L, stored, FileOps.sizeOf(stored))
        }.sortedByDescending { it.deletedAt }
    }

    fun restore(item: Item): File {
        val parent = File(item.originalPath).parentFile ?: throw IOException("Caminho original inválido")
        parent.mkdirs()
        val target = FileOps.uniqueTarget(parent, item.name)
        FileOps.moveExact(item.stored, target)
        meta(item.id).delete()
        return target
    }

    fun deleteForever(item: Item) {
        if (item.stored.exists() && !item.stored.deleteRecursively()) throw IOException("Não foi possível apagar ${item.name}")
        meta(item.id).delete()
    }

    fun empty() = list().forEach { deleteForever(it) }
}
