package com.ngalite.reader.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ngalite.reader.bbcode.Bbcode
import com.ngalite.reader.bbcode.Block
import com.ngalite.reader.bbcode.SmileyRepository
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.NgaException
import com.ngalite.reader.data.NgaLinks
import com.ngalite.reader.data.Post
import com.ngalite.reader.data.ThreadDetail
import com.ngalite.reader.ui.components.ErrorState
import com.ngalite.reader.ui.components.LoadingBox
import com.ngalite.reader.ui.components.PageBar
import com.ngalite.reader.ui.components.collectImageUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

private sealed interface ThreadState {
    data object Loading : ThreadState
    data class Success(val detail: ThreadDetail) : ThreadState
    data class Error(val message: String, val loginRequired: Boolean) : ThreadState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadDetailScreen(
    tid: Long,
    initialTitle: String?,
    initialPage: Int = 1,
    client: NgaClient,
    smileys: SmileyRepository,
    loginEpoch: Int,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenThread: (Long) -> Unit,
    onViewed: (ThreadDetail) -> Unit,
) {
    var page by rememberSaveable(tid, initialPage) {
        mutableIntStateOf(initialPage.coerceAtLeast(1))
    }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<ThreadState>(ThreadState.Loading) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val requestCounter = remember { AtomicInteger(0) }
    var viewerImages by remember { mutableStateOf<List<String>>(emptyList()) }
    var viewerIndex by remember { mutableStateOf(-1) }
    var videoUrl by remember { mutableStateOf<String?>(null) }
    var showJump by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun copyThreadLink() {
        val linkPage = (state as? ThreadState.Success)?.detail?.page ?: page
        val link = NgaLinks.thread(tid, linkPage)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null) {
            Toast.makeText(context, "无法访问剪贴板", Toast.LENGTH_SHORT).show()
            return
        }
        clipboard.setPrimaryClip(ClipData.newPlainText("NGA 帖子链接", link))
        Toast.makeText(context, "链接已复制，可粘贴分享", Toast.LENGTH_SHORT).show()
    }

    fun changePage(target: Int) {
        if (target == page) return
        page = target
        scope.launch { listState.scrollToItem(0) }
    }

    LaunchedEffect(tid, page, reload, loginEpoch) {
        val requestId = requestCounter.incrementAndGet()
        state = ThreadState.Loading
        val nextState = try {
            val detail = client.readThread(tid, page)
            if (requestId == requestCounter.get()) {
                onViewed(detail)
            }
            ThreadState.Success(detail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: NgaException) {
            ThreadState.Error(e.message ?: "加载失败", e.loginRequired)
        } catch (e: Exception) {
            ThreadState.Error(e.message ?: "网络连接失败", false)
        }
        if (requestId == requestCounter.get()) {
            state = nextState
        }
    }

    val success = state as? ThreadState.Success
    val title = success?.detail?.subject?.takeIf { it.isNotBlank() }
        ?: initialTitle?.takeIf { it.isNotBlank() }
        ?: "帖子"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { copyThreadLink() }) {
                        Icon(Icons.Default.Share, contentDescription = "复制帖子链接")
                    }
                    IconButton(onClick = { reload++ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (success != null) {
                PageBar(
                    page = success.detail.page,
                    totalPages = success.detail.totalPages,
                    onPrev = { changePage((page - 1).coerceAtLeast(1)) },
                    onNext = { changePage((page + 1).coerceAtMost(success.detail.totalPages)) },
                    onJump = { showJump = true },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                ThreadState.Loading -> LoadingBox()
                is ThreadState.Error -> ErrorState(
                    message = current.message,
                    loginRequired = current.loginRequired,
                    onRetry = { reload++ },
                    onLogin = onLogin,
                )
                is ThreadState.Success -> {
                    val detail = current.detail
                    val rendered = remember(detail) {
                        detail.posts.map { post ->
                            val blocks = runCatching { Bbcode.parse(post.content, detail.attachBase) }
                                .getOrElse { emptyList() }
                            post to blocks
                        }
                    }
                    val images = remember(rendered) {
                        rendered.flatMap { collectImageUrls(it.second) }.distinct()
                    }
                    if (detail.posts.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("没有可显示的楼层", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        ) {
                            item(key = "header") {
                                ThreadHeader(detail)
                            }
                            items(rendered, key = { it.first.pid.takeIf { pid -> pid > 0 } ?: "floor-${it.first.floor}" }) { pair ->
                                val post = pair.first
                                val blocks = pair.second
                                PostCard(
                                    post = post,
                                    blocks = blocks,
                                    smileys = smileys,
                                    onOpenImage = { url ->
                                        viewerImages = images
                                        viewerIndex = images.indexOf(url).coerceAtLeast(0)
                                    },
                                    onOpenVideo = { videoUrl = it },
                                    onOpenThread = onOpenThread,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJump && success != null) {
        var input by remember { mutableStateOf(page.toString()) }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text("跳转到指定页") },
            text = {
                Column {
                    Text(
                        "共 ${success.detail.totalPages} 页",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { value -> input = value.filter { it.isDigit() }.take(6) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                        ),
                        label = { Text("页码") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = input.toIntOrNull()
                        if (target != null) {
                            changePage(target.coerceIn(1, success.detail.totalPages))
                        }
                        showJump = false
                    },
                ) { Text("跳转") }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) { Text("取消") }
            },
        )
    }

    if (viewerIndex in viewerImages.indices) {
        ImageViewerDialog(
            urls = viewerImages,
            initialIndex = viewerIndex,
            onClose = { viewerIndex = -1 },
        )
    }

    videoUrl?.let { url ->
        VideoPlayerDialog(url = url, onClose = { videoUrl = null })
    }
}

@Composable
private fun ThreadHeader(detail: ThreadDetail) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 16.dp),
    ) {
        Text(
            detail.subject.ifBlank { "（无标题）" },
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                detail.forumName.ifBlank { "NGA" },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                " · ${detail.totalRows} 楼 · 第 ${detail.page} / ${detail.totalPages} 页",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PostCard(
    post: Post,
    blocks: List<Block>,
    smileys: SmileyRepository,
    onOpenImage: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenThread: (Long) -> Unit,
) {
    val op = post.isOp
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (op) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        if (op) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    if (op) "楼主" else "#${post.floor}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (op) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                post.author,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.weight(1f))
            Text(
                post.postDate,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.height(12.dp))
        BbcodeView(
            blocks = blocks,
            smileys = smileys,
            onOpenImage = onOpenImage,
            onOpenVideo = onOpenVideo,
        )
        if (!post.alterInfo.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "修改记录：" + post.alterInfo.replace('\t', ' ').take(120),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            )
        }
        if (post.comments.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                post.comments.take(3).forEach { comment ->
                    Text(
                        text = "${comment.author}：${Bbcode.plainText(Bbcode.parse(comment.content)).trim()}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (post.comments.size > 3) {
                    Text(
                        "还有 ${post.comments.size - 3} 条评论",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (post.score > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "赞 ${post.score}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
            )
        }
    }
    }
}
