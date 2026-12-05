package com.tibatech.gptmax.core.prompts

import com.tibatech.gptmax.core.agent.AgentStep
import com.tibatech.gptmax.core.router.ChatMessage

/**
 * System prompts for the agent loop: Plan -> Context -> Act -> Validate ->
 * Review (human approval gate on writes). English prompts on purpose —
 * coding models score best on them; user-facing strings stay localized.
 *
 * Phase 8 (2026-12-05 field report: "strengthen the weak model"):
 * - the plan prompts accept [memoryLines] — durable facts recorded by
 *   previous runs (project layout, files touched, what failed) are injected
 *   verbatim, so a small local model plans from EVIDENCE instead of guesses;
 * - [planRepairSystem] is the one-shot corrective scaffold: when the model's
 *   plan is not parseable, the agent re-asks ONCE quoting the bad output
 *   with an exact format example — most small-model formatting failures
 *   convert to a valid plan instead of failing the run.
 */
object PromptTemplates {

    const val TOOLS_HINT = """Available tools:
- list_dir(path)          -> file listing
- read_file(path)         -> file content
- write_file(path, content) -> create/overwrite a file (requires user approval)
- patch_file(path, diff)  -> apply a unified diff to an EXISTING file; context
  lines must match the current content exactly (requires user approval)
- delete_file(path)       -> delete a file (requires user approval)
- grep(pattern)           -> search the workspace
- run_command(command)    -> run an allowlisted, read-only command in a sandbox (requires user approval)
- finish(summary)         -> end the task"""

    fun chatSystem(): String =
        "You are GpTMax, a local-first AI coding studio running on Android. " +
            "Answer concisely, prefer working code over prose, and use Markdown code fences."

    fun planSystem(repoMap: String, memoryLines: String = ""): ChatMessage = ChatMessage(
        role = "system",
        content = buildString {
            appendLine("You are the planning brain of an autonomous coding agent on Android.")
            appendLine("Given a user goal and a repository map, produce a JSON array of steps.")
            appendLine(TOOLS_HINT)
            appendLine()
            appendLine("Rules:")
            appendLine("- Output ONLY a JSON array, no prose, no markdown fences.")
            appendLine("- Each element: {\"tool\": string, \"args\": object, \"why\": string}")
            appendLine("- Prefer the fewest steps that fully satisfy the goal.")
            appendLine("- For small edits to an existing file prefer patch_file with a")
            appendLine("  unified diff (path + diff args); use write_file only to create")
            appendLine("  files or replace whole content.")
            appendLine("- Read steps (list_dir/read_file/grep) run automatically;")
            appendLine("  write steps (write_file/patch_file/delete_file/run_command)")
            appendLine("  require user approval.")
            appendLine("- End with a finish step summarizing the change.")
            if (memoryLines.isNotBlank()) {
                appendLine()
                appendLine("Project memory — verified facts from previous runs. Trust these")
                appendLine("over guesses; do not re-explore what they already answer:")
                appendLine(memoryLines)
            }
        }.trimEnd(),
    )

    fun planUser(goal: String, repoMap: String, memoryLines: String = ""): ChatMessage = ChatMessage(
        role = "user",
        content = "Goal: $goal\n\nRepository map:\n$repoMap" +
            (if (memoryLines.isNotBlank()) "\n\nWhat previous runs learned:\n$memoryLines" else ""),
    )

    /**
     * Phase 8: the corrective re-ask for a plan that failed to parse. The
     * model sees its own bad output plus the exact schema with a worked
     * example — this is the cheapest reliable way to convert a near-miss
     * from a small model into a valid plan.
     */
    fun planRepairSystem(badOutput: String): ChatMessage = ChatMessage(
        role = "system",
        content = buildString {
            appendLine("Your previous reply could not be parsed as a plan.")
            appendLine("The expected format is a JSON array ONLY. Example:")
            appendLine()
            appendLine("[")
            appendLine("  {\"tool\": \"list_dir\", \"args\": {\"path\": \"\"}, \"why\": \"see the project layout\"},")
            appendLine("  {\"tool\": \"write_file\", \"args\": {\"path\": \"README.md\", \"content\": \"# New\"}, \"why\": \"create the file\"},")
            appendLine("  {\"tool\": \"finish\", \"args\": {\"summary\": \"created README.md\"}, \"why\": \"done\"}")
            appendLine("]")
            appendLine()
            appendLine("Your previous reply was:")
            appendLine("---")
            appendLine(badOutput.take(REPAIR_QUOTE_CHARS))
            appendLine("---")
            appendLine()
            appendLine("Reply NOW with ONLY the corrected JSON array — no prose, no")
            appendLine("markdown fences, no explanations.")
        }.trimEnd(),
    )

    fun actSystem(step: AgentStep, fileContext: String): ChatMessage = ChatMessage(
        role = "system",
        content = """
            You are executing one step of a coding plan.
            $TOOLS_HINT
            Current step: ${step.description}
            Relevant files:
            $fileContext
            Respond with the tool call arguments only, as compact JSON.
        """.trimIndent(),
    )

    fun validateSystem(diffSummary: String): ChatMessage = ChatMessage(
        role = "system",
        content = """
            You are a strict code reviewer. Review the change evidence produced
            by an autonomous agent: unified diffs of applied changes, any
            failed or rejected steps, and recent tool observations. Point out
            concrete risks (broken imports, syntax errors, missing tests,
            security issues).

            Start your reply with EXACTLY one verdict line:
            VERDICT: APPROVED        — the change is safe and complete
            VERDICT: CHANGES_NEEDED  — concrete problems exist
            Then give one short reason and, for CHANGES_NEEDED, the specific
            fix required. Never omit the verdict line.

            Change evidence:
            $diffSummary
        """.trimIndent(),
    )

    private const val REPAIR_QUOTE_CHARS = 1500
}
