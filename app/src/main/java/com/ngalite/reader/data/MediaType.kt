package com.ngalite.reader.data

/** 媒体 URL 判断。纯 Kotlin，方便单测。 */
object MediaType {

    fun normalize(url: String): String {
        var value = url.trim().trim('"', '\'', ' ')
        if (value.startsWith("//")) value = "https:$value"
        if (value.startsWith("http://", ignoreCase = true)) {
            value = "https://" + value.substring(7)
        }
        // 老帖子里常见 img.nga.178.com，这个域名现在经常解析不了；同路径在 img.nga.cn 可用
        value = value.replace(
            Regex("://img\\.nga\\.178\\.com", RegexOption.IGNORE_CASE),
            "://img.nga.cn",
        )
        value = value.replace(
            Regex("://img4\\.nga\\.178\\.com", RegexOption.IGNORE_CASE),
            "://img4.nga.cn",
        )
        return value
    }

    fun pathOf(url: String): String =
        url.substringBefore('?').substringBefore('#').lowercase()

    /** 只对 NGA 自己的域名附 Cookie，避免把登录态发给外部图床/视频站。 */
    fun isNgaUrl(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host }
            .getOrNull()
            ?.lowercase()
            ?: return false
        return host == "nga.cn" || host.endsWith(".nga.cn") ||
            host == "ngabbs.com" || host.endsWith(".ngabbs.com") ||
            host == "178.com" || host.endsWith(".178.com")
    }

    /**
     * NGA 附件常用 .medium.jpg / .thumb.jpg 这种派生图；
     * 全屏和保存时去掉后缀取原图。没有派生后缀时返回 null。
     */
    fun originalImageUrl(url: String): String? {
        val queryIndex = url.indexOf('?')
        val path = if (queryIndex >= 0) url.substring(0, queryIndex) else url
        val query = if (queryIndex >= 0) url.substring(queryIndex) else ""
        val stripped = path.replace(
            Regex("""\.(?:thumb|medium|small)\.(?:jpe?g|png|gif|webp)$""", RegexOption.IGNORE_CASE),
            "",
        )
        return if (stripped != path) stripped + query else null
    }

    fun isGifUrl(url: String): Boolean = pathOf(url).endsWith(".gif")

    fun isVideoUrl(url: String): Boolean {
        val path = pathOf(url)
        return path.endsWith(".mp4") ||
            path.endsWith(".webm") ||
            path.endsWith(".m4v") ||
            path.endsWith(".mov")
    }

    fun isHlsUrl(url: String): Boolean = pathOf(url).endsWith(".m3u8")

    fun isGifBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        return bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 0x38.toByte() &&
            (bytes[4] == 0x37.toByte() || bytes[4] == 0x39.toByte()) &&
            bytes[5] == 'a'.code.toByte()
    }

    fun imageMime(url: String, bytes: ByteArray? = null): String {
        val path = pathOf(url)
        return when {
            path.endsWith(".gif") || (bytes != null && isGifBytes(bytes)) -> "image/gif"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".bmp") -> "image/bmp"
            else -> "image/jpeg"
        }
    }

    fun videoMime(url: String): String {
        val path = pathOf(url)
        return when {
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".m4v") -> "video/x-m4v"
            path.endsWith(".mov") -> "video/quicktime"
            else -> "video/mp4"
        }
    }

    fun extensionOf(url: String, fallback: String): String {
        val path = pathOf(url)
        val last = path.substringAfterLast('/')
        val ext = last.substringAfterLast('.', "")
        return if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ext else fallback
    }

    fun displayName(url: String, fallbackExt: String): String {
        val last = pathOf(url).substringAfterLast('/').ifBlank { "nga_media" }
        val cleaned = last.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        return if (cleaned.contains('.')) cleaned else "$cleaned.$fallbackExt"
    }
}
