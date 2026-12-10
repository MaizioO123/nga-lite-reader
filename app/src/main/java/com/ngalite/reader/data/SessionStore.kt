package com.ngalite.reader.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 只保存浏览所需的会话信息：
 * - WebView 登录拿到的 NGA Cookie（不保存账号密码）
 * - 当前 uid / 昵称
 * - 外观设置
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("nga_lite", Context.MODE_PRIVATE)

    var cookie: String
        get() = prefs.getString(KEY_COOKIE, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_COOKIE, value).apply()
        }

    var uid: Long
        get() = prefs.getLong(KEY_UID, 0L)
        set(value) {
            prefs.edit().putLong(KEY_UID, value).apply()
        }

    var userName: String
        get() = prefs.getString(KEY_NAME, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_NAME, value).apply()
        }

    var themeMode: String
        get() = prefs.getString(KEY_THEME, "dark") ?: "dark"
        set(value) {
            prefs.edit().putString(KEY_THEME, value).apply()
        }

    var fontScale: Float
        get() = prefs.getFloat(KEY_FONT_SCALE, 1f)
        set(value) {
            prefs.edit().putFloat(KEY_FONT_SCALE, value).apply()
        }

    val isLoggedIn: Boolean
        get() = uid > 0 && cookieValue(cookie, "ngaPassportUid")?.toLongOrNull() == uid

    fun saveLogin(cookie: String, uid: Long, name: String) {
        prefs.edit()
            .putString(KEY_COOKIE, cookie)
            .putLong(KEY_UID, uid)
            .putString(KEY_NAME, name)
            .apply()
    }

    fun clearLogin() {
        prefs.edit()
            .remove(KEY_COOKIE)
            .remove(KEY_UID)
            .remove(KEY_NAME)
            .apply()
    }

    fun markExpired() {
        prefs.edit().remove(KEY_COOKIE).remove(KEY_UID).remove(KEY_NAME).apply()
    }

    companion object {
        private const val KEY_COOKIE = "cookie"
        private const val KEY_UID = "uid"
        private const val KEY_NAME = "user_name"
        private const val KEY_THEME = "theme"
        private const val KEY_FONT_SCALE = "font_scale"

        fun cookieValue(cookie: String, name: String): String? {
            if (cookie.isBlank()) return null
            return cookie.split(';')
                .map { it.trim() }
                .firstOrNull { it.startsWith("$name=") }
                ?.substringAfter('=')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }
}
