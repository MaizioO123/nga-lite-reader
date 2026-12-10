package com.ngalite.reader.data

import com.ngalite.reader.bbcode.Bbcode
import org.json.JSONObject
import org.jsoup.Jsoup

/**
 * read.php 的 JSON 偶尔会被 NGA 截断（尤其是有大量图片/引用的帖子）。
 * 这时退回到 noBBCode 的 HTML 页面解析：正文仍然是 BBCode，只是外层是 HTML。
 * 作者名在 HTML 里可能是空的，只能用 uid 兜底。
 */
object NgaHtmlParser {

    /** NGA 改版时优先检查这里。 */
    private object Selectors {
        const val POST_ROW = "tr.postrow"
        const val POST_CONTENT = ".postcontent"
        const val AUTHOR = "a.author"
        const val PID = "a[id^=pid]"
        const val FLOOR = "a[name^=l]"
        const val POST_DATE = "span.postdate"
        const val SUBJECT = "h3.postsubject"
        const val NAV_LINK = "#m_nav a.nav_link"
        const val NAV_TITLE_PARENT = "h1"
    }

    private val brTag = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val htmlTag = Regex("<[^>]+>")
    private val pageBlock = Regex("""__PAGE\s*=\s*\{([^}]*)\}""")
    private val uidInHref = Regex("""[?&]uid=(\d+)""")
    private val pidInId = Regex("""pid(\d+)Anchor""")

    fun parse(
        html: String,
        tid: Long,
        fallbackPage: Int,
        userNames: Map<Long, String> = emptyMap(),
    ): ThreadDetail {
        val doc = Jsoup.parse(html)
        val rows = doc.select(Selectors.POST_ROW)
        if (rows.isEmpty()) throw NgaException("帖子内容为空")

        val pageInfo = parsePageInfo(html)
        val page = pageInfo.currentPage ?: fallbackPage
        val pageSize = pageInfo.pageSize ?: 20
        val totalPages = pageInfo.totalPages ?: 1
        val posts = rows.mapIndexedNotNull { index, row ->
            val contentEl = row.selectFirst(Selectors.POST_CONTENT) ?: return@mapIndexedNotNull null
            val contentHtml = contentEl.html()
            val content = Bbcode.unescapeHtml(
                contentHtml
                    .replace(brTag, "\n")
                    .replace(htmlTag, "")
            ).trim()
            if (content.isEmpty()) return@mapIndexedNotNull null

            val authorAnchor = row.selectFirst(Selectors.AUTHOR)
            val uid = uidInHref.find(authorAnchor?.attr("href").orEmpty())
                ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val author = authorAnchor?.text()?.trim().orEmpty().ifBlank {
                userNames[uid] ?: if (uid > 0) "UID:$uid" else "匿名"
            }
            val pid = pidInId.find(row.selectFirst(Selectors.PID)?.id().orEmpty())
                ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            val floorFromName = row.selectFirst(Selectors.FLOOR)?.attr("name")
                ?.removePrefix("l")
                ?.toIntOrNull()
            val floor = floorFromName ?: ((page - 1) * pageSize + index)
            val date = row.selectFirst(Selectors.POST_DATE)?.text().orEmpty()
            val subject = row.selectFirst(Selectors.SUBJECT)?.text().orEmpty().trim()

            Post(
                pid = pid,
                tid = tid,
                floor = floor,
                authorId = uid,
                author = author,
                content = content,
                postDate = date,
                score = 0,
                alterInfo = null,
                comments = emptyList(),
            )
        }
        if (posts.isEmpty()) throw NgaException("帖子内容为空")

        val subject = posts.firstOrNull()?.let { post ->
            rows.firstOrNull()?.selectFirst(Selectors.SUBJECT)?.text()?.trim().orEmpty()
        }.takeUnless { it.isNullOrBlank() }
            ?: doc.title().removeSuffix(" NGA玩家社区").trim()

        val forumName = doc.select(Selectors.NAV_LINK)
            .filter { it.parent()?.tagName() != Selectors.NAV_TITLE_PARENT }
            .lastOrNull()
            ?.text()
            .orEmpty()

        return ThreadDetail(
            tid = tid,
            fid = 0,
            subject = subject,
            forumName = forumName,
            posts = posts.sortedBy { it.floor },
            page = page,
            totalPages = totalPages,
            totalRows = totalPages * pageSize,
            isLocked = false,
            attachBase = "img.nga.cn/attachments",
        )
    }

    private data class PageInfo(
        val totalPages: Int?,
        val currentPage: Int?,
        val pageSize: Int?,
    )

    /**
     * 从被截断的 read.php JSON 里尽量抽出 __U 用户表。
     * __U 在响应开头，通常比正文先完整返回。
     */
    fun parseUserNames(text: String): Map<Long, String> {
        if (text.isBlank()) return emptyMap()
        val keyIndex = text.indexOf("\"__U\"")
        if (keyIndex < 0) return emptyMap()
        val start = text.indexOf('{', keyIndex)
        if (start < 0) return emptyMap()

        var depth = 0
        var inString = false
        var escaped = false
        var end = -1
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            end = i + 1
                            break
                        }
                    }
                }
            }
        }
        if (end < 0) return emptyMap()

        return runCatching {
            val obj = JSONObject(text.substring(start, end))
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val uid = key.toLongOrNull() ?: continue
                    val name = obj.optJSONObject(key)
                        ?.optString("username")
                        ?.trim()
                        .orEmpty()
                    if (name.isNotBlank()) put(uid, name)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun parsePageInfo(html: String): PageInfo {
        val block = pageBlock.find(html)?.groupValues?.get(1) ?: return PageInfo(null, null, null)
        fun value(key: Int): Int? =
            Regex("""(?:^|,)\s*$key\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toIntOrNull()
        return PageInfo(
            totalPages = value(1),
            currentPage = value(2),
            pageSize = value(3),
        )
    }
}
