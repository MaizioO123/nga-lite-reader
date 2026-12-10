package com.ngalite.reader.data

import com.ngalite.reader.bbcode.Bbcode
import org.json.JSONArray
import org.json.JSONObject

/** 把 NGA 的 JSON 转成 UI 使用的模型。所有方法都不依赖 Android，方便 JVM 单测。 */
object NgaParser {

    fun parseThreadList(root: JSONObject, fid: Int, requestedPage: Int): ThreadListPage {
        val data = root.optJSONObject("data")
            ?: throw NgaException(errorMessage(root) ?: "接口返回为空")
        val forum = data.optJSONObject("__F")
        val forumName = forum?.optString("name").orEmpty().ifBlank { "版块 $fid" }
        val totalRows = data.optInt("__ROWS", 0)
        val pageSize = data.optInt("__T__ROWS_PAGE", 35).let { if (it in 1..200) it else 35 }
        val totalPages = pages(totalRows, pageSize)
        val threads = items(data.opt("__T")).mapNotNull { obj ->
            val tid = obj.optLongAny("tid")
            if (tid <= 0L) return@mapNotNull null
            val type = obj.optInt("type", 0)
            ThreadSummary(
                tid = tid,
                fid = obj.optInt("fid", fid),
                subject = Bbcode.unescapeHtml(obj.optStringAny("subject")).trim(),
                author = cleanAuthor(obj.optStringAny("author")),
                authorId = obj.optLongAny("authorid"),
                replies = obj.optInt("replies", 0),
                postDate = obj.optLongAny("postdate"),
                lastPost = obj.optLongAny("lastpost"),
                lastPoster = cleanAuthor(obj.optStringAny("lastposter")),
                isLocked = bit(type, 10),
                hasAttachment = bit(type, 13),
                recommend = obj.optInt("recommend", 0),
            )
        }
        return ThreadListPage(
            forumName = forumName,
            fid = fid,
            threads = threads,
            page = requestedPage,
            totalPages = totalPages,
            totalRows = totalRows,
        )
    }

    fun parseThread(root: JSONObject): ThreadDetail {
        val data = root.optJSONObject("data")
            ?: throw NgaException(errorMessage(root) ?: "帖子不存在或无权访问")
        val thread = data.optJSONObject("__T") ?: JSONObject()
        val users = data.optJSONObject("__U") ?: JSONObject()
        val tid = thread.optLongAny("tid")
        val fid = thread.optInt("fid", 0)
        val subject = Bbcode.unescapeHtml(thread.optStringAny("subject")).trim()
        val forumName = data.optJSONObject("__F")?.optString("name").orEmpty()
        val attachBase = data.optJSONObject("__GLOBAL")
            ?.optString("_ATTACH_BASE_VIEW")
            .orEmpty()
            .ifBlank { "img.nga.cn/attachments" }
        val totalRows = data.optInt("__ROWS", 0)
        val pageSize = data.optInt("__R__ROWS_PAGE", 20).let { if (it in 1..200) it else 20 }
        val rawPosts = items(data.opt("__R"))
        val posts = rawPosts.mapIndexedNotNull { index, obj ->
            val pid = obj.optLongAny("pid")
            val authorId = obj.optLongAny("authorid")
            val content = obj.optStringAny("content")
            if (pid == 0L && content.isBlank()) return@mapIndexedNotNull null
            val floor = obj.optInt("lou", -1).let { if (it >= 0) it else index }
            Post(
                pid = pid,
                tid = obj.optLongAny("tid").let { if (it > 0) it else tid },
                floor = floor,
                authorId = authorId,
                author = authorName(users, authorId),
                content = content,
                postDate = obj.optStringAny("postdate"),
                score = obj.optInt("score", 0),
                alterInfo = obj.optStringAny("alterinfo").takeIf { it.isNotBlank() },
                comments = parseComments(obj.opt("comment"), users),
            )
        }.sortedBy { it.floor }
        return ThreadDetail(
            tid = tid,
            fid = fid,
            subject = subject,
            forumName = forumName,
            posts = posts,
            page = data.optInt("__PAGE", 1).let { if (it > 0) it else 1 },
            totalPages = pages(totalRows, pageSize),
            totalRows = totalRows,
            isLocked = bit(thread.optInt("type", 0), 10),
            attachBase = attachBase,
        )
    }

    fun parseForumGroups(root: JSONObject): List<ForumGroup> {
        val data = root.optJSONArray("data") ?: return emptyList()
        val groups = ArrayList<ForumGroup>()
        val seen = HashSet<String>()
        for (i in 0 until data.length()) {
            val category = data.optJSONObject(i) ?: continue
            val categoryName = category.optString("name")
            val groupArray = category.optJSONArray("groups") ?: continue
            for (j in 0 until groupArray.length()) {
                val group = groupArray.optJSONObject(j) ?: continue
                val groupName = group.optString("name").ifBlank { categoryName }
                val forumArray = group.optJSONArray("forums") ?: continue
                val forums = ArrayList<ForumRef>()
                for (k in 0 until forumArray.length()) {
                    val f = forumArray.optJSONObject(k) ?: continue
                    if (f.has("stid")) continue // 合集需要 stid 浏览，本版本先不收
                    val fid = f.optIntAny("fid") ?: continue
                    val name = f.optString("name").trim()
                    if (name.isBlank()) continue
                    val key = "$fid|$name"
                    if (!seen.add(key)) continue
                    forums.add(ForumRef(fid = fid, name = name, group = groupName))
                }
                if (forums.isNotEmpty()) groups.add(ForumGroup(groupName, forums))
            }
        }
        return groups
    }

    /** 收藏版块接口的结构随账号变化，这里做宽松的递归提取。 */
    fun parseFavorites(root: JSONObject): List<ForumRef> {
        val out = LinkedHashMap<String, ForumRef>()
        collectForums(root.opt("data"), out, 0)
        return out.values.toList()
    }

    fun errorMessage(root: JSONObject): String? {
        val err = root.optJSONArray("error")
        if (err != null && err.length() > 0) {
            val first = err.optString(0)
            return cleanError(first)
        }
        val msg = root.optString("msg")
        return msg.takeIf { it.isNotBlank() && it != "null" }
    }

    fun cleanError(raw: String): String {
        var s = raw
        s = s.replace(Regex("^\\d+:"), "")
        s = s.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        s = s.replace(Regex("<[^>]+>"), "")
        s = Bbcode.unescapeHtml(s)
        return s.trim().ifBlank { "请求失败" }
    }

    private fun collectForums(node: Any?, out: MutableMap<String, ForumRef>, depth: Int) {
        if (depth > 8) return
        when (node) {
            is JSONArray -> {
                for (i in 0 until node.length()) collectForums(node.opt(i), out, depth + 1)
            }
            is JSONObject -> {
                val fid = node.optIntAny("fid")
                val name = node.optString("name").trim()
                if (fid != null && name.isNotBlank() && !node.has("stid")) {
                    val key = "$fid|$name"
                    if (!out.containsKey(key)) {
                        out[key] = ForumRef(fid, name, node.optString("group").takeIf { it.isNotBlank() })
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectForums(node.opt(keys.next()), out, depth + 1)
                }
            }
        }
    }

    private fun parseComments(value: Any?, users: JSONObject): List<PostComment> {
        val objects = when (value) {
            is JSONObject -> items(value)
            is JSONArray -> items(value)
            else -> emptyList()
        }
        return objects.mapNotNull { obj ->
            val content = obj.optStringAny("content").ifBlank { obj.optStringAny("comment") }
            if (content.isBlank()) return@mapNotNull null
            val uid = obj.optLongAny("authorid")
            PostComment(author = authorName(users, uid), content = content)
        }
    }

    private fun authorName(users: JSONObject, uid: Long): String {
        if (uid == 0L) return "匿名"
        val user = users.optJSONObject(uid.toString()) ?: return "UID:$uid"
        val name = user.optString("username").trim()
        if (name.isBlank() || name == "#ANONYMOUS#") return "匿名"
        return name
    }

    private fun cleanAuthor(raw: String): String =
        raw.trim().let { if (it.isBlank() || it == "#ANONYMOUS#") "匿名" else it }

    private fun pages(total: Int, pageSize: Int): Int {
        if (total <= 0) return 1
        return ((total + pageSize - 1) / pageSize).coerceAtLeast(1)
    }

    private fun bit(value: Int, index: Int): Boolean = (value ushr index) and 1 == 1

    /** 兼容数组、以数字为 key 的对象两种返回结构。 */
    private fun items(value: Any?): List<JSONObject> = when (value) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
        is JSONObject -> value.keys().asSequence()
            .sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
            .mapNotNull { value.optJSONObject(it) }
            .toList()
        else -> emptyList()
    }

    private fun JSONObject.optStringAny(key: String): String {
        val v = opt(key) ?: return ""
        return if (v == JSONObject.NULL) "" else v.toString()
    }

    private fun JSONObject.optLongAny(key: String): Long {
        val v = opt(key) ?: return 0L
        return when (v) {
            is Number -> v.toLong()
            is String -> v.toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    private fun JSONObject.optIntAny(key: String): Int? {
        val v = opt(key) ?: return null
        return when (v) {
            is Number -> v.toInt()
            is String -> v.toIntOrNull()
            else -> null
        }
    }
}
