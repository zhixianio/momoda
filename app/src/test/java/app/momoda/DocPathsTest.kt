package app.momoda

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DocPathsTest {

    private val root = Files.createTempDirectory("momoda-paths").toFile().canonicalFile
    private val dir = File(root, "Documents/momoda").apply { mkdirs() }

    @After fun cleanup() { root.deleteRecursively() }

    // ---------- key / isInside / fileFor ----------

    @Test fun keyInsideIsRelative() {
        assertEquals("a.md", DocPaths.key(File(dir, "a.md"), dir))
        assertEquals("notes/1104/会议.md", DocPaths.key(File(dir, "notes/1104/会议.md"), dir))
    }

    @Test fun keyOutsideUsesExtPrefix() {
        val outside = File(root, "Downloads/a.md")
        assertEquals("@ext:${outside.absolutePath}", DocPaths.key(outside, dir))
    }

    @Test fun isInsideRequiresPathBoundary() {
        assertTrue(DocPaths.isInside(File(dir, "a.md"), dir))
        assertTrue(DocPaths.isInside(File(dir, "notes/a.md"), dir))
        assertFalse(DocPaths.isInside(File(root, "Documents/momoda2/a.md"), dir))
        assertFalse(DocPaths.isInside(File(root, "Downloads/a.md"), dir))
    }

    @Test fun fileForRestoresInsideAndExternalKeys() {
        assertEquals(File(dir, "notes/a.md"), DocPaths.fileFor("notes/a.md", dir))
        assertEquals(File("/storage/emulated/0/Download/a.md"), DocPaths.fileFor("@ext:/storage/emulated/0/Download/a.md", dir))
    }

    // ---------- normalizeExternal ----------

    @Test fun normalizeMapsCaseInsensitiveInsidePathToDir() {
        val lower = File(root, "documents/momoda/notes/x.md")
        val normalized = DocPaths.normalizeExternal(lower, dir)
        assertEquals(File(dir, "notes/x.md").path, normalized.path)
        assertTrue(DocPaths.isInside(normalized, dir))
        assertEquals("notes/x.md", DocPaths.key(normalized, dir))
    }

    @Test fun normalizeResolvesSymlinkIntoDocumentDir() {
        val file = File(dir, "x.md").apply { writeText("# x") }
        val link = File(root, "link")
        Files.createSymbolicLink(link.toPath(), File(root, "Documents").toPath())
        val viaLink = File(link, "momoda/x.md")
        val normalized = DocPaths.normalizeExternal(viaLink, dir)
        assertEquals(file.canonicalPath, normalized.canonicalPath)
        assertTrue(DocPaths.isInside(normalized, dir))
        assertEquals("x.md", DocPaths.key(normalized, dir))
    }

    @Test fun normalizeLeavesOutsidePathUntouched() {
        File(root, "Downloads/notes").mkdirs()
        val outside = File(root, "Downloads/notes/x.md").apply { writeText("# x") }
        val normalized = DocPaths.normalizeExternal(outside, dir)
        assertEquals(outside.canonicalPath, normalized.path)
        assertFalse(DocPaths.isInside(normalized, dir))
        assertEquals("@ext:${normalized.absolutePath}", DocPaths.key(normalized, dir))
    }

    @Test fun normalizeDoesNotMatchSiblingWithSharedPrefix() {
        File(root, "Documents/momoda2").mkdirs()
        val sibling = File(root, "Documents/momoda2/a.md").apply { writeText("# a") }
        val normalized = DocPaths.normalizeExternal(sibling, dir)
        assertEquals(sibling.canonicalPath, normalized.path)
        assertFalse(DocPaths.isInside(normalized, dir))
    }

    @Test fun normalizeDirItselfReturnsDir() {
        val variant = File(root, "documents/MOMODA")
        assertEquals(dir, DocPaths.normalizeExternal(variant, dir))
    }

    // ---------- fileFromDocumentId ----------

    private val shared = File("/storage/emulated/0")

    @Test fun rawDownloadIdIsAbsolutePath() {
        assertEquals(
            File("/storage/emulated/0/Download/a.md"),
            DocPaths.fileFromDocumentId("raw:/storage/emulated/0/Download/a.md", shared)
        )
    }

    @Test fun primaryIdMapsToSharedRoot() {
        assertEquals(
            File("/storage/emulated/0/Documents/notes/a.md"),
            DocPaths.fileFromDocumentId("primary:Documents/notes/a.md", shared)
        )
    }

    @Test fun homeIdMapsToDocumentsDirectory() {
        assertEquals(
            File("/storage/emulated/0/Documents/sub/a.md"),
            DocPaths.fileFromDocumentId("home:sub/a.md", shared)
        )
    }

    @Test fun volumeIdMapsToStorageVolume() {
        assertEquals(
            File("/storage/1234-ABCD/notes/a.md"),
            DocPaths.fileFromDocumentId("1234-ABCD:notes/a.md", shared)
        )
    }

    @Test fun rejectsNonMarkdownAndMalformedIds() {
        assertNull(DocPaths.fileFromDocumentId("primary:Documents/a.txt", shared))
        assertNull(DocPaths.fileFromDocumentId("raw:/storage/emulated/0/Download/a.zip", shared))
        assertNull(DocPaths.fileFromDocumentId("1234", shared))
        assertNull(DocPaths.fileFromDocumentId(":a.md", shared))
    }
}
