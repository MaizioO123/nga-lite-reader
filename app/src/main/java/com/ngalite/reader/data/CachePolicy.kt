package com.ngalite.reader.data

data class CacheFileInfo(
    val path: String,
    val size: Long,
    val lastModified: Long,
)

/** 图片磁盘缓存的淘汰策略（纯逻辑，方便单测）。 */
object CachePolicy {

    /** 返回需要删除的文件路径，最久未访问的优先；maxBytes<=0 时不删。 */
    fun evictedPaths(files: List<CacheFileInfo>, maxBytes: Long): List<String> {
        if (maxBytes <= 0L) return emptyList()
        var total = files.sumOf { it.size }
        if (total <= maxBytes) return emptyList()

        val evicted = mutableListOf<String>()
        files.sortedBy { it.lastModified }.forEach { file ->
            if (total <= maxBytes) return@forEach
            evicted.add(file.path)
            total -= file.size
        }
        return evicted
    }
}
