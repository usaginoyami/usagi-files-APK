package com.usaginoyami.files

import java.io.File

enum class ViewKind { IMAGE, VIDEO, AUDIO, TEXT }

/** O que o visualizador embutido sabe abrir (Kotlin puro). */
object Viewable {

    private val textExt = setOf(
        "txt", "md", "json", "csv", "log", "xml", "html", "htm", "kt", "java", "py", "js", "ts",
        "yml", "yaml", "ini", "cfg", "conf", "srt", "sh", "bat", "toml", "properties", "gradle", "kts",
    )

    fun kindOf(file: File): ViewKind? {
        if (file.isDirectory) return null
        val ext = file.extension.lowercase()
        return when {
            ext in textExt -> ViewKind.TEXT
            else -> when (FileKind.of(file)) {
                FileKind.IMAGE -> ViewKind.IMAGE
                FileKind.VIDEO -> ViewKind.VIDEO
                FileKind.AUDIO -> ViewKind.AUDIO
                else -> null
            }
        }
    }

    /** Só os arquivos que o visualizador abre, na mesma ordem. */
    fun playlist(files: List<File>): List<File> = files.filter { kindOf(it) != null }

    data class TextPreview(val text: String, val truncated: Boolean, val binary: Boolean)

    /** Lê o começo de um arquivo de texto (até [maxBytes]). Arquivos com cara de binário não são mostrados. */
    fun readTextPreview(file: File, maxBytes: Int = 200_000): TextPreview {
        val buf = ByteArray(maxBytes + 1)
        var read = 0
        file.inputStream().use { input ->
            while (read < buf.size) {
                val n = input.read(buf, read, buf.size - read)
                if (n < 0) break
                read += n
            }
        }
        val truncated = read > maxBytes
        val len = if (truncated) maxBytes else read
        val head = minOf(len, 4096)
        for (i in 0 until head) if (buf[i] == 0.toByte()) return TextPreview("", truncated, binary = true)
        return TextPreview(String(buf, 0, len, Charsets.UTF_8), truncated, binary = false)
    }
}
