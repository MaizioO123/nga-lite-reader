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
        val width = reqWidth.coerceAtLeast(64)
        val key = "$url#$width"
        memory.get(key)?.let { return it }

        val running = inFlight[key]
        if (running != null) return running.await()

        // 共享请求不绑定调用方页面；页面退出不会把另一个页面的同一张图取消。
        val appContext = context.applicationContext
        val request = requestScope.async(start = CoroutineStart.LAZY) {
            loadInternal(appContext, url, key, width)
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
        reqWidth: Int,
    ): LoadedImage? = withContext(Dispatchers.IO) {
        val file = cacheFile(context, url) ?: return@withContext null
        val loaded = decode(file, reqWidth)
        if (loaded != null) {
            memory.put(key, loaded)
            maybeTrim(context)
            return@withContext loaded
        }

        // 缓存文件损坏/是 200 的 HTML：删掉重下一次，避免这个 URL 永久失败。
        file.delete()
        val retryFile = cacheFile(context, url) ?: return@withContext null
        val retried = decode(retryFile, reqWidth)
        if (retried == null) {
            retryFile.delete()
            return@withContext null
        }
        memory.put(key, retried)
        maybeTrim(context)
        retried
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
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes != null) maybeTrim(context)
            bytes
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
        if (file.exists() && file.length() > 0L) {
            file.setLastModified(System.currentTimeMillis())
            return file
        }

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

    fun diskSize(context: Context): Long {
        val dir = File(context.cacheDir, "images")
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** 超过上限时从最久未访问的缓存开始删，返回删除后的磁盘占用。 */
    fun trimToLimit(context: Context, maxBytes: Long): Long {
        if (maxBytes <= 0L) return diskSize(context)
        val dir = File(context.cacheDir, "images")
        val all = dir.listFiles()?.filter { it.isFile } ?: return 0L
        val now = System.currentTimeMillis()
        all.filter { it.name.endsWith(".tmp") && now - it.lastModified() > 60 * 60 * 1000L }
            .forEach { it.delete() }

        val files = all.filter { !it.name.endsWith(".tmp") }
        val evicted = CachePolicy.evictedPaths(
            files = files.map {
                CacheFileInfo(it.absolutePath, it.length(), it.lastModified())
            },
            maxBytes = maxBytes,
        ).toSet()
        var total = files.sumOf { it.length() }
        files.filter { it.absolutePath in evicted }.forEach { file ->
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
