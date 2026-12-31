package dev.klaiber.cirrus

import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace
import dev.klaiber.cirrus.domain.files.ScratchpadBrowser
import dev.klaiber.cirrus.domain.tools.TurnContext
import dev.klaiber.cirrus.domain.tools.shell.ShellWorkspace
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.Socket
import java.net.URI
import java.nio.file.Files

class WorkspaceTest {
    @get:Rule val folder = TemporaryFolder()
    private val project by lazy { ProjectWorkspace(File(folder.root, "projects")) }

    private fun fetch(path: String = "", host: String? = null, method: String = "GET"): String {
        val uri = URI(requireNotNull(project.preview.address.value))
        return Socket(uri.host, uri.port).use {
            it.soTimeout = 3000
            val target = if (path.startsWith('/')) path else uri.path + path
            val name = host ?: uri.authority
            it.getOutputStream().write("$method $target HTTP/1.1\r\nHost: $name\r\n\r\n".toByteArray())
            it.getInputStream().bufferedReader().readText()
        }
    }

    @Test
    fun previewWarnsAboutSiteEditsUntilTheSnapshotIsReplaced() {
        project.save("site/index.html", "original".toByteArray())
        project.preview.use {
            project.startPreview()
            val link = it.address.value
            project.save("notes.txt", "private".toByteArray())
            assertFalse(project.previewNeedsRefresh.value)
            project.saveEdit("site/index.html", "original", "updated")
            assertTrue(project.previewNeedsRefresh.value)
            assertTrue(fetch("").endsWith("original"))
            project.startPreview()
            assertFalse(project.previewNeedsRefresh.value)
            assertNotEquals(link, it.address.value)
            assertTrue(fetch("").endsWith("updated"))
        }
    }

    @Test
    fun previewResolvesNestedIndexesAndCannotOutliveDeletion() {
        project.save("site/index.html", "home".toByteArray())
        project.save("site/notes/index.html", "nested".toByteArray())
        project.preview.use {
            project.startPreview()
            assertTrue(fetch("notes/?tab=1").endsWith("nested"))
            assertTrue(fetch("missing/").startsWith("HTTP/1.1 404"))
            project.delete("site/notes/index.html")
            assertNull(it.address.value)
            assertFalse(project.root.resolve("site/notes").exists())
            assertEquals("home", project.read("site/index.html"))
        }
    }

    @Test
    fun aFullWorkspaceRejectsNewTreesAndNeverUndercountsExistingFiles() {
        project.root.mkdirs()
        repeat(256) { project.root.resolve("file$it").writeText("v1") }
        assertTrue(runCatching { project.save("unused/tree/new", byteArrayOf()) }.isFailure)
        assertFalse(project.root.resolve("unused").exists())
        project.saveEdit("file0", "v1", "v2")
        project.root.resolve("extra").writeText("outside edit")
        assertTrue(runCatching { project.saveEdit("file0", "v2", "v3") }.isFailure)
        assertEquals("v2", project.read("file0"))
        project.delete("extra")
        project.delete("file1")
        project.save("new", byteArrayOf())
        assertEquals(256, project.files().size)
    }

    @Test
    fun toolArgumentsCannotAccidentallyReplaceContent() = runBlocking {
        val tools = project.tools(ScratchpadBrowser(ShellWorkspace(folder.newFolder("arguments"))))
        project.save("notes", "original".toByteArray())
        for (fields in listOf(
            """"text": 42""",
            """"text": "new", "source": "other", "topic": "topic"""",
            """"text": "new", "topic": "topic"""",
            """"text": null""",
            """"source": "a"""",
        )) {
            val args = Json.parseToJsonElement("""{"path":"notes","replace":true,$fields}""").jsonObject
            assertTrue(fields, "error" in tools.last().execute(args))
            assertEquals("original", project.read("notes"))
        }
        assertTrue("error" in tools.last().execute(buildJsonObject {
            put("path", "new"); put("text", "new"); put("replace", "true")
        }))
        assertTrue("error" in tools.first().execute(buildJsonObject { put("path", false) }))
        assertEquals(listOf("notes"), project.files())
    }

    @Test
    fun linkedTopicsAreNeverReadImportedOrFollowedDuringCleanup() {
        if (System.getProperty("os.name").orEmpty().startsWith("Windows")) return
        val scratch = ShellWorkspace(folder.newFolder("links"))
        val pad = scratch.scratchpad("first")
        val topic = pad.topicDirectory("normal")
        val outside = folder.newFolder("outside")
        val original = outside.resolve("notes").apply { writeText("keep") }
        Files.createSymbolicLink(requireNotNull(topic.parentFile).resolve("linked").toPath(), outside.toPath())
        Files.createSymbolicLink(topic.resolve("nested").toPath(), outside.toPath())
        val browser = ScratchpadBrowser(scratch)
        assertNull(browser.file("first", "linked", "notes"))
        assertNull(browser.file("first", "normal", "nested/notes"))
        assertTrue(browser.topics("first").isEmpty())
        assertTrue(runCatching { project.copyFromChat(browser, "first", "linked", "notes", "copy") }.isFailure)
        assertEquals(0, scratch.clear())
        assertEquals("keep", original.readText())
    }

    @Test
    fun onlyReviewedSiteFilesAppearAndLinksRotate() {
        assertNull(project.preview.address.value)
        assertTrue(runCatching { project.startPreview() }.isFailure)
        project.save("site/index.html", "version one".toByteArray())
        project.save("site/styles/file name.css", "body{}".toByteArray())
        project.save("site/notes.txt", "secret".toByteArray())
        project.save("private.html", "private".toByteArray())
        project.preview.use {
            project.startPreview()
            val old = URI(it.address.value!!)
            assertEquals("127.0.0.1", old.host)
            assertTrue(fetch().endsWith("version one"))
            assertTrue(fetch("styles/file%20name.css?v=1").contains("Content-Type: text/css"))
            assertTrue(fetch(method = "HEAD").endsWith("\r\n\r\n"))
            assertTrue(fetch().contains("Content-Security-Policy:"))
            assertTrue(fetch(method = "POST").startsWith("HTTP/1.1 405"))
            assertTrue(fetch(host = "attacker.example").startsWith("HTTP/1.1 403"))
            for (bad in listOf("/", "/index.html", "notes.txt", "../private.html", "%2e%2e/private.html", "private.html")) {
                assertTrue(fetch(bad).startsWith("HTTP/1.1 404"))
            }
            project.save("site/index.html", "updated".toByteArray(), true)
            assertTrue(fetch().endsWith("version one"))
            project.startPreview()
            assertTrue(fetch().endsWith("updated"))
            assertTrue(fetch(old.path).startsWith("HTTP/1.1 404"))
            assertFalse(runCatching { Socket(old.host, old.port).close() }.isSuccess)
        }
        assertNull(project.preview.address.value)
    }

    @Test
    fun refusesEscapeLinksOversizeAndAccidentalReplacement() {
        for (path in listOf("../a", "/a", "CON.txt", "site/.env", "a//b", "C:/users", "a\\b", "a/b.")) {
            assertTrue(path, runCatching { project.save(path, byteArrayOf()) }.isFailure)
        }
        assertTrue(runCatching { project.save("big", ByteArray(1048577)) }.isFailure)
        project.save("a", "ok".toByteArray())
        assertTrue(runCatching { project.save("a", byteArrayOf()) }.isFailure)
        assertEquals("ok", project.read("a"))
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) {
            Files.createSymbolicLink(project.root.resolve("site").toPath(), folder.root.toPath())
            assertTrue(runCatching { project.save("site/out.html", byteArrayOf()) }.isFailure)
            assertTrue(runCatching { project.startPreview() }.isFailure)
        }
        project.delete("a")
        assertTrue(project.files().isEmpty())
    }

    @Test
    fun manualCopyDoesNotOverwriteAndEditingChecksForConcurrentChanges() {
        val scratch = ShellWorkspace(folder.newFolder("manual"))
        val browser = ScratchpadBrowser(scratch)
        val file = scratch.scratchpad("first").topicDirectory("demo").resolve("notes.md")
        file.writeText("one")
        fun copy(chat: String) = project.copyFromChat(browser, chat, "demo", "notes.md", "notes.md")
        assertTrue(runCatching { copy("second") }.isFailure)
        copy("first")
        file.writeText("two")
        assertTrue(runCatching { copy("first") }.isFailure)
        assertEquals("one", project.read("notes.md"))
        project.saveEdit("notes.md", "one", "three")
        assertTrue(runCatching { project.saveEdit("notes.md", "one", "four") }.isFailure)
        assertEquals("three", project.read("notes.md"))
    }

    @Test
    fun promotesOnlyCurrentChatAndSurvivesScratchCleanup() = runBlocking {
        val scratch = ShellWorkspace(folder.newFolder("scratch"))
        val tools = project.tools(ScratchpadBrowser(scratch))
        assertTrue(tools.last().writes)
        val file = scratch.scratchpad("first").topicDirectory("demo").resolve("file.html")
        file.writeText("hello")
        val params = buildJsonObject {
            put("topic", "demo")
            put("source", "file.html")
            put("path", "site/index.html")
        }
        assertTrue("error" in tools.last().execute(params, TurnContext("second")))
        assertTrue("saved" in tools.last().execute(params, TurnContext("first")))
        scratch.clear()
        assertTrue("hello" in tools.first().execute(params, TurnContext("second")))
        assertEquals("hello", ProjectWorkspace(project.root).read("site/index.html"))
    }
}
