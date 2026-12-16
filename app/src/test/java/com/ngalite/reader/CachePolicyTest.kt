package com.ngalite.reader

import com.ngalite.reader.data.CacheFileInfo
import com.ngalite.reader.data.CachePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CachePolicyTest {

    private fun file(path: String, size: Long, mtime: Long) =
        CacheFileInfo(path = path, size = size, lastModified = mtime)

    @Test
    fun `does not evict when under limit`() {
        val files = listOf(file("a", 60, 1), file("b", 30, 2))

        assertTrue(CachePolicy.evictedPaths(files, maxBytes = 100).isEmpty())
    }

    @Test
    fun `evicts oldest files until under limit`() {
        val files = listOf(
            file("oldest", 60, 1),
            file("middle", 60, 2),
            file("newest", 60, 3),
        )

        assertEquals(
            listOf("oldest", "middle"),
            CachePolicy.evictedPaths(files, maxBytes = 80),
        )
    }

    @Test
    fun `non positive limit evicts nothing`() {
        val files = listOf(file("a", 60, 1))

        assertTrue(CachePolicy.evictedPaths(files, maxBytes = 0).isEmpty())
    }
}
