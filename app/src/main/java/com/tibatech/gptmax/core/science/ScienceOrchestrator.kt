package com.tibatech.gptmax.core.science

/**
 * Top-level entry point of the scientific reference layer.
 *
 * [answer] — full deterministic interception for the CHAT/AGENT surfaces:
 *   1. refuse to claim a non-science query (the coding pipeline is untouched);
 *   2. try the closed-form solvers (exact arithmetic + worked steps);
 *   3. otherwise hand the top retrieved RULES in a composed answer.
 * Never throws — a science failure degrades to null and the normal
 * pipeline runs.
 *
 * [augment] — the agent-loop hook: up to [limit] rule lines (formula +
 * condition) injected into the PLANNING prompt, mirroring the memory
 * recall that [AgentCore] already injects. Rules-first, examples-last:
 * the goal tokens pick the laws, the model picks the steps.
 */
object ScienceOrchestrator {

    /** Arabic detection mirrors [com.tibatech.gptmax.core.prompts.IdentityCard]. */
    private fun hasArabic(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

    /** Full deterministic answer, or null when this is not a science query. */
    fun answer(query: String): ScienceAnswer? {
        val q = query.trim()
        if (q.isEmpty() || q.length > 600) return null
        val arabic = hasArabic(q)

        // 1) deterministic solvers FIRST — each one claims only its own
        //    trigger pattern, so a solver hit is authoritative even when
        //    the keyword gate would have missed a bare equation like
        //    "x^2-3x+2=0" or a bare percentage like "15% من 80".
        val solvedText = runCatching { ScienceSolvers.solve(q) }.getOrNull()
            ?: runCatching { ScienceSolvers.arithmetic(q) }.getOrNull()
        val rules = RuleMatcher.top(q, limit = if (solvedText == null) 4 else 2)

        if (solvedText != null) {
            val text = buildString {
                append(solvedText)
                if (rules.isNotEmpty()) {
                    append("\n\nالقاعدة المستخدمة:\n")
                    rules.take(1).forEach { append("• ").append(it.title).append(": ").append(it.formula) }
                }
            }
            return ScienceAnswer(text, arabic, rules, solved = true, domain = rules.firstOrNull()?.domain ?: inferDomain(q))
        }

        // 2) no closed form — the keyword gate decides whether the RULE
        //    catalog may answer (coding tasks fall through untouched).
        if (!RuleMatcher.isScienceQuery(q)) return null
        if (rules.isEmpty()) return null
        val text = composeReference(q, rules, arabic)
        return ScienceAnswer(text, arabic, rules, solved = false, domain = rules.first().domain)
    }

    /** Agent-plan augmentation: rule lines for a goal, or null when none. */
    fun augment(goal: String, limit: Int = 3): List<String>? {
        val g = goal.trim()
        if (g.isEmpty() || g.length > 600) return null
        if (!RuleMatcher.isScienceQuery(g)) return null
        val rules = RuleMatcher.top(g, limit = limit, minScore = 3.0)
        if (rules.isEmpty()) return null
        return rules.map { "${it.domain.code}: ${it.title} — ${it.formula}" }
    }

    // ------------------------------------------------------------ composition

    private fun inferDomain(q: String): ScienceDomain {
        val n = RuleMatcher.normalize(q)
        return when {
            n.contains("فيزياء") || n.contains("phys") -> ScienceDomain.PHYSICS
            n.contains("كيمياء") || n.contains("chem") -> ScienceDomain.CHEMISTRY
            else -> ScienceDomain.MATH
        }
    }

    private fun composeReference(query: String, rules: List<ScienceRule>, arabic: Boolean): String =
        if (arabic) {
            buildString {
                append("هذه إجابة من المرجع العلمي المحلي لـ GpTMax (قواعد، بلا إنترنت):\n")
                rules.forEachIndexed { i, r ->
                    append("\n").append(i + 1).append(") ").append(r.title)
                    append("\n   الصيغة: ").append(r.formula)
                    append("\n   الاستخدام: ").append(r.statement)
                    append("\n   المتغيرات: ").append(r.variables)
                    if (r.conditions.isNotBlank()) {
                        append("\n   الشروط والأخطاء الشائعة: ").append(r.conditions)
                    }
                }
                append("\n\nطبّق الصيغة على قيمك خطوة بخطوة — أو أعطني الأرقام (مثال: a=1 b=-3 c=2) وأحسبها لك فورًا.")
            }
        } else {
            buildString {
                append("From the GpTMax local scientific reference (rules, offline):\n")
                rules.forEachIndexed { i, r ->
                    append("\n").append(i + 1).append(") ").append(r.title)
                    append("\n   Formula: ").append(r.formula)
                    append("\n   Use: ").append(r.statement)
                    append("\n   Variables: ").append(r.variables)
                    if (r.conditions.isNotBlank()) {
                        append("\n   Conditions/pitfalls: ").append(r.conditions)
                    }
                }
            }
        }
}
