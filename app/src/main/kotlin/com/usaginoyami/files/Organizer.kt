package com.usaginoyami.files

import java.io.File
import java.io.IOException

/**
 * Regra do organizador: pega arquivos soltos de uma pasta e move para outra.
 * [dest] sem "/" no começo é uma subpasta da origem ("Arquivo"); com "/" é um caminho a partir da raiz ("/Backup/Prints").
 */
data class OrganizeRule(
    val id: String,
    val sourcePath: String,
    val kind: FileKind?,
    val olderThanDays: Int,
    val nameContains: String,
    val dest: String,
) {
    fun summary(root: File): String {
        val parts = ArrayList<String>()
        parts.add(kind?.label?.lowercase() ?: "todos os arquivos")
        if (olderThanDays > 0) parts.add("com mais de $olderThanDays dias")
        if (nameContains.isNotBlank()) parts.add("nome com \"${nameContains.trim()}\"")
        val from = File(sourcePath).path.removePrefix(root.path).ifEmpty { "/" }
        return parts.joinToString(", ") + " · de $from → $dest"
    }
}

object Organizer {

    private const val DAY_MS = 86_400_000L

    /** O que a regra vai mover, para a pessoa conferir antes. */
    data class Plan(val rule: OrganizeRule, val destDir: File, val files: List<File>) {
        val bytes: Long get() = files.sumOf { it.length() }
    }

    fun resolveDest(root: File, source: File, dest: String): File {
        val d = dest.trim()
        if (d.isEmpty()) throw IOException("Escolha uma pasta de destino")
        val segments = d.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.any { it == ".." || it == "." }) throw IOException("Destino inválido")
        return if (d.startsWith("/")) File(root, segments.joinToString("/")) else File(source, segments.joinToString("/"))
    }

    /** Só olha os arquivos diretamente na pasta de origem (não entra em subpastas nem mexe em ocultos). */
    fun plan(
        rule: OrganizeRule,
        root: File,
        now: Long = System.currentTimeMillis(),
        isCancelled: () -> Boolean = { false },
    ): Plan {
        val source = File(rule.sourcePath)
        if (!source.isDirectory) throw IOException("A pasta de origem não existe mais")
        val destDir = resolveDest(root, source, rule.dest)
        val needle = rule.nameContains.trim().lowercase()
        val limit = now - rule.olderThanDays * DAY_MS
        val matches = ArrayList<File>()
        for (f in source.listFiles() ?: throw IOException("Sem permissão para ler a pasta")) {
            if (isCancelled()) break
            if (!f.isFile || f.name.startsWith(".")) continue
            if (rule.kind != null && FileKind.of(f) != rule.kind) continue
            if (rule.olderThanDays > 0 && f.lastModified() > limit) continue
            if (needle.isNotEmpty() && !f.name.lowercase().contains(needle)) continue
            matches.add(f)
        }
        // Se a origem e o destino são a mesma pasta não há o que mover.
        val same = destDir.canonicalPath == source.canonicalPath
        return Plan(rule, destDir, if (same) emptyList() else matches.sortedBy { it.name.lowercase() })
    }

    /** Move tudo do plano, com progresso. Devolve quantos arquivos foram movidos. */
    fun apply(plan: Plan, p: OpProgress? = null): Int {
        if (plan.files.isEmpty()) return 0
        if (!plan.destDir.isDirectory && !plan.destDir.mkdirs()) throw IOException("Não consegui criar ${plan.destDir.name}")
        val sizes = plan.files.map { it.length() }
        p?.total = sizes.sum()
        var cumulative = 0L
        plan.files.forEachIndexed { i, f ->
            p?.check()
            FileOps.move(f, plan.destDir, p)
            cumulative += sizes[i]
            p?.advanceTo(cumulative, f.name)
        }
        return plan.files.size
    }

    // ---------- salvar / ler as regras (uma por linha, campos separados por TAB) ----------

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')

    fun encode(rules: List<OrganizeRule>): String = rules.joinToString("\n") { r ->
        listOf(r.id, r.sourcePath, r.kind?.name ?: "", r.olderThanDays.toString(), r.nameContains, r.dest)
            .joinToString("\t") { clean(it) }
    }

    fun decode(text: String): List<OrganizeRule> = text.lines().mapNotNull { line ->
        val f = line.split('\t')
        if (f.size < 6 || f[0].isBlank() || f[1].isBlank()) return@mapNotNull null
        OrganizeRule(
            id = f[0],
            sourcePath = f[1],
            kind = FileKind.entries.firstOrNull { it.name == f[2] },
            olderThanDays = f[3].toIntOrNull() ?: 0,
            nameContains = f[4],
            dest = f[5],
        )
    }
}
