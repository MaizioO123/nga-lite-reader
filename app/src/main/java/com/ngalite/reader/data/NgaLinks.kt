package com.ngalite.reader.data

/** NGA 网页链接拼装；帖子分享只复制链接，不涉及任何写操作。 */
object NgaLinks {

    const val BASE_URL = "https://bbs.nga.cn"

    fun thread(tid: Long, page: Int = 1): String {
        val safePage = page.coerceAtLeast(1)
        return buildString {
            append(BASE_URL)
            append("/read.php?tid=")
            append(tid)
            if (safePage > 1) {
                append("&page=")
                append(safePage)
            }
        }
    }
}
