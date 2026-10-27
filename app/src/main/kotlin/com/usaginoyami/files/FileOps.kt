package com.usaginoyami.files

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Locale
import java.util.UUID

enum class SortBy(val label: String) {
    NAME("NOME"), SIZE("TAMANHO"), DATE("DATA"), TYPE("TIPO");

    fun next() = entries[(ordinal + 1) % entries.size]
}

enum class FileKind(val emoji: String, val label: String) {
    FOLDER("📁", "PASTAS"),
    IMAGE("🖼️", "IMAGENS"),
    VIDEO("🎬", "VÍDEOS"),
    AUDIO("🎵", "ÁUDIOS"),
    DOC("📄", "DOCUMENTOS"),
    ARCHIVE("🗜️", "COMPACTADOS"),
    APK("🤖", "APK"),
    OTHER("📦", "OUTROS");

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

/** Lançada quando a pessoa cancela uma operação em andamento. */
class CancelledException : IOException("Cancelado")

/**
 * Acompanha o andamento de uma operação longa (copiar, mover, compactar…).
 * [total] e [done] ficam na unidade que a operação escolher (bytes ou itens).
 */
class OpProgress(
    private val cancelled: () -> Boolean = { false },
    private val report: (done: Long, total: Long, name: String) -> Unit = { _, _, _ -> },
) {
    @Volatile
    var total: Long = 0

    @Volatile
    var done: Long = 0

    /** Chame com frequência: lança [CancelledException] se o usuário cancelou. */
    fun check() {
        if (cancelled()) throw CancelledException()
    }

    fun add(n: Long, name: String = "") {
        done += n
        report(done, total, name)
    }

    /** Move o contador para [n] (nunca para trás). */
    fun advanceTo(n: Long, name: String = "") {
        if (n > done) {
            done = n
            report(done, total, name)
        }
    }
}

/** Filtros da busca: tipo, tamanho mínimo e data de modificação. */
data class SearchFilter(
    val kind: FileKind? = null,
    val minSize: Long = 0,
    val modifiedAfter: Long = 0,
) {
    val isActive: Boolean get() = kind != null || minSize > 0 || modifiedAfter > 0

    fun accepts(f: File): Boolean {
        if (kind != null && FileKind.of(f) != kind) return false
        if (minSize > 0 && (f.isDirectory || f.length() < minSize)) return false
        if (modifiedAfter > 0 && f.lastModified() < modifiedAfter) return false
        return true
    }
}

/** Propriedades de um arquivo ou pasta (pastas somam o conteúdo). */
data class Details(
    val file: File,
    val isDir: Boolean,
    val size: Long,
    val files: Int,
    val folders: Int,
    val modified: Long,
    val hidden: Boolean,
    val canWrite: Boolean,
)

internal fun File.isLink(): Boolean = Files.isSymbolicLink(toPath())

/** Operações de arquivo puras (sem Android), para poder testar na JVM. */
object FileOps {

    private const val BUFFER = 256 * 1024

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

    /** Copia arquivo ou pasta preservando a data de modificação e informando o progresso em bytes. */
    private fun copyTree(src: File, target: File, p: OpProgress?) {
        p?.check()
        if (src.isDirectory) {
            if (src.isLink()) return
            val children = src.listFiles() ?: throw IOException("Sem permissão para ler ${src.name}")
            if (!target.mkdirs() && !target.isDirectory) throw IOException("Não consegui criar ${target.name}")
            for (child in children) copyTree(child, File(target, child.name), p)
            target.setLastModified(src.lastModified())
        } else {
            src.inputStream().use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(BUFFER)
                    while (true) {
                        p?.check()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        p?.add(n.toLong(), src.name)
                    }
                }
            }
            target.setLastModified(src.lastModified())
        }
    }

    /** Se algo der errado (ou for cancelado), a cópia parcial é apagada. */
    private fun copyExact(src: File, target: File, p: OpProgress?) {
        try {
            copyTree(src, target, p)
        } catch (e: Throwable) {
            target.deleteRecursively()
            throw e
        }
    }

    fun copy(src: File, destDir: File, p: OpProgress? = null): File {
        if (!destDir.isDirectory) throw IOException("O destino não é uma pasta")
        if (src.isDirectory && isInside(destDir, src)) {
            throw IOException("Não dá pra copiar uma pasta para dentro dela mesma")
        }
        val target = uniqueTarget(destDir, src.name)
        copyExact(src, target, p)
        return target
    }

    /** Move para outro lugar (renameTo; se for outro volume, copia e apaga). */
    fun moveExact(src: File, target: File, p: OpProgress? = null) {
        p?.check()
        if (src.renameTo(target)) return
        copyExact(src, target, p)
        if (!src.deleteRecursively()) throw IOException("Copiou, mas não conseguiu apagar o original de ${src.name}")
    }

    fun move(src: File, destDir: File, p: OpProgress? = null): File {
        if (!destDir.isDirectory) throw IOException("O destino não é uma pasta")
        if (src.parentFile?.canonicalPath == destDir.canonicalPath) return src
        if (src.isDirectory && isInside(destDir, src)) {
            throw IOException("Não dá pra mover uma pasta para dentro dela mesma")
        }
        val target = uniqueTarget(destDir, src.name)
        moveExact(src, target, p)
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
        if (file.isDirectory) {
            file.walkTopDown().onEnter { !it.isLink() }.filter { it.isFile }.sumOf { it.length() }
        } else {
            file.length()
        }

    /** Tamanho, quantidade de itens e datas de um arquivo ou pasta. */
    fun describe(file: File, isCancelled: () -> Boolean = { false }): Details {
        if (!file.isDirectory) {
            return Details(file, false, file.length(), 1, 0, file.lastModified(), file.name.startsWith("."), file.canWrite())
        }
        var size = 0L
        var files = 0
        var folders = 0
        for (f in file.walkTopDown().onEnter { !it.isLink() }) {
            if (isCancelled()) break
            if (f == file) continue
            if (f.isDirectory) {
                folders++
            } else {
                files++
                size += f.length()
            }
        }
        return Details(file, true, size, files, folders, file.lastModified(), file.name.startsWith("."), file.canWrite())
    }

    /** Busca por nome (sem diferenciar maiúsculas) dentro da pasta e subpastas, com filtros opcionais. */
    fun search(
        root: File,
        query: String,
        showHidden: Boolean = false,
        maxResults: Int = 300,
        filter: SearchFilter = SearchFilter(),
        isCancelled: () -> Boolean = { false },
    ): List<File> {
        val q = query.trim().lowercase()
        if (q.isEmpty() && !filter.isActive) return emptyList()
        val out = ArrayList<File>()
        val walk = root.walkTopDown().onEnter { it == root || ((showHidden || !it.name.startsWith(".")) && !it.isLink()) }
        for (f in walk) {
            if (isCancelled() || out.size >= maxResults) break
            if (f == root) continue
            if (q.isNotEmpty() && !f.name.lowercase().contains(q)) continue
            if (!filter.accepts(f)) continue
            out.add(f)
        }
        return out
    }
}

/** Acha os arquivos mexidos recentemente (mais novos primeiro). */
object RecentFinder {

    fun find(
        root: File,
        since: Long,
        maxResults: Int = 500,
        skipDir: (File) -> Boolean = { false },
        isCancelled: () -> Boolean = { false },
    ): List<File> {
        val found = ArrayList<Pair<File, Long>>()
        val walk = root.walkTopDown().onEnter { it == root || (!skipDir(it) && !it.isLink()) }
        for (f in walk) {
            if (isCancelled()) return emptyList()
            if (!f.isFile) continue
            val t = f.lastModified()
            if (t >= since) found.add(f to t)
        }
        return found.sortedByDescending { it.second }.take(maxResults).map { it.first }
    }
}

/**
 * Lixeira própria: cada item vira "<id>" + "<id>.meta" (caminho original, data e tamanho).
 * Metas antigas, sem o tamanho, continuam funcionando (o tamanho é recalculado).
 */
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
        val size = FileOps.sizeOf(file)
        // A meta vai primeiro: se o app fechar no meio, o item não fica "invisível" na lixeira.
        meta(id).writeText(file.absolutePath + "\n" + now + "\n" + size + "\n")
        try {
            FileOps.moveExact(file, stored)
        } catch (e: Throwable) {
            meta(id).delete()
            throw e
        }
        return Item(id, file.absolutePath, now, stored, size)
    }

    fun list(): List<Item> {
        val metas = dir.listFiles { f -> f.name.endsWith(".meta") } ?: return emptyList()
        return metas.mapNotNull { m ->
            val id = m.name.removeSuffix(".meta")
            val stored = File(dir, id)
            val lines = runCatching { m.readLines() }.getOrNull()
            if (!stored.exists() || lines == null || lines.size < 2) return@mapNotNull null
            val size = lines.getOrNull(2)?.toLongOrNull() ?: FileOps.sizeOf(stored)
            Item(id, lines[0], lines[1].toLongOrNull() ?: 0L, stored, size)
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

    /** Apaga de vez o que está na lixeira há mais de [days] dias. [days] ≤ 0 não apaga nada. Devolve quantos itens saíram. */
    fun purgeOlderThan(days: Int, now: Long = System.currentTimeMillis()): Int {
        if (days <= 0) return 0
        val limit = now - days * 86_400_000L
        var removed = 0
        for (item in list()) {
            if (item.deletedAt in 1 until limit) {
                try {
                    deleteForever(item)
                    removed++
                } catch (e: IOException) {
                    // fica pra próxima
                }
            }
        }
        return removed
    }
}
