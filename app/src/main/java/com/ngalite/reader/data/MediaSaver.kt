package com.ngalite.reader.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/**
 * 把图片/GIF/视频写到系统相册：
 * - Android 10+ 用 MediaStore（分区存储，不需要权限）
 * - Android 8/9 写公共 Pictures/Movies 目录，需要 WRITE_EXTERNAL_STORAGE
 */
object MediaSaver {

    private const val IMAGE_FOLDER = "NGA 轻读"
    private const val VIDEO_FOLDER = "NGA 轻读"

    fun needsLegacyPermission(): Boolean = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P

    fun hasLegacyPermission(context: Context): Boolean {
        if (!needsLegacyPermission()) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun saveImage(context: Context, url: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = ImageLoader.readBytes(context, url)
                ?: downloadWithCookie(context, url)
                ?: error("图片下载失败")
            val mime = MediaType.imageMime(url, bytes)
            val extension = MediaType.extensionOf(url, if (mime == "image/gif") "gif" else "jpg")
            val name = MediaType.displayName(url, extension)
            saveToGallery(context, name, mime, isVideo = false) { it.write(bytes) }
        }
    }

    /** 保存原图；原图下载失败再回退到中图。 */
    suspend fun saveImageBest(context: Context, url: String): Result<Uri> {
        val original = MediaType.originalImageUrl(url)
        if (original == null) return saveImage(context, url)
        val originalResult = saveImage(context, original)
        if (originalResult.isSuccess) return originalResult
        return saveImage(context, url)
    }

    suspend fun saveVideo(context: Context, url: String): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = File(context.cacheDir, "video-${System.nanoTime()}.tmp")
            try {
                val cookie = SessionStore(context).cookie
                NgaHttp({ cookie }).downloadToFile(url, tmp)
                val mime = MediaType.videoMime(url)
                val extension = MediaType.extensionOf(url, "mp4")
                val name = MediaType.displayName(url, extension)
                saveToGallery(context, name, mime, isVideo = true) { output ->
                    tmp.inputStream().use { it.copyTo(output, 64 * 1024) }
                }
            } finally {
                tmp.delete()
            }
        }
    }

    private suspend fun downloadWithCookie(context: Context, url: String): ByteArray? {
        val cookie = SessionStore(context).cookie
        return runCatching {
            NgaHttp({ cookie }).getBytes(url)
        }.getOrNull()
    }

    private fun saveToGallery(
        context: Context,
        name: String,
        mime: String,
        isVideo: Boolean,
        write: (OutputStream) -> Unit,
    ): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) +
                        "/" + if (isVideo) VIDEO_FOLDER else IMAGE_FOLDER,
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: error("无法创建相册条目")
            try {
                resolver.openOutputStream(uri)?.use(write) ?: error("无法写入文件")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return uri
        }

        @Suppress("DEPRECATION")
        val publicDir = Environment.getExternalStoragePublicDirectory(
            if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES,
        )
        val folder = File(publicDir, if (isVideo) VIDEO_FOLDER else IMAGE_FOLDER)
        if (!folder.exists() && !folder.mkdirs()) error("无法创建保存目录")
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', if (mime.startsWith("video")) "mp4" else "jpg")
        var file = File(folder, name)
        var index = 1
        while (file.exists()) {
            file = File(folder, "${base}_$index.$ext")
            index++
        }
        file.outputStream().use(write)
        MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime), null)
        return Uri.fromFile(file)
    }
}
