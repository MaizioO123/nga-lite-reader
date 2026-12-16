package com.ngalite.reader.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.NgaException
import com.ngalite.reader.data.ThreadListPage
import com.ngalite.reader.data.ThreadSummary
import com.ngalite.reader.ui.components.ErrorState
import com.ngalite.reader.ui.components.LoadingBox
import com.ngalite.reader.ui.components.PageBar
import com.ngalite.reader.ui.components.ThreadRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

private sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Success(val page: ThreadListPage) : SearchState
    data class Error(val message: String, val loginRequired: Boolean) : SearchState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    initialFid: Int?,
    initialForumName: String?,
    client: NgaClient,
    loginEpoch: Int,
    onBack: () -> Unit,
    onOpenThread: (ThreadSummary) -> Unit,
    onLogin: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submittedQuery by rememberSaveable { mutableStateOf("") }
    var global by rememberSaveable { mutableStateOf(initialFid == null) }
    var page by rememberSaveable { mutableIntStateOf(1) }
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<SearchState>(SearchState.Idle) }
    var showJump by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val requestCounter = remember { AtomicInteger(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    fun changePage(target: Int) {
        if (target == page) return
        page = target
        scope.launch { listState.scrollToItem(0) }
    }

    fun submit() {
        val value = query.trim()
        if (value.isEmpty()) return
        submittedQuery = value
        page = 1
        reload++
        scope.launch { listState.scrollToItem(0) }
        keyboard?.hide()
    }

    LaunchedEffect(Unit) {
        delay(250)
        focusRequester.requestFocus()
        keyboard?.show()
    }

    LaunchedEffect(submittedQuery, global, page, reload, loginEpoch) {
        if (submittedQuery.isBlank()) {
            state = SearchState.Idle
            return@LaunchedEffect
        }
        val requestId = requestCounter.incrementAndGet()
        state = SearchState.Loading
        val nextState = try {
            SearchState.Success(
                client.searchThreads(
                    query = submittedQuery,
                    fid = if (global) null else initialFid,
                    page = page,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: NgaException) {
            SearchState.Error(e.message ?: "搜索失败", e.loginRequired)
        } catch (e: Exception) {
            SearchState.Error(e.message ?: "网络连接失败", false)
        }
        if (requestId == requestCounter.get()) {
            state = nextState
        }
    }

    val success = state as? SearchState.Success

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("搜索帖子", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (success != null) {
                                "${if (global) "全站" else "本版"} · ${success.page.totalRows} 个结果"
                            } else if (initialFid != null && !global) {
                                "本版 · ${initialForumName ?: "当前版块"}"
                            } else {
                                "NGA 全站"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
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
        bottomBar = {
            if (success != null && success.page.totalPages > 1) {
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
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .focusRequester(focusRequester),
                placeholder = { Text("输入关键词，回车搜索") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { submit() }) {
                        Icon(Icons.Default.Search, contentDescription = "搜索")
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )

            if (initialFid != null) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = global,
                        onClick = {
                            if (!global) {
                                global = true
                                changePage(1)
                                reload++
                            }
                        },
                        label = { Text("全站") },
                    )
                    FilterChip(
                        selected = !global,
                        onClick = {
                            if (global) {
                                global = false
                                changePage(1)
                                reload++
                            }
                        },
                        label = { Text("本版 · ${initialForumName ?: "当前版块"}") },
                    )
                }
            }

            Box(Modifier.fillMaxSize()) {
                when (val current = state) {
                    SearchState.Idle -> {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(42.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "搜索 NGA 帖子",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "搜索需要登录；可在当前版块内或全站范围查找",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }
                    SearchState.Loading -> LoadingBox()
                    is SearchState.Error -> ErrorState(
                        message = current.message,
                        loginRequired = current.loginRequired,
                        onRetry = { reload++ },
                        onLogin = onLogin,
                    )
                    is SearchState.Success -> {
                        if (current.page.threads.isEmpty()) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    "没有找到相关帖子",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 12.dp),
                            ) {
                                item {
                                    Text(
                                        "共 ${current.page.totalRows} 个主题",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                                    )
                                }
                                items(current.page.threads, key = { it.tid }) { thread ->
                                    ThreadRow(thread, onClick = { onOpenThread(thread) })
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    )
                                }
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
