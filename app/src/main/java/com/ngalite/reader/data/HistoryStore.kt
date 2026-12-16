package com.ngalite.reader.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val tid: Long,
    val fid: Int,
    val title: String,
    val forumName: String,
    val page: Int,
    val viewedAt: Long,
)

/** 浏览历史的纯逻辑：按 tid 去重、最新在前、只保留 200 条。可单测。 */
object HistoryPolicy {

    const val MAX_ITEMS = 200

    fun add(existing: List<HistoryEntry>, entry: HistoryEntry, now: Long): List<HistoryEntry> =
        (listOf(entry.copy(viewedAt = now)) + existing.filter { it.tid != entry.tid })
            .take(MAX_ITEMS)
}

/**
 * 本地浏览历史（不包含 Cookie/账号信息），最多 200 个帖子。
 * 同一个帖子再次打开只更新时间和页码，不重复占位置。
 */
class HistoryStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nga_lite_history", Context.MODE_PRIVATE)

    @Synchronized
    fun entries(): List<HistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val tid = obj.optLong("tid", 0L)
                    if (tid <= 0L) continue
                    add(
                        HistoryEntry(
                            tid = tid,
                            fid = obj.optInt("fid", 0),
                            title = obj.optString("title").ifBlank { "（无标题）" },
                            forumName = obj.optString("forumName"),
                            page = obj.optInt("page", 1).coerceAtLeast(1),
                            viewedAt = obj.optLong("viewedAt", 0L),
                        )
                    )
                }
            }.sortedByDescending { it.viewedAt }.take(HistoryPolicy.MAX_ITEMS)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun record(entry: HistoryEntry, now: Long = System.currentTimeMillis()) {
        val next = HistoryPolicy.add(entries(), entry, now)
        save(next)
    }

    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private fun save(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("tid", entry.tid)
                    .put("fid", entry.fid)
                    .put("title", entry.title)
                    .put("forumName", entry.forumName)
                    .put("page", entry.page)
                    .put("viewedAt", entry.viewedAt)
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    companion object {
        private const val KEY_HISTORY = "history"
    }
}
