package com.tibatech.gptmax.core.benchmark

import com.tibatech.gptmax.core.guardrails.InferenceSafety
import com.tibatech.gptmax.core.router.ChatMessage
import com.tibatech.gptmax.core.router.LlmClient
import com.tibatech.gptmax.core.router.LlmRequest
import com.tibatech.gptmax.core.router.LlmResult
import com.tibatech.gptmax.core.router.Source
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelBenchmarkTest {

    @Test
    fun `parses exact-scored prompts without including the answer key`() {
        val suite = LocalModelBenchmark.parse(challengesJson, answerKeyJson)

        assertEquals("test-v1", suite.benchmarkId)
        assertEquals(listOf("logic-01", "math-01"), suite.cases.map { it.id })
        assertTrue(suite.cases.first().acceptedFinalLines.contains("valid"))
        assertFalse(suite.cases.first().prompt.contains("accepted_final_lines"))
    }

    @Test
    fun `evaluates final answers locally and reports progress`() = runTest {
        val suite = LocalModelBenchmark.parse(challengesJson, answerKeyJson)
        val client = FakeClient(listOf("Reasoning\n**VALID**", "4."))
        val progress = mutableListOf<Pair<Int, Int>>()

        val report = LocalModelBenchmark.evaluate(client, suite) { completed, total ->
            progress += completed to total
        }

        assertEquals("test-v1", report.benchmarkId)
        assertEquals(2, report.passed)
        assertEquals(2, report.total)
        assertTrue(report.failedCaseIds.isEmpty())
        assertEquals(listOf(1 to 2, 2 to 2), progress)
        assertEquals(96, client.requests.first().maxTokens)
        assertEquals(0f, client.requests.first().temperature)
        assertTrue(client.requests.all { request ->
            request.messages.size == 1 && request.messages.single().role == "user"
        })
    }

    @Test
    fun `does not allow cloud inference in the model quality check`() = runTest {
        val client = FakeClient(emptyList(), Source.CLOUD)

        val error = runCatching {
            LocalModelBenchmark.evaluate(
                client,
                LocalBenchmarkSuite(
                    "test-v1",
                    listOf(LocalBenchmarkCase("logic-01", "question", setOf("valid"))),
                ),
            )
        }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertTrue(client.requests.isEmpty())
    }

    @Test
    fun `counts inference failures as failed cases`() = runTest {
        val client = FakeClient(
            listOf(InferenceSafety.failure("engine not loaded"), "4"),
        )

        val report = LocalModelBenchmark.evaluate(
            client,
            LocalModelBenchmark.parse(challengesJson, answerKeyJson),
        )

        assertEquals(1, report.passed)
        assertEquals(listOf("logic-01"), report.failedCaseIds)
    }

    private class FakeClient(
        private val responses: List<String>,
        override val source: Source = Source.LOCAL,
    ) : LlmClient {
        val requests = mutableListOf<LlmRequest>()

        override suspend fun stream(request: LlmRequest, onDelta: (String) -> Unit): LlmResult {
            requests += request
            val text = responses[requests.lastIndex]
            onDelta(text)
            return LlmResult(text, source)
        }
    }

    private companion object {
        val challengesJson = """
            {
              "benchmark_id": "test-v1",
              "cases": [
                {"id":"logic-01","category":"logic","scoring":"exact","max_score":1,"prompt":"logic prompt"},
                {"id":"proof-01","category":"math","scoring":"manual","max_score":4,"prompt":"proof prompt"},
                {"id":"math-01","category":"math","scoring":"exact","max_score":1,"prompt":"math prompt"}
              ]
            }
        """.trimIndent()

        val answerKeyJson = """
            {
              "benchmark_id": "test-v1",
              "cases": {
                "logic-01":{"accepted_final_lines":["VALID"]},
                "proof-01":{"rubric":["review proof"]},
                "math-01":{"accepted_final_lines":["4"]}
              }
            }
        """.trimIndent()
    }
}
