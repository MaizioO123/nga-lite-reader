package com.ngalite.reader

import com.ngalite.reader.data.NgaException
import com.ngalite.reader.data.NgaParser
import com.ngalite.reader.data.SessionStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaParserTest {

    private fun load(name: String): JSONObject {
        val stream = javaClass.classLoader!!.getResourceAsStream(name)
            ?: error("missing fixture $name")
        return JSONObject(stream.bufferedReader().use { it.readText() })
    }

    @Test
    fun `thread list is parsed from real response`() {
        val page = NgaParser.parseThreadList(load("threadlist_7.json"), fid = 7, requestedPage = 1)
        assertTrue(page.forumName.contains("艾泽拉斯议事厅"))
        assertEquals(7, page.fid)
        assertEquals(1, page.page)
        assertEquals(107715, page.totalPages)
        assertEquals(3770013, page.totalRows)
        assertTrue(page.threads.size >= 30)
        val first = page.threads.first()
        assertTrue(first.tid > 0)
        assertTrue(first.subject.isNotBlank())
        assertTrue(first.author.isNotBlank())
        assertTrue(first.replies >= 0)
    }

    @Test
    fun `thread detail is parsed from real response`() {
        val detail = NgaParser.parseThread(load("read_thread.json"))
        assertEquals(47389174L, detail.tid)
        assertEquals(7, detail.fid)
        assertTrue(detail.forumName.contains("艾泽拉斯议事厅"))
        assertTrue(detail.subject.contains("魔兽世界"))
        assertEquals(15, detail.posts.size)
        assertEquals(1, detail.page)
        assertEquals(1, detail.totalPages)
        assertEquals("img.nga.cn/attachments", detail.attachBase)
        val op = detail.posts.first { it.isOp }
        assertTrue(op.content.isNotBlank())
        assertTrue(op.author.isNotBlank())
        assertEquals(0, op.floor)
    }

    @Test
    fun `single post thread is parsed`() {
        val detail = NgaParser.parseThread(load("read_single.json"))
        assertEquals(45179519L, detail.tid)
        assertEquals(489, detail.fid)
        assertEquals(1, detail.posts.size)
        assertEquals(0, detail.posts[0].floor)
    }

    @Test
    fun `forum directory is parsed`() {
        val groups = NgaParser.parseForumGroups(load("forum_directory.json"))
        assertTrue(groups.size >= 10)
        val forums = groups.flatMap { it.forums }
        assertTrue(forums.size >= 300)
        assertTrue(forums.any { it.fid == 7 && it.name.contains("艾泽拉斯议事厅") })
        assertTrue(forums.all { it.fid != 0 })
    }

    @Test
    fun `favorites parse ignores nested non-forum objects`() {
        val json = JSONObject(
            """
            {"data":{
              "0":{"fid":7,"name":"艾泽拉斯议事厅"},
              "1":{"fid":-7,"name":"网事杂谈"},
              "nested":{"other":{"fid":"-447601","name":"二次元国家地理"}},
              "bad":{"name":"没有 fid"}
            }}
            """.trimIndent()
        )
        val forums = NgaParser.parseFavorites(json)
        assertEquals(3, forums.size)
        assertEquals(setOf(7, -7, -447601), forums.map { it.fid }.toSet())
    }

    @Test
    fun `error message is cleaned`() {
        val json = JSONObject(
            """{"error":["1:未登录<br/><a href='/login'>[登录]</a> <a href='/reg'>[注册]</a>"]}"""
        )
        val message = NgaParser.errorMessage(json)
        assertTrue(message!!.contains("未登录"))
        assertFalse(message.contains("<br"))
        assertFalse(message.contains("1:"))
    }

    @Test
    fun `empty data throws readable exception`() {
        val exception = runCatching {
            NgaParser.parseThreadList(JSONObject("""{"error":["5:帖子不存在"]}"""), 7, 1)
        }.exceptionOrNull()
        assertTrue(exception is NgaException)
        assertTrue(exception!!.message!!.contains("帖子不存在"))
    }

    @Test
    fun `cookie helper extracts passport values`() {
        val cookie = "lastvisit=1; ngaPassportUid=123456; ngaPassportCid=abcdef; other=x"
        assertEquals("123456", SessionStore.cookieValue(cookie, "ngaPassportUid"))
        assertEquals("abcdef", SessionStore.cookieValue(cookie, "ngaPassportCid"))
        assertEquals(null, SessionStore.cookieValue(cookie, "missing"))
        assertEquals(null, SessionStore.cookieValue("", "ngaPassportUid"))
    }
}
