package com.usaginoyami.files

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Compactar e extrair ZIP (Kotlin puro, testável na JVM). */
object ZipOps {

    /** Nome sugerido: um item vira "<nome>.zip"; vários viram "<pasta>.zip". */
    fun defaultName(sources: List<File>, fallbackFolderName: String): String {
        val single = sources.singleOrNull()
        val base = when {
            single == null -> fallbackFolderName.ifBlank { "Arquivos" }
            single.isDirectory -> single.name
            else -> single.nameWithoutExtension.ifEmpty { single.name }
        }
        return "$base.zip"
    }

    private fun pump(input: InputStream, output: OutputStream, name: String, p: OpProgress?) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            p?.check()
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            p?.add(n.toLong(), name)
        }
    }

    /** Cria [target] com o conteúdo de [sources]. Se falhar ou for cancelado, o zip parcial é apagado. */
    fun zip(sources: List<File>, target: File, p: OpProgress? = null) {
        val targetCanonical = target.canonicalPath
        try {
            ZipOutputStream(BufferedOutputStream(target.outputStream())).use { zos ->
                for (s in sources) addEntry(zos, s, s.name, targetCanonical, p)
            }
        } catch (e: Throwable) {
            target.delete()
            throw e
        }
    }

    private fun addEntry(zos: ZipOutputStream, file: File, entryName: String, skipCanonical: String, p: OpProgress?) {
        p?.check()
        if (file.canonicalPath == skipCanonical) return
        if (file.isDirectory) {
            if (file.isLink()) return
            val children = file.listFiles() ?: throw IOException("Sem permissão para ler ${file.name}")
            val dirEntry = ZipEntry("$entryName/")
            dirEntry.time = file.lastModified()
            zos.putNextEntry(dirEntry)
            zos.closeEntry()
            for (child in children.sortedBy { it.name }) {
                addEntry(zos, child, "$entryName/${child.name}", skipCanonical, p)
            }
        } else {
            val entry = ZipEntry(entryName)
            entry.time = file.lastModified()
            zos.putNextEntry(entry)
            file.inputStream().use { pump(it, zos, file.name, p) }
            zos.closeEntry()
        }
    }

    /**
     * Extrai [zip] numa pasta nova, ao lado do arquivo, com o nome do zip.
     * Recusa entradas com caminho suspeito (ex.: "../fora.txt"). Em caso de erro, apaga o que extraiu.
     */
    fun unzip(zip: File, p: OpProgress? = null): File {
        val parent = zip.parentFile ?: throw IOException("Pasta inválida")
        val root = FileOps.uniqueTarget(parent, zip.nameWithoutExtension.ifEmpty { "extraido" })
        if (!root.mkdirs()) throw IOException("Não consegui criar a pasta ${root.name}")
        try {
            val rootCanonical = root.canonicalPath
            ZipFile(zip).use { zf ->
                p?.let { prog -> prog.total = zf.entries().asSequence().sumOf { maxOf(it.size, 0L) } }
                for (entry in zf.entries()) {
                    p?.check()
                    val out = File(root, entry.name)
                    val canonical = out.canonicalPath
                    if (canonical != rootCanonical && !canonical.startsWith(rootCanonical + File.separator)) {
                        throw IOException("Zip inválido (caminho suspeito): ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        zf.getInputStream(entry).use { input ->
                            out.outputStream().use { output -> pump(input, output, out.name, p) }
                        }
                        if (entry.time > 0) out.setLastModified(entry.time)
                    }
                }
            }
        } catch (e: Throwable) {
            root.deleteRecursively()
            throw e
        }
        return root
    }
}
