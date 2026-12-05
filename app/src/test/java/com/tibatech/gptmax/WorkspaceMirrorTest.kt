package com.tibatech.gptmax

import com.tibatech.gptmax.core.agent.WorkspaceMirror
import com.tibatech.gptmax.eval.DirWorkspace
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 9: the read-only workspace snapshot that gives allowlisted terminal
 * commands real project files to work on. Pins: sensitive paths never enter
 * the snapshot, junk/build directories are skipped, binary and oversized
 * files are counted and skipped, caps stop the walk HONESTLY (truncated),
 * and the mirrored layout preserves the relative structure commands
 * address with traversal-proof paths.
 */
class WorkspaceMirrorTest {

    private fun seeded(): DirWorkspace {
        val ws = DirWorkspace.inTemp()
        ws.seedFile("src/main/App.kt", "class App\n// TODO wire engine\n")
        ws.seedFile("src/lib/util.kt", "fun helper() = 1\n")
        ws.seedFile("README.md", "# Demo project\n")
        ws.seedFile("docs/guide.md", "# Guide\ncontent line\n")
        ws.seedFile(".env", "API_KEY=super-secret\n") // sensitive: must never mirror
        ws.seedFile(".aws/config", "[default]\nregion=us-east-1\n") // sensitive subtree
        ws.seedFile("build/generated.kt", "// generated junk\n")
        ws.seedFile("node_modules/pkg/index.js", "// dependency junk\n")
        return ws
    }

    @Test
    fun `snapshot mirrors source files and skips sensitive and junk`() = runTest {
        val ws = seeded()
        val staging = Files.createTempDirectory("gptmax-mirror").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging)

        assertTrue(File(staging, "src/main/App.kt").exists())
        assertEquals("class App\n// TODO wire engine\n", File(staging, "src/main/App.kt").readText())
        assertTrue(File(staging, "src/lib/util.kt").exists())
        assertTrue(File(staging, "README.md").exists())
        assertTrue(File(staging, "docs/guide.md").exists())

        assertFalse(File(staging, ".env").exists())
        assertFalse(File(staging, ".aws/config").exists())
        assertFalse(File(staging, "build/generated.kt").exists())
        assertFalse(File(staging, "node_modules/pkg/index.js").exists())

        // Two sensitive entries at the root: the .env FILE and the .aws
        // DIRECTORY (subtree root, never descended into).
        assertEquals(2, result.skippedSensitive)
        assertFalse(result.truncated)
        assertEquals(4, result.filesCopied)
        assertTrue(result.note.contains("workspace snapshot"))
        ws.deleteTree()
        staging.deleteRecursively()
    }

    @Test
    fun `binary files are skipped and counted`() = runTest {
        val ws = DirWorkspace.inTemp()
        ws.seedFile("app/real.kt", "real code\n")
        ws.seedFile("assets/blob.bin", "text\u0000header" + "x".repeat(64))
        val staging = Files.createTempDirectory("gptmax-mirror-bin").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging)
        assertTrue(File(staging, "app/real.kt").exists())
        assertFalse(File(staging, "assets/blob.bin").exists())
        assertEquals(1, result.skippedBinary)
        assertEquals(1, result.filesCopied)
        ws.deleteTree()
        staging.deleteRecursively()
    }

    @Test
    fun `oversized files are skipped and counted`() = runTest {
        val ws = DirWorkspace.inTemp()
        ws.seedFile("src/small.kt", "ok\n")
        ws.seedFile("data/huge.log", "z".repeat(WorkspaceMirror.MAX_FILE_BYTES.toInt() + 1))
        val staging = Files.createTempDirectory("gptmax-mirror-big").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging)
        assertTrue(File(staging, "src/small.kt").exists())
        assertFalse(File(staging, "data/huge.log").exists())
        assertEquals(1, result.skippedOversize)
        ws.deleteTree()
        staging.deleteRecursively()
    }

    @Test
    fun `file cap stops the walk and reports truncation honestly`() = runTest {
        val ws = DirWorkspace.inTemp()
        for (i in 1..5) ws.seedFile("gen/f$i.txt", "file $i\n")
        val staging = Files.createTempDirectory("gptmax-mirror-cap").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging, maxFiles = 2)
        assertEquals(2, result.filesCopied)
        assertTrue(result.truncated)
        assertTrue(result.note.contains("TRUNCATED"))
        ws.deleteTree()
        staging.deleteRecursively()
    }

    @Test
    fun `total byte cap reports truncation`() = runTest {
        val ws = DirWorkspace.inTemp()
        ws.seedFile("a.txt", "x".repeat(1_000))
        ws.seedFile("b.txt", "y".repeat(1_000))
        val staging = Files.createTempDirectory("gptmax-mirror-bytes").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging, maxBytes = 1_500)
        assertEquals(1, result.filesCopied)
        assertTrue(result.truncated)
        ws.deleteTree()
        staging.deleteRecursively()
    }

    @Test
    fun `empty workspace produces an honest empty snapshot`() = runTest {
        val ws = DirWorkspace.inTemp()
        val staging = Files.createTempDirectory("gptmax-mirror-empty").toFile()
        val result = WorkspaceMirror(ws).snapshot(staging)
        assertEquals(0, result.filesCopied)
        assertFalse(result.truncated)
        assertTrue(result.note.contains("0 file(s)"))
        ws.deleteTree()
        staging.deleteRecursively()
    }
}
