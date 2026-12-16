package com.ngalite.reader.ui.components

import android.content.Context
import android.graphics.Canvas
import android.graphics.Movie
import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ngalite.reader.data.ImageLoader
import com.ngalite.reader.data.MediaType
import kotlin.math.min

private sealed interface GifState {
    data object Loading : GifState
    data class Ready(val bytes: ByteArray, val width: Int, val height: Int) : GifState
    data object Failed : GifState
}

/** 用 android.graphics.Movie 逐帧绘制 GIF，兼容 minSdk 26，不引第三方库。 */
class GifMovieView(context: Context) : View(context) {

    private var movie: Movie? = null
    private var startedAt = 0L

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
    }

    fun setBytes(bytes: ByteArray) {
        movie = runCatching { Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
        startedAt = SystemClock.uptimeMillis()
        requestLayout()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startedAt = SystemClock.uptimeMillis()
    }

    override fun onDraw(canvas: Canvas) {
        val gif = movie ?: return
        val duration = gif.duration().let { if (it > 0) it else 1000 }
        val now = SystemClock.uptimeMillis()
        gif.setTime(((now - startedAt) % duration).toInt())

        val sw = gif.width().toFloat()
        val sh = gif.height().toFloat()
        if (sw <= 0f || sh <= 0f || width == 0 || height == 0) return
        val scale = min(width / sw, height / sh)
        val dx = (width - sw * scale) / 2f
        val dy = (height - sh * scale) / 2f
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        gif.draw(canvas, 0f, 0f)
        canvas.restore()
        if (duration > 0) postInvalidateOnAnimation()
    }
}

@Composable
fun NgaGifImage(
    url: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val state by produceState<GifState>(initialValue = GifState.Loading, url) {
        val bytes = ImageLoader.readBytes(context, url)
        if (bytes == null || !MediaType.isGifBytes(bytes)) {
            value = GifState.Failed
        } else {
            val bounds = ImageLoader.boundsOf(bytes)
            value = if (bounds != null) GifState.Ready(bytes, bounds.first, bounds.second) else GifState.Failed
        }
    }
    val ready = state as? GifState.Ready
    val ratio = ready?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
    val base = modifier
        .aspectRatio(ratio.coerceIn(0.22f, 3.2f))
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.surfaceVariant)
    Box(
        modifier = if (onClick != null) base.clickable { onClick() } else base,
        contentAlignment = Alignment.Center,
    ) {
        when (val current = state) {
            is GifState.Ready -> AndroidView(
                factory = { ctx -> GifMovieView(ctx) },
                update = { view ->
                    view.setBytes(current.bytes)
                    view.setOnClickListener(if (onClick != null) View.OnClickListener { onClick() } else null)
                },
                modifier = Modifier.fillMaxSize(),
            )
            is GifState.Failed -> Text(
                "GIF 加载失败",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GifState.Loading -> CircularProgressIndicator(
                modifier = Modifier.fillMaxSize(0.12f),
                strokeWidth = 2.dp,
            )
        }
    }
}

/** 全屏查看器里的 GIF：自动播放、点按关闭，不做缩放（GIF 本身是动的）。 */
@Composable
fun GifFullScreenImage(
    url: String,
    onTap: () -> Unit,
) {
    val context = LocalContext.current
    var failed by remember(url) { mutableStateOf(false) }
    val bytes by produceState<ByteArray?>(initialValue = null, url) {
        failed = false
        val loaded = ImageLoader.readBytesBest(context, url)?.takeIf { MediaType.isGifBytes(it) }
        if (loaded == null) failed = true
        value = loaded
    }
    val data = bytes
    if (data == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (failed) {
                Text("GIF 加载失败", color = Color.White)
            } else {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
        }
        return
    }
    AndroidView(
        factory = { ctx ->
            GifMovieView(ctx).apply {
                setOnClickListener { onTap() }
            }
        },
        update = { it.setBytes(data) },
        modifier = Modifier.fillMaxSize(),
    )
}
