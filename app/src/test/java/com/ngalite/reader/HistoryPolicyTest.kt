package com.ngalite.reader

import com.ngalite.reader.data.HistoryEntry
import com.ngalite.reader.data.HistoryPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryPolicyTest {

    private fun entry(tid: Long, viewedAt: Long = 0L) = HistoryEntry(
        tid = tid,
        fid = 0,
        title = "帖子 $tid",
        forumName = "测试版",
        page = 1,
        viewedAt = viewedAt,
    )

    @Test
    fun `viewing same thread moves it to the front`() {
        val existing = listOf(entry(1L, 100L), entry(2L, 200L))

        val result = HistoryPolicy.add(existing, entry(1L), now = 300L)

        assertEquals(2, result.size)
        assertEquals(1L, result[0].tid)
        assertEquals(300L, result[0].viewedAt)
        assertEquals(2L, result[1].tid)
    }

    @Test
    fun `history keeps at most two hundred entries`() {
        val existing = (1L..200L).map { entry(it, viewedAt = it) }

        val result = HistoryPolicy.add(existing, entry(201L), now = 999L)

        assertEquals(200, result.size)
        assertEquals(201L, result[0].tid)
        assertFalse(result.any { it.tid == 200L })
        assertTrue(result.any { it.tid == 1L })
    }
}
