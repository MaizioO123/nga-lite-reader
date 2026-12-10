package com.ngalite.reader.bbcode

import android.content.Context
import org.json.JSONObject

/**
 * 从 NGA 官方 js_bbscode_core.js 里抽出来的表情表：
 * group -> 表情名 -> 文件名（如 ac15.png）。
 * 图片统一放在 https://img4.nga.cn/ngabbs/post/smile/ 下。
 */
class SmileyRepository(context: Context) {

    private val smileys: Map<String, Map<String, String>>
    private val lowerCaseSmileys: Map<String, Map<String, String>>

    init {
        val parsed = runCatching {
            val text = context.assets.open("smileys.json").bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val result = HashMap<String, Map<String, String>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val group = keys.next()
                val groupObj = root.optJSONObject(group) ?: continue
                val map = HashMap<String, String>()
                val names = groupObj.keys()
                while (names.hasNext()) {
                    val name = names.next()
                    val file = groupObj.optString(name)
                    if (file.isNotBlank()) map[name] = file
                }
                if (map.isNotEmpty()) result[group] = map
            }
            result
        }.getOrDefault(emptyMap())
        smileys = parsed
        lowerCaseSmileys = parsed.mapValues { (_, map) ->
            map.entries.associate { it.key.lowercase() to it.value }
        }
    }

    fun fileName(group: String, name: String): String? {
        smileys[group]?.get(name)?.let { return it }
        lowerCaseSmileys[group]?.get(name.lowercase())?.let { return it }
        // NGA 偶尔把数字组写成 0
        if (group == "0") {
            smileys["0"]?.get(name)?.let { return it }
        }
        return null
    }

    fun url(group: String, name: String): String? {
        val file = fileName(group, name) ?: return null
        return "https://img4.nga.cn/ngabbs/post/smile/$file"
    }
}
