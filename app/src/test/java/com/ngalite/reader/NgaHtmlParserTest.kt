package com.ngalite.reader

import com.ngalite.reader.data.NgaHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaHtmlParserTest {

    @Test
    fun parsesPostsAndPagerFromNoBbcodeHtml() {
        val html = """
            <html><head><title>测试帖 NGA玩家社区</title></head><body>
            <script>var __PAGE = {0:'/read.php?tid=1',1:2,2:1,3:20};</script>
            <table>
              <tr class="postrow row2" id="post1strow0">
                <td><span class="posterinfo"><a class="author b" href="nuke.php?func=ucp&amp;uid=123"></a></span></td>
                <td><a id="pid0Anchor"></a><a name="l0"></a>
                  <div class="postInfo"><span class="postdate">2026-12-08 16:37</span></div>
                  <h3 class="postsubject">标题</h3>
                  <p class="postcontent ubbcode">第一行<br>第二行 [b]粗体[/b]</p>
                </td>
              </tr>
              <tr class="postrow row1" id="post1strow1">
                <td><span class="posterinfo"><a class="author b" href="nuke.php?func=ucp&amp;uid=456">Alice</a></span></td>
                <td><a id="pid99Anchor"></a><a name="l1"></a>
                  <div class="postInfo"><span class="postdate">2026-12-08 17:00</span></div>
                  <span class="postcontent ubbcode">回复</span>
                </td>
              </tr>
            </table>
            </body></html>
        """.trimIndent()

        val detail = NgaHtmlParser.parse(
            html = html,
            tid = 1L,
            fallbackPage = 1,
            userNames = mapOf(123L to "北国熊猫"),
        )

        assertEquals(2, detail.posts.size)
        assertEquals("标题", detail.subject)
        assertEquals("北国熊猫", detail.posts[0].author)
        assertTrue(detail.posts[0].content.contains("\n"))
        assertEquals("Alice", detail.posts[1].author)
        assertEquals(1, detail.page)
        assertEquals(2, detail.totalPages)
        assertEquals(40, detail.totalRows)
    }

    @Test
    fun extractsUserNamesFromTruncatedJson() {
        val raw = """
            {"data":{"__CU":{"uid":1},"__U":{"123":{"uid":123,"username":"北国熊猫"},"456":{"uid":456,"username":"Alice"}},"__R":[{"content":"t
        """.trimIndent()

        val names = NgaHtmlParser.parseUserNames(raw)

        assertEquals("北国熊猫", names[123L])
        assertEquals("Alice", names[456L])
    }
}
