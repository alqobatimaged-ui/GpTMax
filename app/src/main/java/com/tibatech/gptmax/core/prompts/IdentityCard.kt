package com.tibatech.gptmax.core.prompts

/**
 * Local identity card (2026-12-04 field report fix).
 *
 * Bug report from the first real device session: typing "من انت" (who are
 * you) into the AGENT tab sent the message into the normal task pipeline —
 * PLANNING first, and because planning is cloud-first, the question flew to
 * the configured BYOK provider (GitHub Models → `openai/gpt-4o-mini`), which
 * the user saw as "the message goes to ask gpt". In the CHAT tab the same
 * question reached the tiny Qwen2.5-Coder-0.5B engine, which returned an
 * EMPTY answer that was persisted as an empty bubble.
 *
 * Both paths violate the local-first contract for a question that never
 * needed a model at all. This card answers identity / capability / greeting
 * / thanks utterances deterministically, offline, on the JVM-visible layer:
 *
 *  - CHAT: [com.tibatech.gptmax.ui.screens.ChatViewModel] checks the card
 *    BEFORE the router — no engine call, no cloud call, no empty bubble;
 *  - AGENT: [com.tibatech.gptmax.ui.screens.AgentViewModel] checks the card
 *    BEFORE `AgentCore.run` — no PLANNING phase, therefore the utterance can
 *    never be forwarded to a cloud planning brain.
 *
 * The matcher is deliberately conservative: multi-word phrases match as
 * CONSECUTIVE TOKEN sequences (so "من انتظر" cannot trigger on "من انت"),
 * and greetings/thanks only match the WHOLE normalized utterance (so
 * "write hello world in python" is still a real task). Everything that does
 * not match here falls through to the normal model pipeline unchanged.
 *
 * Pure Kotlin, no Android imports — covered by IdentityCardTest on the JVM.
 */
object IdentityCard {

    /** What kind of utterance matched. */
    enum class Kind { IDENTITY, CAPABILITIES, GREETING, THANKS }

    data class Match(val kind: Kind, val arabic: Boolean)

    /**
     * The complete answer for a matched utterance, in the language of the
     * user (Arabic when the raw text contains Arabic script), or null when
     * the text is a real task that must go to the model pipeline.
     */
    fun answer(text: String): String? = match(text)?.let { reply(it.kind, it.arabic) }

    /** Classify only; used by tests. */
    fun match(text: String): Match? {
        val raw = text.trim()
        if (raw.isEmpty()) return null
        val arabic = raw.any { it in '\u0600'..'\u06FF' }
        val tokens = normalize(raw).split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null

        // Identity first — the exact case the device report complained about.
        if (matchesSequence(tokens, IDENTITY_PHRASES)) return Match(Kind.IDENTITY, arabic)
        if (matchesSequence(tokens, CAPABILITY_PHRASES)) return Match(Kind.CAPABILITIES, arabic)

        // Greetings and thanks match the WHOLE utterance only (1–4 tokens),
        // so coding tasks that merely contain "hello" still reach the model.
        if (tokens.size <= GREETING_MAX_TOKENS && matchesWhole(tokens, GREETINGS)) {
            return Match(Kind.GREETING, arabic)
        }
        if (tokens.size <= GREETING_MAX_TOKENS && matchesWhole(tokens, THANKS)) {
            return Match(Kind.THANKS, arabic)
        }
        return null
    }

    /**
     * Fallback for the second half of the device report: a model that
     * returns an EMPTY answer must never be persisted as an empty bubble.
     * The chat layer substitutes this bounded, actionable message.
     */
    fun emptyEngineFallback(query: String): String = if (hasArabic(query)) {
        "المحرك المحلي لم يُنتج أي نص لهذه الرسالة (النماذج الصغيرة المخصصة للبرمجة تتعثر أحيانًا مع العربية). " +
            "جرّب أحد الحلول:\n" +
            "1. حمّل نموذجًا أكبر من تبويب «النماذج» — Qwen2.5-Coder-1.5B أو 3B أو MiniCPM5-2B.\n" +
            "2. اكتب سؤالك عن الكود بالإنجليزية.\n" +
            "3. أعد إرسال الرسالة."
    } else {
        "The local engine produced no text for this message (small coder models sometimes stall). " +
            "Try one of:\n" +
            "1. Download a bigger model in the Models tab — Qwen2.5-Coder-1.5B/3B or MiniCPM5-2B.\n" +
            "2. Phrase the coding question in English.\n" +
            "3. Send the message again."
    }

    // ------------------------------------------------------------------ replies

    private fun reply(kind: Kind, arabic: Boolean): String = when (kind) {
        Kind.IDENTITY -> if (arabic) IDENTITY_AR else IDENTITY_EN
        Kind.CAPABILITIES -> if (arabic) CAPABILITIES_AR else CAPABILITIES_EN
        Kind.GREETING -> if (arabic) GREETING_AR else GREETING_EN
        Kind.THANKS -> if (arabic) THANKS_AR else THANKS_EN
    }

    private val IDENTITY_AR = "" +
        "أنا GpTMax — استوديو برمجة ذكي يعمل محليًا بالكامل على هاتفك. " +
        "لست GPT ولا ChatGPT ولا أي خدمة سحابية.\n\n" +
        "• كل التفكير يجري على جهازك عبر نماذج GGUF محلية (MiniCPM5 أو Qwen2.5-Coder حسب ذاكرة جهازك) — بلا إنترنت.\n" +
        "• مهمتي: كتابة الكود، إنشاء وتعديل ملفات مشروعك، مراجعة التغييرات وتشغيل الأوامر داخل مساحة عمل محصورة بموافقتك.\n" +
        "• رسائلك لا تخرج من الهاتف أبدًا، إلا إذا فعّلت أنت مفتاحًا سحابيًا (BYOK) بنفسك من الإعدادات.\n\n" +
        "سؤالك «من أنت» أُجيب عنه من بطاقة الهوية المحلية فورًا — لم يُرسل لأي نموذج خارجي."

    private val IDENTITY_EN = "" +
        "I am GpTMax — a fully local AI coding studio running on your phone. " +
        "I am not GPT, ChatGPT, or any cloud service.\n\n" +
        "• All reasoning happens on-device through local GGUF models " +
        "(MiniCPM5 or Qwen2.5-Coder depending on your RAM) — no internet needed.\n" +
        "• My job: writing code, creating and patching your project files, " +
        "reviewing changes and running commands inside a sandboxed workspace with your approval.\n" +
        "• Your messages never leave the phone unless you enable a cloud key (BYOK) yourself in Settings.\n\n" +
        "Your \"who are you\" question was answered instantly by the LOCAL identity card — " +
        "it was not sent to any external model."

    private val CAPABILITIES_AR = "" +
        "ما أستطيع فعله داخل GpTMax:\n" +
        "• قراءة مشروعك و البحث فيه ثم كتابة كود جديد أو تعديل الموجود (كل كتابة تمر بموافقتك و سجلّ استرجاع).\n" +
        "• تطبيق تعديلات على شكل diff موحّد، حذف ملفات، و تشغيل أوامر قراءة فقط داخل صندوق معزول.\n" +
        "• مراجعة التغييرات قبل إنهاء المهمة و إظهار نتيجة صادقة (مكتمل / جزئي / محجوب).\n" +
        "• كل ذلك محليًا على جهازك — جرّب مهمة برمجة حقيقية مثل: \"أنشئ ملف README.md يشرح المشروع\"."

    private val CAPABILITIES_EN = "" +
        "What I can do inside GpTMax:\n" +
        "• Read and search your workspace, then write new code or patch existing files " +
        "(every write passes your approval gate and the rollback journal).\n" +
        "• Apply unified diffs, delete files, and run read-only commands in an isolated sandbox.\n" +
        "• Review the changes before finishing and report an honest outcome " +
        "(done / partial / blocked).\n" +
        "• All of it runs locally on your device — try a real task like: " +
        "\"create a README.md that explains this project\"."

    private val GREETING_AR = "مرحبًا! أنا GpTMax، جاهز لأي مهمة برمجة على جهازك — محليًا و بلا إنترنت. ما الذي تريد بناءه أو تعديله؟"

    private val GREETING_EN = "Hello! I am GpTMax, ready for any coding task on your device — fully local, no internet. What do you want to build or change?"

    private val THANKS_AR = "على الرحب و السعة! أنا هنا داخل جهازك متى احتجتني."

    private val THANKS_EN = "You are welcome! I am right here on your device whenever you need me."

    // ------------------------------------------------------------------ matching

    private const val GREETING_MAX_TOKENS = 4

    private fun matchesSequence(tokens: List<String>, phrases: List<List<String>>): Boolean =
        phrases.any { phrase -> containsConsecutive(tokens, phrase) }

    private fun matchesWhole(tokens: List<String>, phrases: Set<String>): Boolean =
        phrases.contains(tokens.joinToString(" "))

    /** True when [phrase]'s tokens appear as a CONSECUTIVE subsequence of [tokens]. */
    private fun containsConsecutive(tokens: List<String>, phrase: List<String>): Boolean {
        if (phrase.isEmpty() || phrase.size > tokens.size) return false
        outer@ for (i in 0..tokens.size - phrase.size) {
            for (j in phrase.indices) {
                if (tokens[i + j] != phrase[j]) continue@outer
            }
            return true
        }
        return false
    }

    /**
     * Lowercase, strip diacritics/tatweel, fold alef/ta-marbuta/ya variants,
     * drop apostrophes entirely ("what's" -> "whats") and turn all other
     * punctuation into spaces.
     */
    internal fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            when {
                c in '\u064B'..'\u0652' || c == '\u0670' || c == '\u0640' -> Unit // harakat + tatweel
                c == 'أ' || c == 'إ' || c == 'آ' -> sb.append('ا')
                c == 'ة' -> sb.append('ه')
                c == 'ى' -> sb.append('ي')
                c == '\'' || c == '`' || c == '´' || c == '’' -> Unit // what's -> whats
                else -> sb.append(c.lowercaseChar())
            }
        }
        return sb.toString()
            .replace(PUNCT, " ")
            .replace(WHITESPACE, " ")
            .trim()
    }

    internal fun hasArabic(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

    private val PUNCT = Regex("[^\\p{L}\\p{Nd}]+")
    private val WHITESPACE = Regex("\\s+")

    // Multi-token phrases are checked as consecutive token sequences.
    private val IDENTITY_PHRASES: List<List<String>> = listOf(
        // — Arabic (MSA + common dialects), pre-normalized forms —
        "من انت", "انت مين", "مين انت", "مين حضرتك", "ما انت", "ماانت",
        "ما اسمك", "ماسمك", "اسمك ايه", "اسمك اية", "وش اسمك", "ايش اسمك", "شو اسمك",
        "عرف نفسك", "عرفني عليك", "قدم نفسك", "من الذي انت",
        "انت gpt", "انت chatgpt", "هل انت gpt", "هل انت chatgpt",
        "هل انت ذكاء اصطناعي", "هل انت نموذج",
        // — English —
        "who are you", "who r u", "what are you", "whats your name", "what is your name",
        "are you gpt", "are you chatgpt", "are you an ai", "are you ai", "are you a bot",
        "introduce yourself", "tell me about yourself", "your identity", "who am i talking to",
    ).map { it.split(' ') }

    private val CAPABILITY_PHRASES: List<List<String>> = listOf(
        // — Arabic —
        "ماذا تستطيع", "ما تستطيع", "وش تقدر", "ايش تقدر", "شو تقدر", "ما تقدر",
        "قدراتك", "ما وظيفتك", "وظيفتك ايه", "ماذا تعرف", "ما تعرف", "شو تعرف",
        "ماذا تفعل", "مميزاتك", "ما مميزاتك", "كيف تساعدني", "كيف تقدر تساعدني",
        // — English —
        "what can you do", "what can u do", "what do you do", "what are your capabilities",
        "your capabilities", "how can you help", "your features", "what are you able to do",
    ).map { it.split(' ') }

    private val GREETINGS: Set<String> = setOf(
        "مرحبا", "مرحبا بك", "مرحبا بكم", "مرحبتين", "اهلا", "اهلا وسهلا", "اهلين",
        "السلام عليكم", "سلام عليكم", "سلام", "صباح الخير", "مساء الخير", "هاي", "الو", "الوو",
        "hi", "hello", "hey", "hi there", "hello there", "hey there", "greetings",
        "good morning", "good evening", "hi gptmax", "hello gptmax", "hey gptmax",
    )

    private val THANKS: Set<String> = setOf(
        "شكرا", "شكرا جزيلا", "شكرا لك", "مشكور", "مشكورين", "تسلم", "تسلم ايدك",
        "thanks", "thank you", "thank u", "thx", "ty", "many thanks", "thanks a lot",
    )
}
