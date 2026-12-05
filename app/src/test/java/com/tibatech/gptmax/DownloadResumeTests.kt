package com.tibatech.gptmax

import com.tibatech.gptmax.data.repo.DownloadResume
import com.tibatech.gptmax.data.repo.DownloadResume.Decision.Fresh
import com.tibatech.gptmax.data.repo.DownloadResume.Decision.Resume
import com.tibatech.gptmax.data.repo.DownloadResume.Decision.VerifyOnly
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the 2026-12-05 resumable-download decision table ("the download
 * reaches half, the connection cuts — it must CONTINUE, not restart").
 *
 * The decision is pure so the unit suite can prove every boundary case that
 * the network layer then implements with `Range` headers and 206 responses:
 * no usable partial -> fresh; partial == total -> verify-only (skip the
 * network, the earlier transfer finished but never finalized); partial
 * shorter than total -> resume from the exact byte offset.
 */
class DownloadResumeTests {

    @Test
    fun `no partial file means a fresh download`() {
        val d = DownloadResume.plan(partBytes = 0, totalBytes = 9_186_770_944L)
        assertTrue(d is Fresh)
    }

    @Test
    fun `negative partial bytes are treated as fresh`() {
        val d = DownloadResume.plan(partBytes = -5, totalBytes = 100)
        assertTrue(d is Fresh)
    }

    @Test
    fun `zero total is fresh - nothing to resume against`() {
        val d = DownloadResume.plan(partBytes = 100, totalBytes = 0)
        assertTrue(d is Fresh)
    }

    @Test
    fun `half-finished download resumes from the exact offset`() {
        // The field report case: 9.19 GB flagship model, cut at ~4.6 GB.
        val half = 4_593_385_472L
        val d = DownloadResume.plan(partBytes = half, totalBytes = 9_186_770_944L)
        assertEquals(Resume(half), d)
    }

    @Test
    fun `partial equal to total skips the network and verifies only`() {
        val d = DownloadResume.plan(partBytes = 397_808_288L, totalBytes = 397_808_288L)
        assertTrue(d is VerifyOnly)
    }

    @Test
    fun `partial LARGER than total is corrupt and restarts clean`() {
        val d = DownloadResume.plan(partBytes = 1_000, totalBytes = 999)
        assertTrue(d is Fresh)
    }

    @Test
    fun `one-byte partial resumes from byte one`() {
        val d = DownloadResume.plan(partBytes = 1, totalBytes = 2)
        assertEquals(Resume(1), d)
    }
}
