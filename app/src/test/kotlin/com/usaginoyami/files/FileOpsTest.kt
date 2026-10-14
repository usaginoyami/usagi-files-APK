package com.usaginoyami.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class FileOpsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dir(name: String) = File(tmp.root, name).apply { mkdirs() }

    @Test
    fun listPutsFoldersFirstAndHidesDotFiles() {
        val a = dir("a")
        File(a, "b.txt").writeText("1")
        File(a, ".oculto").writeText("1")
        dir("a/sub")
        assertEquals(listOf("sub", "b.txt"), FileOps.list(a, false, SortBy.NAME).map { it.name })
        assertEquals(3, FileOps.list(a, true, SortBy.NAME).size)
    }

    @Test
    fun copyAvoidsOverwriting() {
        val a = dir("a")
        val b = dir("b")
        val f = File(a, "foto.png").apply { writeText("x") }
        assertEquals("foto.png", FileOps.copy(f, b).name)
        assertEquals("foto (1).png", FileOps.copy(f, b).name)
    }

    @Test
    fun cannotCopyOrMoveFolderIntoItself() {
        val a = dir("a")
        val sub = dir("a/sub")
        assertThrows(IOException::class.java) { FileOps.copy(a, sub) }
        assertThrows(IOException::class.java) { FileOps.move(a, sub) }
    }

    @Test
    fun moveAndRename() {
        val a = dir("a")
        val b = dir("b")
        val moved = FileOps.move(File(a, "x.txt").apply { writeText("x") }, b)
        assertTrue(moved.exists())
        assertFalse(File(a, "x.txt").exists())
        assertEquals("y.txt", FileOps.rename(moved, "y.txt").name)
        assertThrows(IOException::class.java) { FileOps.rename(File(b, "y.txt"), "a/b") }
    }

    @Test
    fun searchIgnoresCase() {
        val a = dir("a")
        File(a, "Foto-1.jpg").writeText("1")
        dir("a/sub")
        File(a, "sub/foto-2.png").writeText("2")
        File(a, "outro.txt").writeText("3")
        assertEquals(setOf("Foto-1.jpg", "foto-2.png"), FileOps.search(a, "FOTO").map { it.name }.toSet())
    }

    @Test
    fun trashRestoreKeepsExistingFile() {
        val a = dir("a")
        val trash = Trash(dir(".UsagiTrash"))
        val f = File(a, "foto.png").apply { writeText("original") }
        trash.moveToTrash(f)
        assertFalse(f.exists())
        f.writeText("novo")
        val restored = trash.restore(trash.list().single())
        assertEquals("foto (1).png", restored.name)
        assertEquals("original", restored.readText())
        assertEquals("novo", f.readText())
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun trashHandlesFoldersAndEmpty() {
        val trash = Trash(dir(".UsagiTrash"))
        val folder = dir("pasta").also { File(it, "a.txt").writeText("a") }
        val item = trash.moveToTrash(folder)
        assertTrue(item.isDir)
        trash.empty()
        assertTrue(trash.list().isEmpty())
    }

    @Test
    fun findsDuplicatesByContentNotName() {
        val d = dir("d")
        val same = ByteArray(200_000) { (it % 251).toByte() }
        val differsAtEnd = same.copyOf().also { it[199_999] = 1 }
        File(d, "x1.bin").writeBytes(same)
        File(d, "x2.bin").writeBytes(same)
        File(d, "x3.bin").writeBytes(differsAtEnd)
        File(d, "p1.txt").writeText("igual")
        File(d, "p2.txt").writeText("igual")
        File(d, "p3.txt").writeText("difer")
        val groups = DuplicateFinder.find(d)
        assertEquals(2, groups.size)
        assertEquals(setOf("x1.bin", "x2.bin"), groups[0].files.map { it.name }.toSet())
        assertEquals(200_000L, groups[0].wasted)
        assertEquals(setOf("p1.txt", "p2.txt"), groups[1].files.map { it.name }.toSet())
    }

    @Test
    fun formatsSizes() {
        assertEquals("512 B", formatSize(512))
        assertEquals("1,5 KB", formatSize(1536))
        assertEquals("5,0 MB", formatSize(5L * 1024 * 1024))
    }
}
