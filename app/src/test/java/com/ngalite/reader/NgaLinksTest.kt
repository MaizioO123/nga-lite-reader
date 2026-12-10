package com.ngalite.reader

import com.ngalite.reader.data.NgaLinks
import org.junit.Assert.assertEquals
import org.junit.Test

class NgaLinksTest {

    @Test
    fun `thread link omits page one`() {
        assertEquals(
            "https://bbs.nga.cn/read.php?tid=48065053",
            NgaLinks.thread(48065053L),
        )
    }

    @Test
    fun `thread link includes current page`() {
        assertEquals(
            "https://bbs.nga.cn/read.php?tid=48065053&page=3",
            NgaLinks.thread(48065053L, 3),
        )
        assertEquals(
            "https://bbs.nga.cn/read.php?tid=48065053",
            NgaLinks.thread(48065053L, 0),
        )
    }
}
