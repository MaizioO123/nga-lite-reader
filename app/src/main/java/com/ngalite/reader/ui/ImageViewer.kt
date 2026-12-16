package com.ngalite.reader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.ngalite.reader.data.ImageLoader
import com.ngalite.reader.data.LoadedImage
import com.ngalite.reader.data.MediaSaver
import com.ngalite.reader.data.MediaType
import com.ngalite.reader.ui.components.GifFullScreenImage
import com.ngalite.reader.ui.components.findActivity
import kotlinx.coroutines.launch

@Composable
fun ImageViewerDialog(
    urls: List<String>,
    initialIndex: Int,
    onClose: () -> Unit,
) {
    if (urls.isEmpty()) return
    var index by remember(urls) { mutableIntStateOf(initialIndex.coerceIn(0, urls.lastIndex)) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var pendingSaveUrl by remember { mutableStateOf<String?>(null) }

    fun doSave(target: String) {
        if (saving) return
        saving = true
        scope.launch {
            val result = MediaSaver.saveImageBest(context, target)
            saving = false
            Toast.makeText(
                context,
                if (result.isSuccess) "已保存到相册" else "保存失败：${result.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = pendingSaveUrl
        pendingSaveUrl = null
        if (granted && target != null) {
            doSave(target)
        } else if (!granted) {
            Toast.makeText(context, "没有存储权限，无法保存", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestSave() {
        val target = urls[index]
        if (MediaSaver.needsLegacyPermission() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingSaveUrl = target
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            doSave(target)
        }
    }
    val view = LocalView.current
    DisposableEffect(Unit) {
        val activity = view.context.findActivity()
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = controller?.isAppearanceLightStatusBars
        val lightNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = lightStatus ?: false
            controller?.isAppearanceLightNavigationBars = lightNav ?: false
        }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            ZoomableRemoteImage(
                url = urls[index],
                onTap = onClose,
                modifier = Modifier.fillMaxSize(),
            )

            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        "${index + 1} / ${urls.size}",
                        color = Color.White,
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { requestSave() }, enabled = !saving) {
                    Text(if (saving) "保存中…" else "保存", color = Color.White)
                }
            }

            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (urls.size > 1) {
                    IconButton(
                        onClick = { index = (index - 1 + urls.size) % urls.size },
                    ) {
                        Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "上一张", tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "双指缩放 · 双击放大 · 点按关闭",
                        color = Color.White.copy(alpha = 0.72f),
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = { index = (index + 1) % urls.size },
                    ) {
                        Icon(Icons.Default.KeyboardArrowRight, contentDescription = "下一张", tint = Color.White)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "双指缩放 · 双击放大 · 点按关闭",
                        color = Color.White.copy(alpha = 0.72f),
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    )
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ZoomableRemoteImage(
    url: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (MediaType.isGifUrl(url)) {
        GifFullScreenImage(url = url, onTap = onTap)
        return
    }
    val context = LocalContext.current
    var loadFailed by remember(url) { mutableStateOf(false) }
    val image by produceState<LoadedImage?>(initialValue = null, url) {
        loadFailed = false
        val loaded = ImageLoader.loadBest(context, url, 2048)
        if (loaded == null) loadFailed = true
        value = loaded
    }
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { androidx.compose.runtime.mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 6f)
        scale = nextScale
        offset = if (nextScale > 1.001f) offset + panChange else Offset.Zero
    }

    Box(
        modifier = modifier
            .transformable(transformState)
            .pointerInput(url) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val loaded = image
        if (loaded != null) {
            Image(
                bitmap = loaded.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
        } else if (loadFailed) {
            Text("图片加载失败", color = Color.White, style = MaterialTheme.typography.bodySmall)
        } else {
            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
        }
    }
}
