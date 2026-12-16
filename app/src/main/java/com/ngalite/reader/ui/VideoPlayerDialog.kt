package com.ngalite.reader.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.ngalite.reader.data.MediaSaver
import com.ngalite.reader.data.MediaType
import com.ngalite.reader.data.SessionStore
import com.ngalite.reader.ui.components.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private fun formatTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}

@Composable
fun VideoPlayerDialog(
    url: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableIntStateOf(0) }
    var position by remember { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var startedPrepare by remember { mutableStateOf(false) }

    BackHandler { onClose() }

    fun save() {
        if (saving) return
        saving = true
        scope.launch {
            val result = MediaSaver.saveVideo(context, url)
            saving = false
            Toast.makeText(
                context,
                if (result.isSuccess) "视频已保存到相册" else "保存失败：${result.exceptionOrNull()?.message ?: "未知错误"}",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) save() else Toast.makeText(context, "没有存储权限，无法保存", Toast.LENGTH_SHORT).show()
    }

    fun requestSave() {
        if (MediaSaver.needsLegacyPermission() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            save()
        }
    }

    val textureView = remember { TextureView(context) }

    fun prepare(texture: SurfaceTexture) {
        if (startedPrepare) return
        startedPrepare = true
        val mp = MediaPlayer()
        mp.setSurface(Surface(texture))
        mp.setOnPreparedListener { mediaPlayer ->
            prepared = true
            duration = mediaPlayer.duration.coerceAtLeast(0)
            mediaPlayer.start()
            playing = true
        }
        mp.setOnCompletionListener {
            playing = false
            position = duration
        }
        mp.setOnErrorListener { _, what, extra ->
            error = "视频播放失败（$what/$extra）"
            playing = false
            true
        }
        player = mp
        runCatching {
            val headers = mutableMapOf(
                "User-Agent" to "NGA_WP_JW",
                "Referer" to "https://bbs.nga.cn/",
            )
            val cookie = SessionStore(context).cookie
            if (cookie.isNotBlank() && MediaType.isNgaUrl(url)) headers["Cookie"] = cookie
            mp.setDataSource(context, Uri.parse(url), headers)
            mp.prepareAsync()
        }.onFailure {
            error = "视频加载失败：${it.message}"
        }
    }

    DisposableEffect(Unit) {
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                prepare(texture)
            }

            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                runCatching { player?.setSurface(null) }
                return true
            }

            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
        }
        if (textureView.isAvailable) {
            textureView.surfaceTexture?.let { prepare(it) }
        }
        onDispose {
            runCatching { player?.setSurface(null) }
            runCatching { player?.stop() }
            runCatching { player?.release() }
            player = null
        }
    }

    LaunchedEffect(playing, prepared) {
        while (isActive && prepared) {
            position = runCatching { player?.currentPosition ?: position }.getOrDefault(position)
            delay(500)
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
            AndroidView(
                factory = { textureView },
                modifier = Modifier.fillMaxSize(),
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = Color.White)
                }
                Text(
                    "视频",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { requestSave() }, enabled = !saving) {
                    Text(if (saving) "保存中…" else "保存", color = Color.White)
                }
            }

            if (error != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        error ?: "",
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            } else if (!prepared) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("正在加载视频…", color = Color.White.copy(alpha = 0.7f))
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (playing) "暂停" else "播放",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .background(Color.White.copy(alpha = 0.12f), shape = MaterialTheme.shapes.small)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .clickable {
                                val mp = player
                                if (mp != null) {
                                    if (playing) {
                                        runCatching { mp.pause() }
                                        playing = false
                                    } else {
                                        runCatching { mp.start() }
                                        playing = true
                                    }
                                }
                            },
                    )
                    Text(
                        "${formatTime(position)} / ${formatTime(duration)}",
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                Slider(
                    value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
                    onValueChange = { value ->
                        position = value.toInt()
                        runCatching { player?.seekTo(position) }
                    },
                    valueRange = 0f..(if (duration > 0) duration.toFloat() else 1f),
                )
            }
        }
    }
}
