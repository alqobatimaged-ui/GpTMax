package com.tibatech.gptmax

import com.tibatech.gptmax.core.memory.ProjectMemory
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 9 (2026-12-05 field report: "expand the memory — professional"):
 * beyond the v1 durable store, the memory now SCORES facts (kind weight +
 * recency + frequency + goal relevance − group redundancy), consolidates
 * duplicates into reinforcement, protects pinned facts and exposes
 * pin/forget/stats/inspect. These JVM tests pin the new semantics WITHOUT
 * breaking the v1 contract tests in [ProjectMemoryTests].
 */
class MemoryExpansionTests {

    private fun newMemory(): ProjectMemory =
        ProjectMemory(Files.createTempDirectory("gptmax-memory9").toFile())

    // ------------------------------------------------------ goal-aware recall

    @Test
    fun `goal relevance outranks plain recency`() {
        val mem = newMemory()
        // The App.kt fact is OLDER — only goal relevance can make it win.
        mem.remember("ws", ProjectMemory.KIND_FILE, "previous run edited App.kt")
        mem.remember("ws", ProjectMemory.KIND_FILE, "previous run edited README.md") // newest
        // Without a goal the NEWEST fact is picked (v1 behavior).
        assertTrue(mem.recall("ws", limit = 1)[0].contains("README.md"))
        // With the goal, the older App.kt fact outranks the newer note.
        val lines = mem.recall("ws", limit = 1, goal = "fix App.kt")
        assertTrue(
            "the goal-relevant App.kt fact must win, got: $lines",
            lines[0].contains("App.kt"),
        )
    }

    @Test
    fun `irrelevant goal leaves recency ordering intact`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_RUN, "fact one")
        mem.remember("ws", ProjectMemory.KIND_RUN, "fact two")
        val lines = mem.recall("ws", goal = "completely unrelated subject about kotlin gradle")
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("fact one"))
        assertTrue(lines[1].contains("fact two"))
    }

    @Test
    fun `kind weight floats errors above run notes without a goal`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_RUN, "done: something")
        mem.remember("ws", ProjectMemory.KIND_ERROR, "patch_file App.kt failed: context mismatch")
        // Display order is chronological; SELECTION is what kind weight
        // drives — limit=1 picks exactly one fact.
        assertTrue(mem.recall("ws", limit = 1)[0].contains("[error]"))
    }

    // ------------------------------------------------------ scored eviction

    @Test
    fun `file-fact flood cannot wash out an error fact`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_ERROR, "patch_file on build.gradle keeps failing")
        for (i in 1..(ProjectMemory.MAX_FACTS + 30)) {
            mem.remember("ws", ProjectMemory.KIND_FILE, "previous run edited/read: src/File$i.kt")
        }
        assertEquals(ProjectMemory.MAX_FACTS, mem.count("ws"))
        assertTrue(
            "the error fact must survive the flood",
            mem.inspect("ws").any { it.text.contains("patch_file on build.gradle") },
        )
    }

    @Test
    fun `pinned fact survives eviction even at the lowest kind weight`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_RUN, "user rule: never touch app/src/main/AndroidManifest.xml")
        assertTrue(mem.pin("ws", "never touch"))
        for (i in 1..(ProjectMemory.MAX_FACTS + 30)) {
            mem.remember("ws", ProjectMemory.KIND_RUN, "run note $i")
        }
        assertEquals(ProjectMemory.MAX_FACTS, mem.count("ws"))
        assertTrue(
            "the pinned fact must survive",
            mem.inspect("ws").any { it.text.contains("never touch") },
        )
    }

    @Test
    fun `pin beyond MAX_PINNED is refused`() {
        val mem = newMemory()
        for (i in 1..ProjectMemory.MAX_PINNED) {
            mem.remember("ws", ProjectMemory.KIND_RUN, "special fact $i")
            assertTrue(mem.pin("ws", "special fact $i"))
        }
        mem.remember("ws", ProjectMemory.KIND_RUN, "one more special fact")
        assertFalse(mem.pin("ws", "one more special fact"))
        assertFalse(mem.inspect("ws").first { it.text.contains("one more") }.pinned)
    }

    // ------------------------------------------------------ consolidation

    @Test
    fun `repeated facts consolidate into reinforcement instead of growth`() {
        val mem = newMemory()
        val text = "patch_file App.kt failed: context mismatch at hunk 2"
        mem.remember("ws", ProjectMemory.KIND_ERROR, text)
        mem.remember("ws", ProjectMemory.KIND_ERROR, text)
        mem.remember("ws", ProjectMemory.KIND_ERROR, text)
        val facts = mem.inspect("ws")
        assertEquals(1, facts.size)
        assertEquals(3, facts.single().hits)
        // And recall still renders it exactly like v1.
        assertEquals(listOf("[error] $text"), mem.recall("ws"))
    }

    // ------------------------------------------------------ pin / forget / stats

    @Test
    fun `forget removes only matching facts and returns the count`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_FILE, "previous run edited/read: a.kt")
        mem.remember("ws", ProjectMemory.KIND_FILE, "previous run edited/read: b.kt")
        mem.remember("ws", ProjectMemory.KIND_RUN, "done: ok")
        assertEquals(2, mem.forget("ws", "previous run edited"))
        assertEquals(1, mem.count("ws"))
        assertEquals(0, mem.forget("ws", "nothing-matches"))
    }

    @Test
    fun `unpin and stats report the store honestly`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_ERROR, "e1")
        mem.remember("ws", ProjectMemory.KIND_FILE, "f1")
        mem.remember("ws", ProjectMemory.KIND_FILE, "f2")
        assertTrue(mem.pin("ws", "e1"))
        val stats = mem.stats("ws")
        assertEquals(3, stats.total)
        assertEquals(1, stats.byKind[ProjectMemory.KIND_ERROR])
        assertEquals(2, stats.byKind[ProjectMemory.KIND_FILE])
        assertEquals(1, stats.pinned)
        assertNotNull(stats.oldestAt)
        assertNotNull(stats.newestAt)
        // Unpin restores normal eviction eligibility.
        assertTrue(mem.pin("ws", "e1", pinned = false))
        assertEquals(0, mem.stats("ws").pinned)
    }

    // ------------------------------------------------------ budget

    @Test
    fun `recall respects a character budget without breaking lines`() {
        val mem = newMemory()
        for (i in 1..6) mem.remember("ws", ProjectMemory.KIND_RUN, "fact $i with some padding text")
        val lines = mem.recall("ws", budgetChars = 60)
        assertTrue(lines.isNotEmpty())
        assertTrue(lines.sumOf { it.length } + (lines.size - 1) <= 60)
    }

    // ------------------------------------------------------ backward compatibility

    @Test
    fun `v1 JSON files (kind text at only) decode into v2 with defaults`() {
        val dir = Files.createTempDirectory("gptmax-legacy").toFile()
        val mem = ProjectMemory(dir)
        val key = "ws://legacy"
        // Replicate the v1/v2 on-disk name: SHA-256 prefix of the key.
        val hex = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val legacy = File(dir, "memory-${hex.take(24)}.json")
        legacy.writeText(
            """[{"kind":"run","text":"old format fact","at":1700000000000}]""",
            Charsets.UTF_8,
        )
        val lines = mem.recall(key)
        assertEquals(listOf("[run] old format fact"), lines)
        val fact = mem.inspect(key).single()
        assertEquals(1, fact.hits)
        assertFalse(fact.pinned)
        // And a v2 write on top of a legacy file keeps working.
        mem.remember(key, ProjectMemory.KIND_ERROR, "new era fact")
        assertEquals(2, mem.count(key))
    }

    @Test
    fun `explicit priority overrides the kind default`() {
        val mem = newMemory()
        mem.remember("ws", ProjectMemory.KIND_RUN, "very important run fact", priority = 0.95)
        mem.remember("ws", ProjectMemory.KIND_ERROR, "ordinary error fact")
        // kind weight error=0.90 vs explicit run=0.95 — the run fact outranks
        // despite the default weights saying otherwise (limit=1 picks ONE).
        assertTrue(mem.recall("ws", limit = 1)[0].contains("very important run fact"))
    }
}
