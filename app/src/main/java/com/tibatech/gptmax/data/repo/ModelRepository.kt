package com.tibatech.gptmax.data.repo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * GGUF model catalog + downloader. Sizes are the exact LFS byte counts of the
 * Q4_K_M artifacts (HuggingFace `tree` API), and `sha256` is the LFS `oid` of
 * the same file — every download is verified against it before the file is
 * finalized (release gate; see docs/PLAY-RELEASE.md).
 *
 * The catalog matches the report's on-device tiering:
 *   0.5B instant assistant -> 1.5B light coder -> 3B default coder ->
 *   7B flagship devices -> 15B-A2.5B MoE coding flagship (12 GB+ RAM)
 *   -> (cloud tier beyond that). `minicpm5-2b` is the project-owner-designated
 *   default agent-eval benchmark model (docs/AGENT-EVAL.md §6, Phase C).
 *   MiniCPM5 family: Apache-2.0, verified 2026-12-04 from the OpenBMB HF cards.
 */
data class ModelCatalogEntry(
    val id: String,
    val displayName: String,
    val repo: String,
    val fileName: String,
    val sizeBytes: Long,
    val minRamGb: Int,
    val role: String,
    val sha256: String,
) {
    val url: String get() = "https://huggingface.co/$repo/resolve/main/$fileName"
}

object ModelCatalog {
    val entries = listOf(
        ModelCatalogEntry(
            id = "qwen25-coder-0.5b",
            displayName = "Qwen2.5-Coder-0.5B-Instruct",
            repo = "bartowski/Qwen2.5-Coder-0.5B-Instruct-GGUF",
            fileName = "Qwen2.5-Coder-0.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 397_808_288L,
            minRamGb = 1,
            role = "Instant chat + autocomplete",
            sha256 = "0128e77564e43d40682f82d7ebe8a9abdf0c24c8f55fa85629f8cc156b1b6560",
        ),
        ModelCatalogEntry(
            id = "qwen25-coder-1.5b",
            displayName = "Qwen2.5-Coder-1.5B-Instruct",
            repo = "bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF",
            fileName = "Qwen2.5-Coder-1.5B-Instruct-Q4_K_M.gguf",
            sizeBytes = 986_048_800L,
            minRamGb = 2,
            role = "Light local coder",
            sha256 = "f530705d447660a4336c329981af164b471b60b974b1d808d57e8ec9fe23b239",
        ),
        ModelCatalogEntry(
            id = "minicpm5-2b",
            displayName = "MiniCPM5-2B (OpenBMB)",
            repo = "openbmb/MiniCPM5-2B-GGUF",
            fileName = "MiniCPM5-2B-Q4_K_M.gguf",
            sizeBytes = 1_561_318_368L,
            minRamGb = 2,
            role = "Agent-eval benchmark default (Phase C) + light coder",
            sha256 = "ec2d5801640099e97d8d7e8003ad4d81f336e757811f03a26173dddf386602fd",
        ),
        ModelCatalogEntry(
            id = "qwen25-coder-3b",
            displayName = "Qwen2.5-Coder-3B-Instruct",
            repo = "bartowski/Qwen2.5-Coder-3B-Instruct-GGUF",
            fileName = "Qwen2.5-Coder-3B-Instruct-Q4_K_M.gguf",
            sizeBytes = 1_929_903_360L,
            minRamGb = 4,
            role = "Default local coder (recommended)",
            sha256 = "3da3afe6cf5c674ac195803ea0dd6fee7e1c228c2105c1ce8c66890d1d4ab460",
        ),
        ModelCatalogEntry(
            id = "qwen25-coder-7b",
            displayName = "Qwen2.5-Coder-7B-Instruct",
            repo = "bartowski/Qwen2.5-Coder-7B-Instruct-GGUF",
            fileName = "Qwen2.5-Coder-7B-Instruct-Q4_K_M.gguf",
            sizeBytes = 4_683_074_336L,
            minRamGb = 8,
            role = "Flagship devices — strongest fully-local tier",
            sha256 = "1664fccab734674a50763490a8c6931b70e3f2f8ec10031b54806d30e5f956b6",
        ),
        ModelCatalogEntry(
            id = "minicpm5-15b-a25b",
            displayName = "MiniCPM5-15B-A2.5B (OpenBMB MoE)",
            repo = "openbmb/MiniCPM5-15B-A2.5B-Q4_K_M-LCO-GGUF",
            fileName = "MiniCPM5-15B-A2_5B-Q4_K_M-LCO.gguf",
            sizeBytes = 9_186_770_944L,
            minRamGb = 12,
            role = "Coding flagship, 12 GB+ RAM — MoE 15B total / 2.5B active",
            sha256 = "82d72ba2decf548fc9d779d58f981723cf97d8c6db65f683833fa87aff1684f7",
        ),
        ModelCatalogEntry(
            id = "smollm2-1.7b",
            displayName = "SmolLM2-1.7B-Instruct",
            repo = "bartowski/SmolLM2-1.7B-Instruct-GGUF",
            fileName = "SmolLM2-1.7B-Instruct-Q4_K_M.gguf",
            sizeBytes = 1_055_609_824L,
            minRamGb = 2,
            role = "Ultra-light general assistant",
            sha256 = "77665ea4815999596525c636fbeb56ba8b080b46ae85efef4f0d986a139834d7",
        ),
    )

    fun byId(id: String): ModelCatalogEntry? = entries.firstOrNull { it.id == id }
}

sealed class DownloadState {
    data class Progress(val bytes: Long, val total: Long) : DownloadState() {
        val fraction: Float get() = if (total > 0) bytes.toFloat() / total else 0f
    }
    data class Done(val file: File) : DownloadState()
    data class Error(val message: String) : DownloadState()
}

/**
 * Download integrity helpers. Pure JVM so the unit-test suite can pin the
 * behavior without Android or network dependencies.
 */
object DownloadIntegrity {

    /** Lowercase 64-char hex of a completed [MessageDigest] digest. */
    fun hexOf(digest: ByteArray): String =
        digest.joinToString("") { "%02x".format(it) }

    /**
     * True when [actualHex] equals the expected lowercase SHA-256. Compares
     * in constant time (MessageDigest.isEqual) and rejects malformed input
     * (wrong length / non-hex) so a corrupt expected value can never pass.
     */
    fun matches(expected: String, actualHex: String): Boolean {
        val e = expected.trim().lowercase()
        val a = actualHex.trim().lowercase()
        if (!HEX_64.matches(e) || !HEX_64.matches(a)) return false
        return MessageDigest.isEqual(e.toByteArray(), a.toByteArray())
    }

    private val HEX_64 = Regex("^[0-9a-f]{64}$")
}

class ModelRepository(private val context: Context) {

    private val client = OkHttpClient.Builder().build()

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    fun installed(): List<File> = modelsDir.listFiles { f -> f.extension == "gguf" }
        ?.sortedByDescending { it.length() } ?: emptyList()

    fun installedPathFor(entry: ModelCatalogEntry): File? =
        installed().firstOrNull { it.name.equals(entry.fileName, ignoreCase = true) }

    /**
     * Streams the GGUF to app-private storage with progress events. The
     * stream is hashed while it is written and verified against the catalog
     * SHA-256 BEFORE the `.part` file is renamed into place — a corrupted or
     * tampered artifact is never exposed to the engine.
     */
    fun download(entry: ModelCatalogEntry): Flow<DownloadState> = flow {
        val target = File(modelsDir, entry.fileName)
        val tmp = File(modelsDir, "${entry.fileName}.part")
        try {
            val request = Request.Builder().url(entry.url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    emit(DownloadState.Error("HTTP ${response.code} — ${entry.url}"))
                    return@flow
                }
                val total = response.body?.contentLength() ?: entry.sizeBytes
                val input = response.body?.byteStream()
                    ?: run { emit(DownloadState.Error("empty body")); return@flow }
                val digest = MessageDigest.getInstance("SHA-256")
                input.use { stream ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(256 * 1024)
                        var bytes = 0L
                        var lastEmit = 0L
                        while (true) {
                            val n = stream.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            bytes += n
                            if (bytes - lastEmit > 8 * 1024 * 1024) {
                                lastEmit = bytes
                                emit(DownloadState.Progress(bytes, total))
                            }
                        }
                    }
                }
                val actual = DownloadIntegrity.hexOf(digest.digest())
                if (!DownloadIntegrity.matches(entry.sha256, actual)) {
                    runCatching { tmp.delete() }
                    emit(
                        DownloadState.Error(
                            "SHA-256 mismatch for ${entry.fileName}: " +
                                "expected ${entry.sha256}, got $actual"
                        )
                    )
                    return@flow
                }
            }
            if (tmp.renameTo(target)) {
                emit(DownloadState.Done(target))
            } else {
                emit(DownloadState.Error("could not finalize ${target.name}"))
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            emit(DownloadState.Error(t.message ?: t.javaClass.simpleName))
        }
    }.flowOn(Dispatchers.IO)

    fun delete(file: File): Boolean = runCatching { file.delete() }.getOrDefault(false)
}
