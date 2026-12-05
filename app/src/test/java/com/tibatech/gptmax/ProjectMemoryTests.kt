package com.tibatech.gptmax

import com.tibatech.gptmax.core.memory.ProjectMemory
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 8 (2026-12-05): the agent must behave like a developer with a strong
 * memory. These JVM tests pin the durable per-workspace fact store that the
 * plan prompt injects: dedupe, caps, eviction, workspace isolation and
 * corrupt-file tolerance.
 */
class ProjectMemoryTests {

    private fun newMemory(): ProjectMemory =
        ProjectMemory(Files.createTempDirectory("gptmax-memory").toFile())

    @Test
    fun `remember then recall returns the fact`() {
        val mem = newMemory()
        mem.remember("ws://project-a", "run", "done: created README.md")
        val lines = mem.recall("ws://project-a")
        assertEquals(listOf("[run] done: created README.md"), lines)
    }

    @Test
    fun `duplicate facts are stored once`() {
        val mem = newMemory()
        mem.remember("ws://a", "file", "previous run edited/read: app/main.kt")
        mem.remember("ws://a", "file", "previous run edited/read: app/main.kt")
        assertEquals(1, mem.count("ws://a"))
    }

    @Test
    fun `blank facts are ignored`() {
        val mem = newMemory()
        mem.remember("ws://a", "run", "   ")
        assertEquals(0, mem.count("ws://a"))
    }

    @Test
    fun `workspaces never mix memories`() {
        val mem = newMemory()
        mem.remember("ws://project-a", "run", "done: A")
        mem.remember("ws://project-b", "run", "done: B")
        assertEquals(listOf("[run] done: A"), mem.recall("ws://project-a"))
        assertEquals(listOf("[run] done: B"), mem.recall("ws://project-b"))
    }

    @Test
    fun `oversized text is capped`() {
        val mem = newMemory()
        mem.remember("ws://a", "run", "x".repeat(10_000))
        val line = mem.recall("ws://a").single()
        assertTrue(line.length <= "[run] ".length + ProjectMemory.TEXT_MAX)
    }

    @Test
    fun `store is capped and evicts the oldest fact`() {
        val mem = newMemory()
        for (i in 1..(ProjectMemory.MAX_FACTS + 10)) {
            mem.remember("ws://a", "run", "fact $i")
        }
        assertEquals(ProjectMemory.MAX_FACTS, mem.count("ws://a"))
        val lines = mem.recall("ws://a", limit = ProjectMemory.MAX_FACTS)
        // The very first fact was evicted; the newest one is present.
        // EXACT whole-line matches: a substring check ("fact 1") would also
        // match "fact 10"…"fact 19" and give a false failure.
        assertTrue(!lines.any { it == "[run] fact 1" })
        assertEquals("[run] fact ${ProjectMemory.MAX_FACTS + 10}", lines.last())
    }

    @Test
    fun `recall respects the limit and returns the NEWEST facts`() {
        val mem = newMemory()
        for (i in 1..20) mem.remember("ws://a", "run", "fact $i")
        val lines = mem.recall("ws://a", limit = 3)
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains("fact 18"))
        assertTrue(lines[2].contains("fact 20"))
    }

    @Test
    fun `corrupt memory file degrades to empty instead of crashing`() {
        val mem = newMemory()
        mem.remember("ws://a", "run", "survivor")
        // Corrupt every stored file directly on disk.
        val dir = Files.createTempDirectory("gptmax-corrupt").toFile()
        // Simulate: a corrupted store file in the SAME directory layout.
        val corrupt = ProjectMemory(dir)
        corrupt.remember("ws://a", "run", "to-be-corrupted")
        dir.listFiles().orEmpty().forEach { f -> f.writeText("{not-json-at-all") }
        assertEquals(0, corrupt.count("ws://a"))
        assertTrue(corrupt.recall("ws://a").isEmpty())
        // And the healthy instance still reads its own file fine.
        assertEquals(listOf("[run] survivor"), mem.recall("ws://a"))
    }

    @Test
    fun `clear removes one workspace only`() {
        val mem = newMemory()
        mem.remember("ws://a", "run", "A")
        mem.remember("ws://b", "run", "B")
        mem.clear("ws://a")
        assertEquals(0, mem.count("ws://a"))
        assertEquals(1, mem.count("ws://b"))
    }

    @Test
    fun `null or empty workspace key falls back to the default store`() {
        val mem = newMemory()
        mem.remember(null, "run", "N")
        assertEquals(listOf("[run] N"), mem.recall(null))
        assertEquals(listOf("[run] N"), mem.recall(""))
    }
}
