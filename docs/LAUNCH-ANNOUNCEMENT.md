# GpTMax — Launch Announcement Drafts (LinkedIn + general)

Ready-to-post copy for announcing GpTMax. Post ONLY after the closed-testing
track is live and the privacy policy URL is deployed — every claim here
mirrors verified behavior (see `docs/PLAY-RELEASE.md` and `README.md`).
Attach 2–3 real screenshots (Chat + Agent approval card + Editor) and the
1024×500 feature graphic from the store-listing assets.

---

## Arabic draft (primary)

**العنوان:** GpTMax — استوديو برمجة بالذكاء الاصطناعي يعمل بالكامل على جهازك

نُطلق الاختبار المغلق لـ GpTMax: محرر أكواد ووكيل برمجي يعمل بنموذج لغوي
**محلي على جهاز أندرويد** (llama.cpp، ARM64) — بدون خوادم لنا، وبدون تحليلات.

ما الذي يجعله مختلفاً:

- الخصوصية أولاً: النموذج والملفات والسياق كلها على الجهاز. لا شيء يخرج
  إلا إذا فعّلت أنت جسر السحابة الاختياري (مفتاحك الخاص — BYOK).
- وكيل برمجي بموافقة صشرية: كل كتابة أو أمر يمر عبر بوابة موافقة، مع سجل
  تراجع كامل واستئناف للتشغيل بعد الانقطاع — النتائج الصادقة جزء من التصميم
  (نجاح كامل / جزئي / محجوب، بلا تمويه).
- تنزيل النماذج موثّق بـ SHA-256 قبل الاستخدام.

الفئات المستهدفة: مطورو الأندرويد، عشاق الخصوصية، بيئات العمل الحساسة.

الانضمام للاختبار المغلق: الرابط في التعليق الأول.
السياسة: <رابط privacy-policy بعد النشر على Vercel>

#gptmax #AndroidDev #LocalLLM #AI #Privacy #Kotlin #llamacpp

---

## English draft

**GpTMax — an AI coding studio that runs entirely on your phone**

Closing our closed-testing invite for GpTMax: a code editor + coding agent
powered by an on-device LLM (llama.cpp, ARM64). No backend of ours, no
analytics.

- Local-first privacy: model, files, and context never leave the device
  unless YOU enable the optional bring-your-own-key cloud bridge.
- Human-in-the-loop agent: every write and every command passes an approval
  gate, with a full rollback journal and resumable runs. Honest outcomes are
  a design feature (DONE / PARTIAL / BLOCKED — no fake success).
- Model downloads are SHA-256 verified before use.

For Android developers, privacy-minded users, and sensitive environments.

Closed-testing link in the first comment. Privacy policy: <URL>

#AndroidDev #LocalLLM #AI #PrivacyFirst #Kotlin #OpenSource

---

## Posting checklist

1. Deploy `landing/` on Vercel (see `landing/README.md`) → copy the live
   privacy-policy URL into both drafts.
2. Open the Play Console closed-testing track → put the opt-in link in the
   first comment (keeps the post clean).
3. Attach real screenshots — not mockups — and note the device used.
4. Do not post before the closed-testing link exists; an announcement
   without a reachable link reads as vaporware.
5. Version note: say "closed testing" while `versionName` is still
   `0.x` — do not call it a stable release.
