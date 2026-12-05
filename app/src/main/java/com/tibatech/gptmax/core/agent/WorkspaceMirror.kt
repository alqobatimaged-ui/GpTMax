package com.tibatech.gptmax.core.agent

import com.tibatech.gptmax.core.guardrails.SensitivePaths
import java.io.File

/**
 * Phase 9 (2026-12-05 field report: "expand the terminal commands —
 * professional"). The missing half of `run_command`.
 *
 * Until now the sandbox executed allowlisted binaries in an EMPTY scratch
 * directory with bare-name arguments only — `grep TODO App.kt` could never
 * find anything because the process could not see the workspace at all.
 * [WorkspaceMirror] fixes that without opening a single hole:
 *
 * - BEFORE a command runs, a READ-ONLY snapshot of the workspace is written
 *   into a staging directory and copied into the per-run scratch cwd, so
 *   `grep -rn TODO app/src`, `find . -name '*.kt'`, `wc -l src/Main.kt` and
 *   `sed -n '1,20p' README.md` operate on REAL project files via relative
 *   paths (validated by the traversal-proof rules in [CommandIsolation]);
 * - the mirror contains PLAIN TEXT FILES ONLY — written by this class from
 *   [WorkspaceOps.read], never linked, so symlink-aliasing (agent-eval
 *   adversarial case 3) has no surface here;
 * - [SensitivePaths.isSensitive] paths (.aws, .ssh, .env*, keystores) are
 *   excluded and counted, exactly like every other read surface;
 * - hard caps bound the work and are reported HONESTLY in
 *   [Result.truncated] — a command that hit the caps is told so it can
 *   narrow its search instead of believing the file is absent;
 * - junk directories (.git, node_modules, build artifacts) are skipped so
 *   the budget is spent on source files.
 *
 * Pure Kotlin over [WorkspaceOps]: JVM-testable with the eval
 * [com.tibatech.gptmax.eval.DirWorkspace].
 */
class WorkspaceMirror(private val workspace: WorkspaceOps) {

    data class Result(
        val filesCopied: Int,
        val bytesCopied: Long,
        val skippedSensitive: Int,
        val skippedBinary: Int,
        val skippedOversize: Int,
        val truncated: Boolean,
    ) {
        /** One line for the model's command output — honest about limits. */
        val note: String = buildString {
            append("workspace snapshot: ")
            append(filesCopied)
            append(" file(s), ")
            append(formatBytes(bytesCopied))
            append(" copied")
            if (skippedSensitive > 0) append("; $skippedSensitive sensitive path(s) excluded")
            if (skippedBinary > 0) append("; $skippedBinary binary skipped")
            if (skippedOversize > 0) append("; $skippedOversize oversized skipped")
            if (truncated) append(" — TRUNCATED (caps reached; some files are absent)")
        }
    }

    /**
     * Writes the snapshot of the whole workspace under [into] (creating it
     * if needed), preserving relative directory structure. Never throws on
     * per-file problems (unreadable files are skipped); caps stop the walk
     * early with [Result.truncated] = true.
     */
    suspend fun snapshot(
        into: File,
        maxFiles: Int = MAX_FILES,
        maxBytes: Long = MAX_TOTAL_BYTES,
        maxFileBytes: Long = MAX_FILE_BYTES,
        maxDepth: Int = MAX_DEPTH,
    ): Result {
        var filesCopied = 0
        var bytesCopied = 0L
        var skippedSensitive = 0
        var skippedBinary = 0
        var skippedOversize = 0
        var truncated = false
        into.mkdirs()

        suspend fun walk(path: String, depth: Int) {
            if (truncated || depth > maxDepth) {
                if (depth > maxDepth) truncated = true
                return
            }
            for (node in workspace.list(path).sortedBy { it.path }) {
                if (truncated) return
                if (SensitivePaths.isSensitive(node.path)) {
                    skippedSensitive++
                    continue // never descend into sensitive subtrees
                }
                if (node.isDir) {
                    if (node.name in BANNED_DIRS) continue // junk: spend the budget on sources
                    walk(node.path, depth + 1)
                    continue
                }
                if (filesCopied >= maxFiles) {
                    truncated = true
                    return
                }
                val content = workspace.read(node.path) ?: continue // unreadable -> skip silently
                if (content.take(BINARY_PROBE_CHARS).contains('\u0000')) {
                    skippedBinary++
                    continue
                }
                val size = content.toByteArray(Charsets.UTF_8).size.toLong()
                if (size > maxFileBytes) {
                    skippedOversize++
                    continue
                }
                if (bytesCopied + size > maxBytes) {
                    truncated = true
                    return
                }
                val target = File(into, node.path)
                target.parentFile?.mkdirs()
                runCatching { target.writeBytes(content.toByteArray(Charsets.UTF_8)) }
                    .onFailure { return } // unwritable staging dir: stop, report what landed
                filesCopied++
                bytesCopied += size
            }
        }

        walk("", 0)
        return Result(
            filesCopied = filesCopied,
            bytesCopied = bytesCopied,
            skippedSensitive = skippedSensitive,
            skippedBinary = skippedBinary,
            skippedOversize = skippedOversize,
            truncated = truncated,
        )
    }

    companion object {
        fun formatBytes(bytes: Long): String = when {
            bytes >= 1 shl 20 -> "%.1f MB".format(bytes / 1_048_576.0)
            bytes >= 1 shl 10 -> "${bytes / 1_024} KB"
            else -> "${bytes}B"
        }

        /** Files mirrored per command execution — matches the grep walk cap. */
        const val MAX_FILES = 300

        /** Total bytes mirrored per command execution. */
        const val MAX_TOTAL_BYTES = 8L * 1_024 * 1_024

        /** A single file larger than this is skipped (binary/large asset). */
        const val MAX_FILE_BYTES = 512L * 1_024

        /** Walk depth for the snapshot. */
        const val MAX_DEPTH = 8

        /** Characters probed for a NUL byte (binary detection). */
        const val BINARY_PROBE_CHARS = 1_024

        /**
         * Directories whose content is never mirrored: version-control
         * internals, dependency caches and build outputs would burn the
         * whole budget on generated junk.
         */
        val BANNED_DIRS = setOf(
            ".git", ".svn", ".hg", ".gradle", ".idea", ".dart_tool",
            "node_modules", "build", "dist", "out", "target",
            "__pycache__", ".venv", "venv", "Pods",
        )
    }
}
