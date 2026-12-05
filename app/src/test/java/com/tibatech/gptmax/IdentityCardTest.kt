package com.tibatech.gptmax

import com.tibatech.gptmax.core.prompts.IdentityCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Device-report regression tests (2026-12-04): "من انت" typed into the
 * AGENT tab used to enter the PLANNING pipeline (cloud-first → forwarded to
 * the BYOK provider / gpt-4o-mini — the user saw "ask gpt"), and in the CHAT
 * tab the tiny coder engine answered EMPTY, persisting an empty bubble.
 *
 * The identity card must intercept identity / capability / greeting / thanks
 * utterances deterministically, in Arabic and English, while every real
 * coding task still falls through to the model pipeline untouched.
 */
class IdentityCardTest {

    // ---- the exact device-report case ---------------------------------------

    @Test
    fun `man anta matches identity in arabic`() {
        val m = IdentityCard.match("من انت")
        assertNotNull(m)
        assertEquals(IdentityCard.Kind.IDENTITY, m!!.kind)
        assertTrue(m.arabic)
        val a = IdentityCard.answer("من انت")!!
        assertTrue(a.contains("GpTMax"))
        assertTrue(a.contains("محليًا"))
    }

    @Test
    fun `identity survives diacritics alef variants dialects and punctuation`() {
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("مَنْ أَنتَ؟")!!.kind)
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("إنت مين؟")!!.kind)
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("ما اسمك؟")!!.kind)
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("عرف نفسك")!!.kind)
    }

    @Test
    fun `are you gpt in arabic answers that gptmax is not gpt card`() {
        val a = IdentityCard.answer("هل انت gpt؟")!!
        assertTrue(a.contains("لست GPT"))
    }

    @Test
    fun `english identity questions match and answer in english`() {
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("Who are you?")!!.kind)
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("what's your name")!!.kind)
        assertEquals(IdentityCard.Kind.IDENTITY, IdentityCard.match("Are you ChatGPT?")!!.kind)
        val en = IdentityCard.answer("who are you")!!
        assertFalse(en.contains("محليًا"))
        assertTrue(en.contains("not GPT"))
    }

    // ---- capabilities, greetings, thanks ------------------------------------

    @Test
    fun `capabilities questions match`() {
        assertEquals(IdentityCard.Kind.CAPABILITIES, IdentityCard.match("ماذا تستطيع أن تفعل؟")!!.kind)
        assertEquals(IdentityCard.Kind.CAPABILITIES, IdentityCard.match("وش تقدر تسوي")!!.kind)
        assertEquals(IdentityCard.Kind.CAPABILITIES, IdentityCard.match("what can you do")!!.kind)
    }

    @Test
    fun `greetings match the whole utterance only`() {
        assertEquals(IdentityCard.Kind.GREETING, IdentityCard.match("مرحبا")!!.kind)
        assertEquals(IdentityCard.Kind.GREETING, IdentityCard.match("السلام عليكم")!!.kind)
        assertEquals(IdentityCard.Kind.GREETING, IdentityCard.match("Hello!")!!.kind)
        assertEquals(IdentityCard.Kind.GREETING, IdentityCard.match("صباح الخير")!!.kind)
    }

    @Test
    fun `thanks match`() {
        assertEquals(IdentityCard.Kind.THANKS, IdentityCard.match("شكرا جزيلا")!!.kind)
        assertEquals(IdentityCard.Kind.THANKS, IdentityCard.match("thank you")!!.kind)
    }

    // ---- real tasks must never be intercepted -------------------------------

    @Test
    fun `coding tasks fall through to the model pipeline`() {
        assertNull(IdentityCard.match("اكتب دالة جمع في بايثون"))
        assertNull(IdentityCard.match("fix the login bug in MainActivity.kt"))
        assertNull(IdentityCard.match("write hello world in python"))
        assertNull(IdentityCard.match("create a README.md that explains this project"))
        assertNull(IdentityCard.match("من انتظر ردك على المهمة"))
        assertNull(IdentityCard.match(""))
        assertNull(IdentityCard.match("   "))
    }

    // ---- normalization contract ---------------------------------------------

    @Test
    fun `normalize folds alef ta marbuta ya diacritics and apostrophes`() {
        assertEquals("من انت", IdentityCard.normalize("مَنْ أَنتَ"))
        assertEquals("مرحبا", IdentityCard.normalize("مَرْحَبًا"))
        assertEquals("whats your name", IdentityCard.normalize("What's your name?"))
    }

    // ---- empty-engine fallback (empty bubble fix) ----------------------------

    @Test
    fun `empty engine fallback is localized and actionable`() {
        val ar = IdentityCard.emptyEngineFallback("من انت")
        assertTrue(ar.contains("النماذج"))
        val en = IdentityCard.emptyEngineFallback("who are you")
        assertTrue(en.contains("Models tab"))
    }
}
