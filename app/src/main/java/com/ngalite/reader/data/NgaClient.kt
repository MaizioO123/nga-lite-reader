package com.ngalite.reader.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * NGA 只读接口封装：
 * - thread.php  版面主题列表
 * - read.php    帖子内容
 * - app_api.php 全部版块目录（本地缓存 7 天）
 * - nuke.php    收藏版块 / 用户信息（需要登录）
 *
 * 登录本身由 WebView 完成，这里只带着 Cookie 发请求。
 */
class NgaClient(
    context: Context,
    private val session: SessionStore,
) {
    private val http = NgaHttp(cookieProvider = { session.cookie })
    private val appContext = context.applicationContext
    private val forumCacheFile = File(appContext.filesDir, "forum_directory.json")

    suspend fun threadList(fid: Int, page: Int): ThreadListPage = withContext(Dispatchers.IO) {
        val json = requestJson(
            "thread.php",
            mapOf("fid" to fid.toString(), "page" to page.toString(), "__output" to "11"),
        )
        throwIfError(json)
        NgaParser.parseThreadList(json, fid, page)
    }

    suspend fun searchThreads(
        query: String,
        fid: Int?,
        page: Int,
        searchContent: Boolean = false,
    ): ThreadListPage = withContext(Dispatchers.IO) {
        val params = mutableMapOf(
            "key" to query,
            "page" to page.toString(),
            "__output" to "11",
        )
        if (fid != null) params["fid"] = fid.toString()
        if (searchContent) params["content"] = "1"
        val json = requestJson("thread.php", params)
        throwIfError(json)
        NgaParser.parseThreadList(json, fid ?: 0, page)
    }

    suspend fun readThread(tid: Long, page: Int): ThreadDetail = withContext(Dispatchers.IO) {
        val json = try {
            requestJson(
                "read.php",
                mapOf("tid" to tid.toString(), "page" to page.toString(), "__output" to "11"),
            )
        } catch (e: NgaFormatException) {
            // NGA 偶尔会把大帖子的 JSON 截断，退回 HTML 页面解析。
            // 截断的 JSON 里 __U 用户表通常还是完整的，顺手拿来补作者名。
            val names = NgaHtmlParser.parseUserNames(e.raw)
            return@withContext readThreadFromHtml(tid, page, names)
        }
        throwIfError(json)
        try {
            NgaParser.parseThread(json)
        } catch (e: NgaException) {
            if (e.message?.contains("为空") == true) {
                readThreadFromHtml(tid, page)
            } else {
                throw e
            }
        }
    }

    private suspend fun readThreadFromHtml(
        tid: Long,
        page: Int,
        userNames: Map<Long, String> = emptyMap(),
    ): ThreadDetail {
        val bytes = try {
            http.get(
                "read.php",
                mapOf(
                    "tid" to tid.toString(),
                    "page" to page.toString(),
                    "noBBCode" to "",
                ),
            )
        } catch (e: NgaHttpException) {
            val message = messageFromBody(e.body)
            throw NgaException(message, e.status == 403, e)
        }
        val html = NgaHttp.decode(bytes)
        return NgaHtmlParser.parse(html, tid, page, userNames)
    }

    suspend fun forumFavorites(): List<ForumRef> = withContext(Dispatchers.IO) {
        val json = requestJson(
            "nuke.php",
            mapOf(
                "__lib" to "forum_favor2",
                "__act" to "forum_favor",
                "action" to "get",
                "__output" to "11",
            ),
        )
        throwIfError(json)
        NgaParser.parseFavorites(json)
    }

    suspend fun forumDirectory(forceRefresh: Boolean = false): List<ForumGroup> =
        withContext(Dispatchers.IO) {
            val cacheFresh = forumCacheFile.exists() &&
                System.currentTimeMillis() - forumCacheFile.lastModified() < CACHE_TTL_MS
            if (!forceRefresh && cacheFresh) {
                val cached = runCatching {
                    NgaParser.parseForumGroups(JSONObject(forumCacheFile.readText()))
                }.getOrNull()
                if (!cached.isNullOrEmpty()) return@withContext cached
            }
            val text = NgaHttp.decode(
                http.get("app_api.php", mapOf("__lib" to "home", "__act" to "category", "__output" to "11"))
            )
            val groups = NgaParser.parseForumGroups(JSONObject(text))
            if (groups.isNotEmpty()) {
                runCatching { forumCacheFile.writeText(text) }
            }
            groups
        }

    /** 登录后尽力取一下昵称；失败不影响浏览。 */
    suspend fun fetchSelfName(uid: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            val json = requestJson(
                "nuke.php",
                mapOf("__lib" to "ucp", "__act" to "get", "uid" to uid.toString(), "__output" to "11"),
            )
            findUserName(json.opt("data"), 0)
        }.getOrNull()
    }

    fun clearForumCache(): Boolean = runCatching { forumCacheFile.delete() }.getOrDefault(false)

    fun forumCacheSize(): Long = if (forumCacheFile.exists()) forumCacheFile.length() else 0L

    private fun requestJson(path: String, params: Map<String, String>): JSONObject {
        val bytes = try {
            http.get(path, params)
        } catch (e: NgaHttpException) {
            val message = messageFromBody(e.body)
            val loginRequired = e.status == 403 &&
                (message.contains("登录") || e.body.contains("未登录"))
            throw NgaException(message, loginRequired, e)
        }
        val text = NgaHttp.decode(bytes).trim()
        return try {
            JSONObject(text)
        } catch (e: Exception) {
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start in 0 until end) {
                runCatching { JSONObject(text.substring(start, end + 1)) }
                    .getOrElse { throw NgaFormatException(e, text) }
            } else {
                throw NgaFormatException(e, text)
            }
        }
    }

    private fun messageFromBody(body: String): String {
        return runCatching {
            val obj = JSONObject(body)
            NgaParser.errorMessage(obj)
        }.getOrNull() ?: body.take(200)
    }

    private fun throwIfError(json: JSONObject) {
        val message = NgaParser.errorMessage(json) ?: return
        val loginRequired = message.contains("登录") ||
            message.contains("注册用户") ||
            message.contains("威望")
        throw NgaException(message, loginRequired)
    }

    private fun findUserName(node: Any?, depth: Int): String? {
        if (depth > 5) return null
        when (node) {
            is JSONObject -> {
                val name = node.optString("username").trim()
                if (name.isNotBlank() && !name.startsWith("UID:")) return name
                val keys = node.keys()
                while (keys.hasNext()) {
                    findUserName(node.opt(keys.next()), depth + 1)?.let { return it }
                }
            }
            is org.json.JSONArray -> {
                for (i in 0 until node.length()) {
                    findUserName(node.opt(i), depth + 1)?.let { return it }
                }
            }
        }
        return null
    }

    companion object {
        private const val CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000
    }
}
