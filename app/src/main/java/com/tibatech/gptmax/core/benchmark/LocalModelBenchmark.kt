package com.tibatech.gptmax.core.benchmark

import com.tibatech.gptmax.core.guardrails.InferenceSafety
import com.tibatech.gptmax.core.router.ChatMessage
import com.tibatech.gptmax.core.router.LlmClient
import com.tibatech.gptmax.core.router.LlmRequest
import com.tibatech.gptmax.core.router.Source
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class LocalBenchmarkCase(
    val id: String,
    val prompt: String,
    val acceptedFinalLines: Set<String>,
)

data class LocalBenchmarkSuite(
    val benchmarkId: String,
    val cases: List<LocalBenchmarkCase>,
)

data class LocalBenchmarkReport(
    val benchmarkId: String,
    val passed: Int,
    val total: Int,
    val failedCaseIds: List<String>,
)

object LocalModelBenchmark {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(challengesJson: String, answerKeyJson: String): LocalBenchmarkSuite {
        val challenge = json.decodeFromString<ChallengeDocument>(challengesJson)
        val answerKey = json.decodeFromString<AnswerKeyDocument>(answerKeyJson)
        require(challenge.benchmarkId == answerKey.benchmarkId) {
            "benchmark challenge and answer key versions do not match"
        }

        val challengeIds = challenge.cases.map { it.id }
        require(challengeIds.size == challengeIds.toSet().size) {
            "benchmark case ids must be unique"
        }
        require(challengeIds.toSet() == answerKey.cases.keys) {
            "benchmark challenge and answer key cases do not match"
        }
        require(challenge.cases.all { it.scoring == "exact" || it.scoring == "manual" }) {
            "benchmark contains an unknown scoring mode"
        }

        val exactCases = challenge.cases
            .filter { it.scoring == "exact" }
            .map { case ->
                require(case.id.isNotBlank() && case.prompt.isNotBlank()) {
                    "benchmark case id and prompt must not be blank"
                }
                val accepted = answerKey.cases.getValue(case.id).acceptedFinalLines
                require(accepted.isNotEmpty()) {
                    "exact benchmark case ${case.id} has no accepted answers"
                }
                LocalBenchmarkCase(
                    id = case.id,
                    prompt = case.prompt,
                    acceptedFinalLines = accepted.map(::normalize).toSet(),
                )
            }
        require(exactCases.isNotEmpty()) { "benchmark has no exact-scored cases" }
        return LocalBenchmarkSuite(challenge.benchmarkId, exactCases)
    }

    suspend fun evaluate(
        client: LlmClient,
        suite: LocalBenchmarkSuite,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): LocalBenchmarkReport {
        require(client.source == Source.LOCAL) {
            "model benchmark must run against the local engine"
        }
        require(suite.cases.isNotEmpty()) { "benchmark has no cases" }
        require(suite.cases.map { it.id }.toSet().size == suite.cases.size) {
            "benchmark case ids must be unique"
        }

        val failed = mutableListOf<String>()
        suite.cases.forEachIndexed { index, case ->
            val result = client.complete(
                LlmRequest(
                    messages = listOf(ChatMessage(role = "user", content = case.prompt)),
                    maxTokens = 96,
                    temperature = 0f,
                ),
            )
            val passed = result.source == Source.LOCAL &&
                !InferenceSafety.isFailureText(result.text) &&
                normalize(result.text) in case.acceptedFinalLines
            if (!passed) failed += case.id
            onProgress(index + 1, suite.cases.size)
        }

        return LocalBenchmarkReport(
            benchmarkId = suite.benchmarkId,
            passed = suite.cases.size - failed.size,
            total = suite.cases.size,
            failedCaseIds = failed,
        )
    }

    private fun normalize(text: String): String =
        text.lineSequence()
            .map { it.trim() }
            .lastOrNull { it.isNotEmpty() }
            .orEmpty()
            .trim('`', '*', '_', ' ', '\t', '\r', '\n', '.', '。', '!', '！', '?', '？', ':', '：')
            .lowercase()

    @Serializable
    private data class ChallengeDocument(
        @SerialName("benchmark_id") val benchmarkId: String,
        val cases: List<ChallengeCase>,
    )

    @Serializable
    private data class ChallengeCase(
        val id: String,
        val scoring: String,
        val prompt: String,
    )

    @Serializable
    private data class AnswerKeyDocument(
        @SerialName("benchmark_id") val benchmarkId: String,
        val cases: Map<String, AnswerKeyCase>,
    )

    @Serializable
    private data class AnswerKeyCase(
        @SerialName("accepted_final_lines") val acceptedFinalLines: List<String> = emptyList(),
    )
}
