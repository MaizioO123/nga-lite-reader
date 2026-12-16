package com.ngalite.reader.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/**
 * NGA 网页接口的极简 HTTP 客户端。
 * 统一使用 NGA_WP_JW UA（能拿到更完整的用户信息），走 Cookie 鉴权。
 */
class NgaHttp(
    private val cookieProvider: () -> String,
    private val baseUrl: String = BASE_URL,
) {

    fun get(path: String, params: Map<String, String> = emptyMap()): ByteArray {
        val url = buildUrl(path, params)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json, text/javascript, */*; q=0.01")
            setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9")
            setRequestProperty("Accept-Encoding", "gzip")
            setRequestProperty("Referer", baseUrl)
            val cookie = cookieProvider()
            if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
        }
        try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = readBody(stream, conn.contentEncoding)
            if (code !in 200..299) {
                throw NgaHttpException(code, decode(body))
            }
            return body
        } finally {
            conn.disconnect()
        }
    }

    fun getBytes(url: String, referer: String = baseUrl): ByteArray {
        val conn = openBytesConnection(url, referer)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("媒体下载失败：HTTP $code")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    /** 流式下载到文件，避免大视频整段进内存。 */
    fun downloadToFile(url: String, dest: File, referer: String = baseUrl) {
        val conn = openBytesConnection(url, referer)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("媒体下载失败：HTTP $code")
            dest.parentFile?.mkdirs()
            conn.inputStream.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openBytesConnection(url: String, referer: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Referer", referer)
            setRequestProperty("Accept", "image/*,*/*;q=0.8")
            if (MediaType.isNgaUrl(url)) {
                val cookie = cookieProvider()
                if (cookie.isNotBlank()) setRequestProperty("Cookie", cookie)
            }
        }

    private fun readBody(stream: java.io.InputStream?, encoding: String?): ByteArray {
        if (stream == null) return ByteArray(0)
        val raw = stream.use { it.readBytes() }
        return if (encoding?.contains("gzip", ignoreCase = true) == true) {
            GZIPInputStream(raw.inputStream()).use { it.readBytes() }
        } else {
            raw
        }
    }

    private fun buildUrl(path: String, params: Map<String, String>): String {
        val sb = StringBuilder(baseUrl)
        if (!baseUrl.endsWith("/")) sb.append('/')
        sb.append(path)
        if (params.isNotEmpty()) {
            sb.append('?')
            sb.append(
                params.entries.joinToString("&") { (k, v) ->
                    "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
                }
            )
        }
        return sb.toString()
    }

    companion object {
        const val BASE_URL = "https://bbs.nga.cn/"
        const val USER_AGENT = "NGA_WP_JW"

        /** NGA 的响应头偶尔会写错编码：先按 UTF-8 解，出现替换字符再按 GB18030 解。 */
        fun decode(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            val utf8 = String(bytes, Charsets.UTF_8)
            if (utf8.indexOf('\uFFFD') < 0) return utf8
            return try {
                String(bytes, charset("GB18030"))
            } catch (_: Exception) {
                utf8
            }
        }
    }
}
