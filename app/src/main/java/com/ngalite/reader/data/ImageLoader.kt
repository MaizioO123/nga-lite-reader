package com.ngalite.reader.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class LoadedImage(
    val bitmap: Bitmap,
    val width: Int,
    val height: Int,
)

/**
 * 很小的图片加载器：内存 LRU + 磁盘缓存 + 按显示宽度降采样。
 * 不引第三方库，减少包体和构建风险。
 */
object ImageLoader {

    private const val MAX_MEMORY_BYTES = 32 * 1024 * 1024
    private val memory = object : LruCache<String, LoadedImage>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: LoadedImage): Int = value.bitmap.byteCount
    }
    private val http = NgaHttp({ "" })
    private val requestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = ConcurrentHashMap<String, Deferred<LoadedImage?>>()
    private val trimLock = Any()
    @Volatile
    private var lastTrimAt = 0L

    fun cacheDir(context: Context): File = File(context.cacheDir, "images").apply { mkdirs() }

    suspend fun load(context: Context, url: String, reqWidth: Int = 1080): LoadedImage? {
        if (url.isBlank()) return null
        val bucket = bucketOf(reqWidth)
        val key = "$url#$bucket"
        memory.get(key)?.let { return it }

        val running = inFlight[key]
        if (running != null) return running.await()

        // 共享请求不绑定调用方页面；页面退出不会把另一个页面的同一张图取消。
        val appContext = context.applicationContext
        val request = requestScope.async(start = CoroutineStart.LAZY) {
            loadInternal(appContext, url, key, bucket)
        }
        val winner = inFlight.putIfAbsent(key, request)
        if (winner != null) {
            request.cancel()
            return winner.await()
        }

        request.invokeOnCompletion { inFlight.remove(key, request) }
        request.start()
        return request.await()
    }

    private suspend fun loadInternal(
        context: Context,
        url: String,
        key: String,
        bucket: Int,
    ): LoadedImage? = withContext(Dispatchers.IO) {
        val file = cacheFile(context, url) ?: return@withContext null
        val loaded = decode(file, bucket) ?: return@withContext null
        memory.put(key, loaded)
        loaded
    }

    /** 全屏查看用：优先原图，原图下载/解码失败再回退到列表里的中图。 */
    suspend fun loadBest(context: Context, url: String, reqWidth: Int = 1080): LoadedImage? {
        val original = MediaType.originalImageUrl(url)
        if (original != null) {
            load(context, original, reqWidth)?.let { return it }
        }
        return load(context, url, reqWidth)
    }

    /** 原始字节，给 GIF / 保存功能用；走同一份磁盘缓存。 */
    suspend fun readBytes(context: Context, url: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = cacheFile(context, url) ?: return@withContext null
            runCatching { file.readBytes() }.getOrNull()
        }

    /** 保存/全屏 GIF 用：优先原图，失败再回退中图。 */
    suspend fun readBytesBest(context: Context, url: String): ByteArray? {
        val original = MediaType.originalImageUrl(url)
        if (original != null) {
            readBytes(context, original)?.let { return it }
        }
        return readBytes(context, url)
    }

    fun boundsOf(bytes: ByteArray): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else {
            null
        }
    }

    private fun cacheFile(context: Context, url: String): File? {
        if (url.isBlank()) return null
        val dir = cacheDir(context)
        val file = File(dir, sha1(url))
        if (file.exists() && file.length() > 0L) return file

        val bytes = runCatching { http.getBytes(url) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        val tmp = File(dir, "${file.name}.${System.nanoTime()}.tmp")
        runCatching {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }.onFailure { tmp.delete() }
        if (file.exists() && file.length() > 0L) {
            maybeTrim(context)
            return file
        }
        return null
    }

    private fun decode(file: File, reqWidth: Int): LoadedImage? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inJustDecodeBounds = false
            inSampleSize = sampleSize(bounds.outWidth, reqWidth)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
        return LoadedImage(bitmap, bitmap.width, bitmap.height)
    }

    private fun sampleSize(sourceWidth: Int, reqWidth: Int): Int {
        var sample = 1
        val target = reqWidth.coerceAtLeast(64)
        while (sourceWidth / (sample * 2) >= target) sample *= 2
        return sample
    }

    private fun bucketOf(reqWidth: Int): Int = when {
        reqWidth <= 256 -> 256
        reqWidth <= 512 -> 512
        reqWidth <= 1024 -> 1024
        else -> 2048
    }

    fun diskSize(context: Context): Long {
        val dir = File(context.cacheDir, "images")
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** 超过上限时从最旧的图片开始删，返回删除后的磁盘占用。 */
    fun trimToLimit(context: Context, maxBytes: Long): Long {
        if (maxBytes <= 0L) return diskSize(context)
        val dir = File(context.cacheDir, "images")
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return 0L
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return total
        files.sortedBy { it.lastModified() }.forEach { file ->
            if (total <= maxBytes) return@forEach
            val size = file.length()
            if (file.delete()) total -= size
        }
        return total
    }

    private fun maybeTrim(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastTrimAt < 60_000L) return
        synchronized(trimLock) {
            if (now - lastTrimAt < 60_000L) return
            lastTrimAt = now
            val limitMb = SessionStore(context).imageCacheLimitMb
            trimToLimit(context, limitMb * 1024L * 1024L)
        }
    }

    fun clear(context: Context) {
        memory.evictAll()
        File(context.cacheDir, "images").deleteRecursively()
        lastTrimAt = 0L
    }

    private fun sha1(value: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
