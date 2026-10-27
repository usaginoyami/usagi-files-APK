package com.usaginoyami.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MoreOpsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dir(name: String) = File(tmp.root, name).apply { mkdirs() }
    private val oldTime = 1_600_000_000_000L

    // ---------- ordem ----------

    @Test
    fun sortDescendingReversesButKeepsFoldersFirst() {
        val a = dir("a")
        File(a, "a.txt").writeText("1")
        File(a, "b.txt").writeText("1")
        dir("a/pasta")
        assertEquals(listOf("pasta", "b.txt", "a.txt"), FileOps.list(a, false, SortBy.NAME, ascending = false).map { it.name })
    }

    // ---------- copiar com progresso / data ----------

    @Test
    fun copyKeepsModifiedDateForFilesAndFolders() {
        val a = dir("a")
        val b = dir("b")
        val folder = dir("a/pasta")
        val inner = File(folder, "x.txt").apply { writeText("x"); setLastModified(oldTime) }
        folder.setLastModified(oldTime)
        val copy = FileOps.copy(folder, b)
        assertEquals(oldTime, File(copy, "x.txt").lastModified())
        assertEquals(oldTime, copy.lastModified())
        assertEquals(inner.readText(), File(copy, "x.txt").readText())
        val f = File(a, "f.bin").apply { writeBytes(ByteArray(10)); setLastModified(oldTime) }
        assertEquals(oldTime, FileOps.copy(f, b).lastModified())
    }

    @Test
    fun copyReportsBytes() {
        val a = dir("a")
        val b = dir("b")
        val f = File(a, "big.bin").apply { writeBytes(ByteArray(1_000_000)) }
        var last = 0L
        val p = OpProgress(report = { done, _, _ -> last = done })
        FileOps.copy(f, b, p)
        assertEquals(1_000_000L, last)
    }

    @Test
    fun cancelledCopyRemovesPartialTarget() {
        val a = dir("a")
        val b = dir("b")
        val f = File(a, "big.bin").apply { writeBytes(ByteArray(2_000_000)) }
        var calls = 0
        val p = OpProgress(cancelled = { ++calls > 3 })
        assertThrows(CancelledException::class.java) { FileOps.copy(f, b, p) }
        assertTrue(f.exists())
        assertEquals(0, b.listFiles()!!.size)
    }

    @Test
    fun cancelledFolderCopyRemovesPartialFolder() {
        val a = dir("a")
        val b = dir("b")
        val folder = dir("a/pasta")
        repeat(5) { File(folder, "f$it.bin").writeBytes(ByteArray(300_000)) }
        var calls = 0
        val p = OpProgress(cancelled = { ++calls > 6 })
        assertThrows(CancelledException::class.java) { FileOps.copy(folder, b, p) }
        assertEquals(0, b.listFiles()!!.size)
        assertEquals(5, folder.listFiles()!!.size)
    }

    // ---------- lixeira ----------

    @Test
    fun trashCachesSizeInMeta() {
        val trash = Trash(dir(".UsagiTrash"))
        val f = File(dir("a"), "x.bin").apply { writeBytes(ByteArray(1234)) }
        val item = trash.moveToTrash(f)
        assertEquals(1234L, item.size)
        assertEquals(1234L, trash.list().single().size)
        val meta = File(tmp.root, ".UsagiTrash/${item.id}.meta").readLines()
        assertEquals("1234", meta[2])
    }

    @Test
    fun trashReadsOldMetaWithoutSize() {
        val td = dir(".UsagiTrash")
        File(td, "abc").writeBytes(ByteArray(77))
        File(td, "abc.meta").writeText("/x/y.bin\n12345\n")
        val item = Trash(td).list().single()
        assertEquals(77L, item.size)
        assertEquals("y.bin", item.name)
    }

    @Test
    fun trashPurgesOnlyOldItems() {
        val td = dir(".UsagiTrash")
        val trash = Trash(td)
        val old = trash.moveToTrash(File(dir("a"), "velho.txt").apply { writeText("v") })
        val recent = trash.moveToTrash(File(dir("a"), "novo.txt").apply { writeText("n") })
        // Reescreve a data do "velho" para 40 dias atrás.
        val now = System.currentTimeMillis()
        File(td, "${old.id}.meta").writeText("${old.originalPath}\n${now - 40 * 86_400_000L}\n1\n")
        assertEquals(0, trash.purgeOlderThan(0, now))
        assertEquals(1, trash.purgeOlderThan(30, now))
        assertEquals(listOf("novo.txt"), trash.list().map { it.name })
        assertFalse(old.stored.exists())
        assertTrue(recent.stored.exists())
    }

    @Test
    fun failedTrashMoveLeavesNoMeta() {
        val td = dir(".UsagiTrash")
        val trash = Trash(td)
        assertThrows(IOException::class.java) { trash.moveToTrash(File(tmp.root, "nao-existe")) }
        assertEquals(0, td.listFiles()?.size ?: 0)
    }

    // ---------- duplicados ----------

    @Test
    fun duplicateFinderRespectsMinSize() {
        val d = dir("d")
        File(d, "p1.txt").writeText("igual")
        File(d, "p2.txt").writeText("igual")
        File(d, "g1.bin").writeBytes(ByteArray(5000))
        File(d, "g2.bin").writeBytes(ByteArray(5000))
        assertEquals(2, DuplicateFinder.find(d).size)
        val onlyBig = DuplicateFinder.find(d, minSize = 1000)
        assertEquals(1, onlyBig.size)
        assertEquals(5000L, onlyBig[0].size)
    }

    @Test
    fun duplicateFinderCanScanOnlyOneSubfolder() {
        val d = dir("d")
        val sub = dir("d/sub")
        File(d, "a.txt").writeText("x")
        File(sub, "b.txt").writeText("x")
        File(sub, "c.txt").writeText("x")
        assertEquals(1, DuplicateFinder.find(sub).size)
        assertEquals(3, DuplicateFinder.find(d).single().files.size)
    }

    // ---------- busca com filtros ----------

    @Test
    fun searchFiltersByKindSizeAndDate() {
        val a = dir("a")
        File(a, "foto.jpg").apply { writeBytes(ByteArray(3000)); setLastModified(System.currentTimeMillis()) }
        File(a, "velha.png").apply { writeBytes(ByteArray(10)); setLastModified(oldTime) }
        File(a, "nota.txt").apply { writeText("oi"); setLastModified(System.currentTimeMillis()) }
        dir("a/imagens")

        val onlyImages = FileOps.search(a, "", filter = SearchFilter(kind = FileKind.IMAGE))
        assertEquals(setOf("foto.jpg", "velha.png"), onlyImages.map { it.name }.toSet())

        val big = FileOps.search(a, "", filter = SearchFilter(minSize = 1000))
        assertEquals(listOf("foto.jpg"), big.map { it.name })

        val recent = FileOps.search(a, "", filter = SearchFilter(modifiedAfter = System.currentTimeMillis() - 86_400_000L))
        assertEquals(setOf("foto.jpg", "nota.txt", "imagens"), recent.map { it.name }.toSet())

        val named = FileOps.search(a, "o", filter = SearchFilter(kind = FileKind.IMAGE))
        assertEquals(listOf("foto.jpg"), named.map { it.name })

        val folders = FileOps.search(a, "", filter = SearchFilter(kind = FileKind.FOLDER))
        assertEquals(listOf("imagens"), folders.map { it.name })
    }

    @Test
    fun emptySearchWithoutFilterReturnsNothing() {
        val a = dir("a")
        File(a, "x.txt").writeText("x")
        assertTrue(FileOps.search(a, "  ").isEmpty())
    }

    // ---------- zip ----------

    @Test
    fun zipAndUnzipRoundTrip() {
        val a = dir("a")
        val pasta = dir("a/fotos")
        File(pasta, "um.txt").apply { writeText("um"); setLastModified(oldTime) }
        dir("a/fotos/vazia")
        File(pasta, "dois.bin").writeBytes(ByteArray(100_000) { (it % 7).toByte() })
        val solto = File(a, "solto.txt").apply { writeText("solto") }
        val zip = FileOps.uniqueTarget(a, ZipOps.defaultName(listOf(pasta, solto), "a"))
        assertEquals("a.zip", zip.name)

        var last = 0L
        val p = OpProgress(report = { done, _, _ -> last = done })
        ZipOps.zip(listOf(pasta, solto), zip, p)
        assertTrue(zip.length() > 0)
        assertEquals(100_000L + 2 + 5, last)

        val out = ZipOps.unzip(zip)
        assertEquals("a", out.name.substringBefore(" ").ifEmpty { "a" })
        assertEquals("um", File(out, "fotos/um.txt").readText())
        assertEquals(oldTime / 2000 * 2000, File(out, "fotos/um.txt").lastModified() / 2000 * 2000)
        assertTrue(File(out, "fotos/vazia").isDirectory)
        assertEquals(100_000L, File(out, "fotos/dois.bin").length())
        assertEquals("solto", File(out, "solto.txt").readText())
    }

    @Test
    fun zipNeverIncludesItself() {
        val a = dir("a")
        File(a, "x.txt").writeText("x")
        val zip = File(a, "all.zip")
        ZipOps.zip(listOf(a), zip)
        val out = ZipOps.unzip(zip)
        assertFalse(File(out, "a/all.zip").exists())
        assertTrue(File(out, "a/x.txt").exists())
    }

    @Test
    fun unzipRefusesPathTraversalAndCleansUp() {
        val a = dir("a")
        val evil = File(a, "evil.zip")
        ZipOutputStream(evil.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("ok.txt")); z.write("ok".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("../fora.txt")); z.write("mau".toByteArray()); z.closeEntry()
        }
        assertThrows(IOException::class.java) { ZipOps.unzip(evil) }
        assertFalse(File(a, "fora.txt").exists())
        assertFalse(File(tmp.root, "fora.txt").exists())
        assertFalse(File(a, "evil").exists())
    }

    @Test
    fun cancelledZipRemovesPartialFile() {
        val a = dir("a")
        File(a, "big.bin").writeBytes(ByteArray(2_000_000) { (it * 31).toByte() })
        val zip = File(dir("b"), "x.zip")
        var calls = 0
        assertThrows(CancelledException::class.java) { ZipOps.zip(listOf(File(a, "big.bin")), zip, OpProgress(cancelled = { ++calls > 5 })) }
        assertFalse(zip.exists())
    }

    @Test
    fun zipDefaultNames() {
        val a = dir("a")
        val f = File(a, "foto.png").apply { writeText("x") }
        val d = dir("a/pasta")
        assertEquals("foto.zip", ZipOps.defaultName(listOf(f), "x"))
        assertEquals("pasta.zip", ZipOps.defaultName(listOf(d), "x"))
        assertEquals("Download.zip", ZipOps.defaultName(listOf(f, d), "Download"))
        assertEquals("Arquivos.zip", ZipOps.defaultName(listOf(f, d), ""))
    }

    // ---------- analisador de espaço ----------

    @Test
    fun spaceAnalyzerSumsFoldersAndFindsBiggestFiles() {
        val r = dir("r")
        dir("r/grande/fundo")
        dir("r/pequena")
        File(r, "r.bin").writeBytes(ByteArray(10))
        File(r, "grande/a.bin").writeBytes(ByteArray(5000))
        File(r, "grande/fundo/b.bin").writeBytes(ByteArray(3000))
        File(r, "pequena/c.bin").writeBytes(ByteArray(100))

        val rep = SpaceAnalyzer.scan(r, topN = 2)!!
        assertEquals(8110L, rep.total)
        assertEquals(4, rep.fileCount)
        assertEquals(listOf("grande", "pequena"), rep.subfolders(r).map { it.first.name })
        assertEquals(8000L, rep.sizeOf(File(r, "grande")))
        assertEquals(10L, rep.looseBytes(r))
        assertEquals(5000L, rep.looseBytes(File(r, "grande")))
        assertEquals(listOf("a.bin", "b.bin"), rep.biggestFiles.map { it.first.name })
        assertEquals(listOf(3000L), rep.subfolders(File(r, "grande")).map { it.second })
    }

    @Test
    fun spaceAnalyzerCanBeCancelledAndSkipsDirs() {
        val r = dir("r")
        dir("r/.oculta")
        File(r, ".oculta/x.bin").writeBytes(ByteArray(500))
        File(r, "y.bin").writeBytes(ByteArray(7))
        assertNull(SpaceAnalyzer.scan(r, isCancelled = { true }))
        val rep = SpaceAnalyzer.scan(r, skipDir = { it.name.startsWith(".") })!!
        assertEquals(7L, rep.total)
    }

    // ---------- recentes e detalhes ----------

    @Test
    fun recentFinderSortsNewestFirstAndSkipsDirs() {
        val r = dir("r")
        dir("r/.cache")
        val now = System.currentTimeMillis()
        File(r, "novo.txt").apply { writeText("1"); setLastModified(now - 1000) }
        File(r, "meio.txt").apply { writeText("1"); setLastModified(now - 5000) }
        File(r, "velho.txt").apply { writeText("1"); setLastModified(oldTime) }
        File(r, ".cache/lixo.tmp").apply { writeText("1"); setLastModified(now) }
        val found = RecentFinder.find(r, now - 86_400_000L, skipDir = { it.name.startsWith(".") })
        assertEquals(listOf("novo.txt", "meio.txt"), found.map { it.name })
        assertEquals(1, RecentFinder.find(r, now - 86_400_000L, maxResults = 1, skipDir = { it.name.startsWith(".") }).size)
    }

    @Test
    fun describeFolderCountsContent() {
        val r = dir("r")
        dir("r/s1")
        dir("r/s1/s2")
        File(r, "a.bin").writeBytes(ByteArray(10))
        File(r, "s1/b.bin").writeBytes(ByteArray(20))
        val d = FileOps.describe(r)
        assertTrue(d.isDir)
        assertEquals(30L, d.size)
        assertEquals(2, d.files)
        assertEquals(2, d.folders)
        val f = FileOps.describe(File(r, "a.bin"))
        assertFalse(f.isDir)
        assertEquals(10L, f.size)
        assertNotNull(f.file)
    }
}
