package com.ngalite.reader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ngalite.reader.BuildConfig
import com.ngalite.reader.data.ImageLoader
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.SessionStore
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: SessionStore,
    client: NgaClient,
    themeMode: String,
    fontScale: Float,
    onThemeModeChange: (String) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onSessionChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var forumCacheBytes by remember { mutableLongStateOf(0L) }
    var limitMb by remember { mutableIntStateOf(session.imageCacheLimitMb) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showCookieDialog by remember { mutableStateOf(false) }
    var showLimitDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val sizes = withContext(Dispatchers.IO) {
            ImageLoader.diskSize(context) to client.forumCacheSize()
        }
        cacheBytes = sizes.first
        forumCacheBytes = sizes.second
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("设置", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            item { AccountCard(session, onLogin, onSessionChanged) }
            item { SectionTitle("外观") }
            item {
                SettingCard {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text("主题", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeChip("跟随系统", "system", themeMode, onThemeModeChange)
                            ThemeChip("浅色", "light", themeMode, onThemeModeChange)
                            ThemeChip("深色", "dark", themeMode, onThemeModeChange)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("正文字号", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "${(fontScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Slider(
                            value = fontScale,
                            onValueChange = onFontScaleChange,
                            valueRange = 0.85f..1.35f,
                            steps = 9,
                        )
                        Text(
                            "调整后帖子正文会立即变化",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { SectionTitle("数据") }
            item {
                SettingCard {
                    SettingRow(
                        title = "图片缓存",
                        subtitle = formatBytes(cacheBytes),
                        action = "清除",
                    ) {
                        scope.launch {
                            val size = withContext(Dispatchers.IO) {
                                ImageLoader.clear(context)
                                ImageLoader.diskSize(context)
                            }
                            cacheBytes = size
                            notice = "图片缓存已清除"
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    SettingRow(
                        title = "图片缓存上限",
                        subtitle = "$limitMb MB · 超出自动删除最旧缓存",
                        action = "修改",
                    ) { showLimitDialog = true }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    SettingRow(
                        title = "版块目录缓存",
                        subtitle = formatBytes(forumCacheBytes),
                        action = "清除",
                    ) {
                        client.clearForumCache()
                        forumCacheBytes = 0L
                        notice = "版块目录缓存已清除"
                    }
                }
            }
            item { SectionTitle("账号") }
            item {
                SettingCard {
                    SettingRow(
                        title = "手动导入 Cookie",
                        subtitle = "WebView 登录失败时的备用方案",
                        action = "导入",
                    ) { showCookieDialog = true }
                }
            }
            item { SectionTitle("关于") }
            item {
                SettingCard {
                    SettingRow(
                        title = "NGA浏览器",
                        subtitle = "版本 ${BuildConfig.VERSION_NAME} · 非官方只读客户端",
                        action = null,
                    ) {}
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "本应用只读取 NGA 公开页面内容，不提供发帖、回复或任何写操作。" +
                                "内容版权归 NGA 及原作者所有。登录信息仅保存在本机，不会上传到第三方服务器。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            notice?.let { text ->
                item {
                    Text(
                        text,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }

    if (showCookieDialog) {
        ManualCookieDialog(
            session = session,
            onDismiss = { showCookieDialog = false },
            onSaved = {
                showCookieDialog = false
                onSessionChanged()
            },
        )
    }

    if (showLimitDialog) {
        var input by remember { mutableStateOf(limitMb.toString()) }
        AlertDialog(
            onDismissRequest = { showLimitDialog = false },
            title = { Text("图片缓存上限") },
            text = {
                Column {
                    Text(
                        "范围 50–2000 MB；超过后自动删除最旧的图片缓存。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { value ->
                            input = value.filter { it.isDigit() }.take(4)
                        },
                        singleLine = true,
                        label = { Text("MB") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val next = input.toIntOrNull()
                            ?.coerceIn(
                                SessionStore.MIN_IMAGE_CACHE_LIMIT_MB,
                                SessionStore.MAX_IMAGE_CACHE_LIMIT_MB,
                            )
                            ?: limitMb
                        limitMb = next
                        session.imageCacheLimitMb = next
                        showLimitDialog = false
                        scope.launch {
                            val size = withContext(Dispatchers.IO) {
                                ImageLoader.trimToLimit(context, next * 1024L * 1024L)
                                ImageLoader.diskSize(context)
                            }
                            cacheBytes = size
                            notice = "图片缓存上限已改为 $next MB"
                        }
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showLimitDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AccountCard(
    session: SessionStore,
    onLogin: () -> Unit,
    onSessionChanged: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (session.isLoggedIn) {
                        session.userName.ifBlank { "UID ${session.uid}" }
                    } else {
                        "未登录"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (session.isLoggedIn) "UID ${session.uid}" else "登录后可访问网事杂谈、收藏版块",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (session.isLoggedIn) {
                OutlinedButton(
                    onClick = {
                        session.clearLogin()
                        onSessionChanged()
                    },
                ) { Text("退出") }
            } else {
                Button(onClick = onLogin) { Text("登录") }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        content()
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    action: String?,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = action != null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle.isNotBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (action != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ThemeChip(
    label: String,
    value: String,
    current: String,
    onChange: (String) -> Unit,
) {
    FilterChip(
        selected = current == value,
        onClick = { onChange(value) },
        label = { Text(label) },
    )
}

@Composable
private fun ManualCookieDialog(
    session: SessionStore,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    var text by remember { mutableStateOf(session.cookie) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("手动导入 Cookie") },
        text = {
            Column {
                Text(
                    "在电脑浏览器登录 NGA 后，从开发者工具 Network 里复制请求头 Cookie，" +
                        "至少包含 ngaPassportUid 和 ngaPassportCid。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = null
                    },
                    minLines = 4,
                    maxLines = 7,
                    placeholder = { Text("粘贴 Cookie，至少包含 ngaPassportUid 和 ngaPassportCid 两项") },
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val uid = SessionStore.cookieValue(text, "ngaPassportUid")?.toLongOrNull()
                    val cid = SessionStore.cookieValue(text, "ngaPassportCid")
                    if (uid == null || uid <= 0 || cid.isNullOrBlank()) {
                        error = "Cookie 缺少有效的 ngaPassportUid / ngaPassportCid"
                    } else {
                        session.saveLogin(text.trim(), uid, "UID:$uid")
                        onSaved()
                    }
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "${kb.roundToInt()} KB"
    val mb = kb / 1024.0
    return String.format(java.util.Locale.CHINA, "%.1f MB", mb)
}
