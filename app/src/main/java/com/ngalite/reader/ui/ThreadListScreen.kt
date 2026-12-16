package com.ngalite.reader.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ngalite.reader.R
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.NgaException
import com.ngalite.reader.data.ThreadListPage
import com.ngalite.reader.data.ThreadSummary
import com.ngalite.reader.ui.components.ErrorState
import com.ngalite.reader.ui.components.LoadingBox
import com.ngalite.reader.ui.components.PageBar
import com.ngalite.reader.ui.components.ThreadRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

private sealed interface ThreadListState {
    data object Loading : ThreadListState
    data class Success(val page: ThreadListPage) : ThreadListState
    data class Error(val message: String, val loginRequired: Boolean) : ThreadListState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadListScreen(
    fid: Int,
    forumName: String,
    client: NgaClient,
    loginEpoch: Int,
    onBack: () -> Unit,
    onOpenThread: (ThreadSummary) -> Unit,
    onLogin: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    var page by rememberSaveable(fid) { mutableIntStateOf(1) }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<ThreadListState>(ThreadListState.Loading) }
    var showJump by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val requestCounter = remember { AtomicInteger(0) }

    fun changePage(target: Int) {
        if (target == page) return
        page = target
        scope.launch { listState.scrollToItem(0) }
    }

    LaunchedEffect(fid, page, reload, loginEpoch) {
        val requestId = requestCounter.incrementAndGet()
        state = ThreadListState.Loading
        val nextState = try {
            ThreadListState.Success(client.threadList(fid, page))
        } catch (e: CancellationException) {
            throw e
        } catch (e: NgaException) {
            ThreadListState.Error(e.message ?: "加载失败", e.loginRequired)
        } catch (e: Exception) {
            ThreadListState.Error(e.message ?: "网络连接失败", false)
        }
        if (requestId == requestCounter.get()) {
            state = nextState
        }
    }

    val success = state as? ThreadListState.Success

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = {
                    Column {
                        Text(
                            forumName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (success != null) {
                            Text(
                                "第 ${success.page.page} / ${success.page.totalPages} 页 · ${success.page.totalRows} 个主题",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenHistory) {
                        Icon(
                            painterResource(R.drawable.ic_history),
                            contentDescription = "浏览历史",
                        )
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "搜索本版")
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
                    page = success.page.page,
                    totalPages = success.page.totalPages,
                    onPrev = { changePage((page - 1).coerceAtLeast(1)) },
                    onNext = { changePage((page + 1).coerceAtMost(success.page.totalPages)) },
                    onJump = { showJump = true },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                ThreadListState.Loading -> LoadingBox()
                is ThreadListState.Error -> ErrorState(
                    message = current.message,
                    loginRequired = current.loginRequired,
                    onRetry = { reload++ },
                    onLogin = onLogin,
                )
                is ThreadListState.Success -> {
                    if (current.page.threads.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("这个版块暂时没有主题", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 12.dp),
                        ) {
                            items(current.page.threads, key = { it.tid }) { thread ->
                                ThreadRow(thread, onClick = { onOpenThread(thread) })
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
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
                        "共 ${success.page.totalPages} 页",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = input,
                        onValueChange = { value -> input = value.filter { it.isDigit() }.take(7) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        label = { Text("页码") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = input.toIntOrNull()
                        if (target != null) {
                            changePage(target.coerceIn(1, success.page.totalPages))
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
}
