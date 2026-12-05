package com.tibatech.gptmax.core.memory

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Phase 8 (2026-12-05 field report: "the agent must behave like a developer
 * with a strong memory — it understands and strengthens the weak model").
 *
 * Until now every agent run started from zero: the plan was produced from a
 * repository map alone, so a small local model re-discovered the same facts
 * (project layout, files touched last time, what failed and why) on every
 * task — and small models fail exactly when the context is a guess.
 *
 * [ProjectMemory] is a durable, per-workspace fact store in app-private
 * storage:
 *
 * - keyed by the workspace URI (hashed into a safe file name — URIs contain
 *   slashes/colons), so switching projects never mixes memories;
 * - [remember] dedupes identical facts, caps each text at [TEXT_MAX] and
 *   each store at [MAX_FACTS] (oldest evicted) — the file can never grow
 *   unbounded;
 * - [recall] returns the newest facts as `[kind] text` lines the plan prompt
 *   injects verbatim (see [com.tibatech.gptmax.core.prompts.PromptTemplates]);
 * - atomic writes (tmp + rename) and tolerant reads (a corrupted file
 *   degrades to empty, never crashes a run) — the same durability contract
 *   as RunResumeStore;
 * - pure Kotlin (java.io.File + kotlinx.serialization): JVM-testable.
 */
@Serializable
data class MemoryFact(
    val kind: String,
    val text: String,
    val at: Long,
)

class ProjectMemory(private val dir: File) {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Records a fact for [workspaceKey]. Duplicate (kind, text) pairs are
     * ignored; oversized text is capped; the store is capped and evicts the
     * oldest facts. Never throws — a memory failure must not fail a run.
     */
    fun remember(workspaceKey: String?, kind: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        runCatching {
            val file = fileFor(workspaceKey)
            val facts = readFacts(file).toMutableList()
            if (facts.any { it.kind == kind && it.text == clean }) return
            facts += MemoryFact(
                kind = kind.take(KIND_MAX),
                text = clean.take(TEXT_MAX),
                at = System.currentTimeMillis(),
            )
            while (facts.size > MAX_FACTS) facts.removeAt(0)
            writeFacts(file, facts)
        }
    }

    /** Newest [limit] facts as `[kind] text` lines, oldest first. */
    fun recall(workspaceKey: String?, limit: Int = RECALL_LIMIT): List<String> =
        runCatching {
            readFacts(fileFor(workspaceKey))
                .takeLast(limit)
                .map { "[${it.kind}] ${it.text}" }
        }.getOrDefault(emptyList())

    /** Number of stored facts (diagnostics). */
    fun count(workspaceKey: String?): Int =
        runCatching { readFacts(fileFor(workspaceKey)).size }.getOrDefault(0)

    /** Clears one workspace's memory (idempotent). */
    fun clear(workspaceKey: String?) {
        runCatching { fileFor(workspaceKey).delete() }
    }

    private fun readFacts(file: File): List<MemoryFact> =
        if (!file.exists()) emptyList()
        else runCatching {
            json.decodeFromString(
                ListSerializer(MemoryFact.serializer()),
                file.readText(Charsets.UTF_8),
            )
        }.getOrDefault(emptyList())

    private fun writeFacts(file: File, facts: List<MemoryFact>) {
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText(
            json.encodeToString(ListSerializer(MemoryFact.serializer()), facts),
            Charsets.UTF_8,
        )
        if (!tmp.renameTo(file)) tmp.delete()
    }

    /**
     * Workspace URIs contain slashes/colons and can be very long — the
     * on-disk file name is a stable SHA-256 prefix of the key instead.
     */
    private fun fileFor(workspaceKey: String?): File {
        val key = workspaceKey?.trim().orEmpty().ifEmpty { DEFAULT_KEY }
        val hex = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(dir, "memory-${hex.take(24)}.json")
    }

    companion object {
        /** Fact cap per workspace — oldest evicted beyond this. */
        const val MAX_FACTS = 60

        /** Per-fact text cap (chars). */
        const val TEXT_MAX = 280

        /** Per-fact kind cap (chars). */
        const val KIND_MAX = 24

        /** Facts a plan prompt receives by default. */
        const val RECALL_LIMIT = 12

        private const val DEFAULT_KEY = "default"
    }
}
