package com.usaginoyami.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ToolsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun dir(name: String) = File(tmp.root, name).apply { mkdirs() }
    private val day = 86_400_000L

    // ---------- organizador ----------

    private fun rule(source: File, kind: FileKind? = null, days: Int = 0, name: String = "", dest: String = "Arquivo") =
        OrganizeRule("r1", source.path, kind, days, name, dest)

    @Test
    fun organizerPlansByKindAgeAndName() {
        val d = dir("Download")
        val now = System.currentTimeMillis()
        File(d, "velha.png").apply { writeText("x"); setLastModified(now - 40 * day) }
        File(d, "nova.png").apply { writeText("x"); setLastModified(now) }
        File(d, "velho.pdf").apply { writeText("x"); setLastModified(now - 40 * day) }
        File(d, ".oculto.png").apply { writeText("x"); setLastModified(now - 40 * day) }
        dir("Download/sub")

        assertEquals(listOf("nova.png", "velha.png"), Organizer.plan(rule(d, kind = FileKind.IMAGE), tmp.root, now).files.map { it.name })
        assertEquals(listOf("velha.png"), Organizer.plan(rule(d, kind = FileKind.IMAGE, days = 30), tmp.root, now).files.map { it.name })
        assertEquals(listOf("velho.pdf"), Organizer.plan(rule(d, name = "VELHO"), tmp.root, now).files.map { it.name })
        assertEquals(3, Organizer.plan(rule(d), tmp.root, now).files.size) // sem ocultos nem pastas
    }

    @Test
    fun organizerAppliesAndKeepsExistingFiles() {
        val d = dir("Download")
        File(d, "a.txt").writeText("novo")
        val arquivo = dir("Download/Arquivo")
        File(arquivo, "a.txt").writeText("antigo")
        val plan = Organizer.plan(rule(d, kind = FileKind.OTHER.takeIf { false }), tmp.root)
        var last = 0L
        assertEquals(1, Organizer.apply(plan, OpProgress(report = { done, _, _ -> last = done })))
        assertEquals(4L, last)
        assertEquals("antigo", File(arquivo, "a.txt").readText())
        assertEquals("novo", File(arquivo, "a (1).txt").readText())
        assertFalse(File(d, "a.txt").exists())
    }

    @Test
    fun organizerDestinationIsSubfolderOrFromRoot() {
        val d = dir("Download")
        assertEquals(File(d, "Arquivo"), Organizer.resolveDest(tmp.root, d, "Arquivo"))
        assertEquals(File(tmp.root, "Backup/Prints"), Organizer.resolveDest(tmp.root, d, "/Backup/Prints"))
        assertThrows(IOException::class.java) { Organizer.resolveDest(tmp.root, d, "../fora") }
        assertThrows(IOException::class.java) { Organizer.resolveDest(tmp.root, d, "/a/../../b") }
        assertThrows(IOException::class.java) { Organizer.resolveDest(tmp.root, d, "  ") }
    }

    @Test
    fun organizerDoesNothingWhenDestIsSource() {
        val d = dir("Download")
        File(d, "a.txt").writeText("x")
        assertTrue(Organizer.plan(rule(d, dest = "/Download"), tmp.root).files.isEmpty())
    }

    @Test
    fun organizerRulesRoundTripAndSkipGarbage() {
        val rules = listOf(
            OrganizeRule("1", "/s/Download", FileKind.IMAGE, 30, "print", "Prints"),
            OrganizeRule("2", "/s/DCIM", null, 0, "com\ttab\nquebra", "/Backup"),
        )
        val back = Organizer.decode(Organizer.encode(rules) + "\nlixo\n\n")
        assertEquals(2, back.size)
        assertEquals(rules[0], back[0])
        assertNull(back[1].kind)
        assertEquals("com tab quebra", back[1].nameContains)
        assertTrue(Organizer.decode("").isEmpty())
    }

    // ---------- limpeza ----------

    @Test
    fun cleanupFindsJunkButNotProtectedFolders() {
        val r = dir("r")
        dir("r/DCIM/.thumbnails"); File(r, "DCIM/.thumbnails/t1").writeBytes(ByteArray(300))
        dir("r/Download"); File(r, "Download/app.apk").writeBytes(ByteArray(1000))
        File(r, "Download/foto.jpg").writeBytes(ByteArray(10))
        File(r, "Download/vazio.txt").writeBytes(ByteArray(0))
        File(r, "Download/x.tmp").writeBytes(ByteArray(50))
        dir("r/Pictures")                // padrão do Android, vazia mas protegida
        dir("r/minha-pasta-vazia")
        dir("r/Android/data"); File(r, "Android/data/x.apk").writeBytes(ByteArray(5))
        dir("r/.UsagiTrash"); File(r, ".UsagiTrash/y.apk").writeBytes(ByteArray(5))

        val res = Cleanup.scan(r)!!
        assertEquals(listOf("app.apk"), res.getValue(Cleanup.Category.APK).items.map { it.name })
        assertEquals(1000L, res.getValue(Cleanup.Category.APK).bytes)
        assertEquals(setOf(".thumbnails", "x.tmp"), res.getValue(Cleanup.Category.CACHE).items.map { it.name }.toSet())
        assertEquals(350L, res.getValue(Cleanup.Category.CACHE).bytes)
        assertEquals(listOf("vazio.txt"), res.getValue(Cleanup.Category.EMPTY_FILE).items.map { it.name })
        assertEquals(listOf("minha-pasta-vazia"), res.getValue(Cleanup.Category.EMPTY_DIR).items.map { it.name })
    }

    @Test
    fun cleanupCanBeCancelled() {
        val r = dir("r")
        File(r, "a.apk").writeBytes(ByteArray(1))
        assertNull(Cleanup.scan(r, isCancelled = { true }))
    }

    // ---------- imagens parecidas ----------

    @Test
    fun similarImagesClusterByHammingDistance() {
        val a = File(dir("i"), "a.jpg").apply { writeBytes(ByteArray(100)) }
        val b = File(dir("i"), "b.jpg").apply { writeBytes(ByteArray(300)) }
        val c = File(dir("i"), "c.jpg").apply { writeBytes(ByteArray(50)) }
        val d = File(dir("i"), "d.jpg").apply { writeBytes(ByteArray(10)) }
        val h = 0x0F0F_0F0F_0F0F_0F0FL
        val items = listOf(a to h, b to (h xor 0b11L), c to (h xor 0b1110L), d to h.inv())
        assertEquals(2, SimilarImages.distance(h, h xor 0b11L))

        val tight = SimilarImages.cluster(items, 2)
        assertEquals(1, tight.size)
        assertEquals(listOf("b.jpg", "a.jpg"), tight[0].map { it.name }) // a maior primeiro

        val loose = SimilarImages.cluster(items, 4) // c entra (3 de a, 5 de b, mas a-c ≤ 4)
        assertEquals(listOf("b.jpg", "a.jpg", "c.jpg"), loose.single().map { it.name })
        assertTrue(SimilarImages.cluster(items, 0).isEmpty())
    }

    // ---------- visualizador ----------

    @Test
    fun viewableKinds() {
        val d = dir("v")
        fun f(n: String) = File(d, n).apply { writeText("x") }
        assertEquals(ViewKind.IMAGE, Viewable.kindOf(f("a.JPG")))
        assertEquals(ViewKind.VIDEO, Viewable.kindOf(f("a.mp4")))
        assertEquals(ViewKind.AUDIO, Viewable.kindOf(f("a.mp3")))
        assertEquals(ViewKind.TEXT, Viewable.kindOf(f("a.md")))
        assertNull(Viewable.kindOf(f("a.zip")))
        assertNull(Viewable.kindOf(dir("v/pasta")))
        assertEquals(listOf("a.png", "b.txt"), Viewable.playlist(listOf(f("a.png"), f("c.zip"), f("b.txt"))).map { it.name })
    }

    @Test
    fun textPreviewTruncatesAndDetectsBinary() {
        val d = dir("t")
        val txt = File(d, "a.txt").apply { writeText("olá mundo") }
        assertEquals(Viewable.TextPreview("olá mundo", truncated = false, binary = false), Viewable.readTextPreview(txt))

        val big = File(d, "big.txt").apply { writeText("a".repeat(5000)) }
        val p = Viewable.readTextPreview(big, maxBytes = 1000)
        assertEquals(1000, p.text.length)
        assertTrue(p.truncated)

        val bin = File(d, "x.log").apply { writeBytes(byteArrayOf(65, 0, 66)) }
        assertTrue(Viewable.readTextPreview(bin).binary)
        assertTrue(Viewable.readTextPreview(File(d, "empty.txt").apply { writeText("") }).text.isEmpty())
    }
}
