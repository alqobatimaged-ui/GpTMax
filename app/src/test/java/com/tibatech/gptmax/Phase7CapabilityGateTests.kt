package com.tibatech.gptmax

import com.tibatech.gptmax.core.agent.AgentStep
import com.tibatech.gptmax.core.agent.CapabilityClass
import com.tibatech.gptmax.core.agent.CapabilityClassifier
import com.tibatech.gptmax.core.agent.PlanParser
import com.tibatech.gptmax.core.guardrails.ApprovalGate
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.withTimeout

/**
 * Phase 7 (external-review roadmap M5): ONE central, fail-closed capability
 * classifier now answers "does this step need a human decision?".
 *
 * Contract pinned here:
 * - auto-approve covers pure READ and journaled WRITE steps only;
 * - run_command (PROCESS), NETWORK, PUBLISH, CREDENTIAL, MERGE and UNKNOWN
 *   tools are NEVER auto-approved — the gate always waits for a human;
 * - unknown tool names fail CLOSED (gated), so registering a new tool
 *   without classifying it cannot open an approval bypass;
 * - freshly parsed plans AND resume snapshots both re-derive the gate.
 */
class Phase7CapabilityGateTests {

    // ------------------------------------------------------------- classify

    @Test
    fun `read-only tools classify as READ`() {
        assertEquals(setOf(CapabilityClass.READ), CapabilityClassifier.classify("list_dir"))
        assertEquals(setOf(CapabilityClass.READ), CapabilityClassifier.classify("read_file"))
        assertEquals(setOf(CapabilityClass.READ), CapabilityClassifier.classify("grep"))
        assertEquals(setOf(CapabilityClass.READ), CapabilityClassifier.classify("finish"))
    }

    @Test
    fun `workspace writes classify as WRITE`() {
        assertEquals(setOf(CapabilityClass.WRITE), CapabilityClassifier.classify("write_file"))
        assertEquals(setOf(CapabilityClass.WRITE), CapabilityClassifier.classify("patch_file"))
        assertEquals(setOf(CapabilityClass.WRITE), CapabilityClassifier.classify("delete_file"))
    }

    @Test
    fun `run_command is PROCESS and WRITE`() {
        assertEquals(
            setOf(CapabilityClass.PROCESS, CapabilityClass.WRITE),
            CapabilityClassifier.classify("run_command"),
        )
    }

    @Test
    fun `network publish credential and merge names carry their own classes`() {
        assertEquals(setOf(CapabilityClass.NETWORK), CapabilityClassifier.classify("http_request"))
        assertEquals(setOf(CapabilityClass.NETWORK), CapabilityClassifier.classify("fetch_url"))
        assertEquals(setOf(CapabilityClass.NETWORK), CapabilityClassifier.classify("cloud_call"))

        val publish = CapabilityClassifier.classify("publish")
        assertTrue(CapabilityClass.PUBLISH in publish)
        assertTrue(CapabilityClass.NETWORK in publish)

        assertEquals(setOf(CapabilityClass.CREDENTIAL), CapabilityClassifier.classify("store_secret"))
        assertEquals(setOf(CapabilityClass.CREDENTIAL), CapabilityClassifier.classify("use_credential"))

        val merge = CapabilityClassifier.classify("git_push")
        assertTrue(CapabilityClass.MERGE in merge)
    }

    @Test
    fun `unknown tool names fail closed as UNKNOWN`() {
        assertEquals(setOf(CapabilityClass.UNKNOWN), CapabilityClassifier.classify("totally_new_tool"))
        assertEquals(setOf(CapabilityClass.UNKNOWN), CapabilityClassifier.classify(""))
        assertEquals(setOf(CapabilityClass.UNKNOWN), CapabilityClassifier.classify("  "))
        // normalization: whitespace + case are tolerated, but the class is exact
        assertEquals(setOf(CapabilityClass.WRITE), CapabilityClassifier.classify(" Write_File "))
    }

    // ------------------------------------------------------ auto-approve matrix

    @Test
    fun `auto-approve may cover pure READ and journaled WRITE only`() {
        assertTrue(CapabilityClassifier.autoApproveMayCover("list_dir"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("read_file"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("grep"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("finish"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("write_file"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("patch_file"))
        assertTrue(CapabilityClassifier.autoApproveMayCover("delete_file"))
    }

    @Test
    fun `auto-approve never covers process network publish credential merge or unknown`() {
        val never = listOf(
            "run_command",
            "http_request", "fetch_url", "cloud_call", "download_file",
            "publish", "share", "upload", "post_message",
            "store_secret", "use_credential", "read_secret",
            "git_push", "git_merge", "merge_branch",
            "something_not_registered_yet",
        )
        for (tool in never) {
            assertFalse("auto-approve must never cover $tool", CapabilityClassifier.autoApproveMayCover(tool))
        }
    }

    // ------------------------------------------------------ gate integration

    @Test
    fun `auto-approve still covers a write step instantly (phase 6 contract)`() = runTest {
        val gate = ApprovalGate(autoApprove = { true })
        val step = AgentStep(0, "write_file", "{}", "edit", isWrite = true)
        assertTrue(withTimeout(2_000) { gate.request(step, "WRITE a.txt") })
        assertNull(gate.pending.value)
    }

    @Test
    fun `auto-approve never approves a network step — a real human card appears`() = runTest {
        val gate = ApprovalGate(autoApprove = { true })
        val step = AgentStep(0, "http_request", """{"url":"https://example.com"}""", "fetch", isWrite = true)
        val deferred = async { gate.request(step, "HTTP_REQUEST") }
        withTimeout(2_000) { while (gate.pending.value == null) kotlinx.coroutines.yield() }
        // auto-approve did NOT answer — the user is asked
        assertEquals(step, gate.pending.value?.step)
        gate.respond(true)
        assertTrue(deferred.await())
        assertNull(gate.pending.value)
    }

    @Test
    fun `network step can also be rejected by the human`() = runTest {
        val gate = ApprovalGate(autoApprove = { true })
        val step = AgentStep(0, "publish", "{}", "post", isWrite = true)
        val deferred = async { gate.request(step, "PUBLISH") }
        withTimeout(2_000) { while (gate.pending.value == null) kotlinx.coroutines.yield() }
        gate.respond(false)
        assertFalse(deferred.await())
    }

    @Test
    fun `run_command stays gated under auto-approve (phase 6 contract)`() = runTest {
        val gate = ApprovalGate(autoApprove = { true })
        val step = AgentStep(0, "run_command", """{"command":"ls"}""", "list", isWrite = true)
        val deferred = async { gate.request(step, "RUN ls") }
        withTimeout(2_000) { while (gate.pending.value == null) kotlinx.coroutines.yield() }
        assertNotNull(gate.pending.value)
        gate.respond(false)
        assertFalse(deferred.await())
    }

    @Test
    fun `unknown tool suspends the gate even with auto-approve on`() = runTest {
        val gate = ApprovalGate(autoApprove = { true })
        val step = AgentStep(0, "brand_new_tool", "{}", "mystery", isWrite = true)
        val deferred = async { gate.request(step, "BRAND_NEW_TOOL") }
        withTimeout(2_000) { while (gate.pending.value == null) kotlinx.coroutines.yield() }
        gate.respond(true)
        assertTrue(deferred.await())
    }

    // ------------------------------------------------------ plan parser wiring

    @Test
    fun `plan parser gates network publish and unknown steps fail-closed`() {
        val plan = PlanParser.parse(
            """
            ```json
            [
              {"tool": "read_file", "args": {"path": "a.txt"}, "why": "read"},
              {"tool": "write_file", "args": {"path": "b.txt"}, "why": "write"},
              {"tool": "http_request", "args": {"url": "https://x"}, "why": "net"},
              {"tool": "publish", "args": {}, "why": "pub"},
              {"tool": "brand_new_tool", "args": {}, "why": "unknown"}
            ]
            ```
            """.trimIndent(),
        )
        assertEquals(5, plan.size)
        assertFalse("read step stays ungated", plan[0].isWrite)
        assertTrue("write step gated", plan[1].isWrite)
        assertTrue("network step gated", plan[2].isWrite)
        assertTrue("publish step gated", plan[3].isWrite)
        assertTrue("unknown step gated fail-closed", plan[4].isWrite)
    }
}
