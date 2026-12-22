package dev.hyperwidgets.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class StoreAndPageTest {
    private fun store() = ProjectStore(File.createTempFile("hwtest", "").apply { delete(); mkdirs() })

    @Test
    fun selectorsCascadeAndInherit() {
        val root = Page.parse(
            "<div class='a' id='x'><p>Текст &amp; <br></p></div>",
            "#x{color:red} .a{color:blue;padding:4px} p{font-size:20px}"
        )
        val paragraph = root.all().first { it.tag == "p" }
        assertEquals("red", root.children[0].style["color"])
        assertEquals("red", paragraph.style["color"])
        assertEquals(null, paragraph.style["padding"])
        assertEquals("Текст &", paragraph.text)
    }

    @Test
    fun historyRestores() {
        val store = store()
        store.create("a", mapOf("index.html" to "1"))
        store.snapshot("a")
        store.write("a", "index.html", "2")
        store.restore("a", store.versions("a").last())
        assertEquals("1", store.read("a", "index.html"))
    }

    @Test
    fun zipRoundTripAndPathTraversal() {
        val store = store()
        store.create("a", mapOf("script.js" to "x"))
        val out = ByteArrayOutputStream()
        store.export(listOf("a"), out)
        assertEquals(listOf("a 2"), store.import(ByteArrayInputStream(out.toByteArray())))
        assertEquals("x", store.read("a 2", "script.js"))

        val bad = ByteArrayOutputStream()
        ZipOutputStream(bad).use { it.putNextEntry(ZipEntry("../script.js")); it.write(1) }
        val rejected = runCatching { store.import(ByteArrayInputStream(bad.toByteArray())) }.isFailure
        assertEquals(true, rejected)
    }
}
