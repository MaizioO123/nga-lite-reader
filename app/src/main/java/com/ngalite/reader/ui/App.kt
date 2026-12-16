package com.ngalite.reader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.foundation.isSystemInDarkTheme
import com.ngalite.reader.bbcode.SmileyRepository
import com.ngalite.reader.data.HistoryEntry
import com.ngalite.reader.data.HistoryStore
import com.ngalite.reader.data.ImageLoader
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.SessionStore
import com.ngalite.reader.ui.components.SystemBars
import com.ngalite.reader.ui.components.openBrowser
import com.ngalite.reader.ui.theme.NgaLiteTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Directory : Screen
    data object Settings : Screen
    data object History : Screen
    data class ThreadList(val fid: Int, val name: String) : Screen
    data class Thread(
        val tid: Long,
        val fid: Int = 0,
        val title: String? = null,
        val page: Int = 1,
    ) : Screen
    data class Search(val fid: Int?, val forumName: String?) : Screen
}

class NavState {
    var stack by mutableStateOf<List<Screen>>(listOf(Screen.Home))
        private set

    val current: Screen get() = stack.last()
    val canPop: Boolean get() = stack.size > 1

    fun push(screen: Screen) {
        stack = stack + screen
    }

    fun pop() {
        if (canPop) stack = stack.dropLast(1)
    }
}

private fun threadIdFromUri(uri: String): Long? {
    val isNga = uri.contains("bbs.nga.cn") || uri.contains("ngabbs.com") ||
        uri.contains("nga.178.com") || uri.startsWith("ngalite://thread/")
    if (!isNga) return null
    val match = Regex("""[?&]tid=(\d+)""").find(uri)
        ?: Regex("""ngalite://thread/(\d+)""").find(uri)
    return match?.groupValues?.get(1)?.toLongOrNull()
}

@Composable
fun NgaLiteApp(
    session: SessionStore,
    startWithLogin: Boolean = false,
    startThreadId: Long? = null,
    startVideoUrl: String? = null,
) {
    val context = LocalContext.current
    val client = remember { NgaClient(context, session) }
    val smileys = remember { SmileyRepository(context) }
    val historyStore = remember { HistoryStore(context) }
    val nav = remember { NavState() }
    val screenStateHolder = rememberSaveableStateHolder()

    var historyVersion by remember { mutableIntStateOf(0) }

    var themeMode by remember { mutableStateOf(session.themeMode) }
    var fontScale by remember { mutableFloatStateOf(session.fontScale) }
    var loginEpoch by remember { mutableIntStateOf(0) }
    var showLogin by remember { mutableStateOf(startWithLogin) }
    var deepLinkHandled by remember { mutableStateOf(false) }
    var debugVideo by remember { mutableStateOf(startVideoUrl) }

    LaunchedEffect(startThreadId) {
        if (!deepLinkHandled && startThreadId != null && startThreadId > 0) {
            deepLinkHandled = true
            nav.push(Screen.Thread(startThreadId))
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            ImageLoader.trimToLimit(
                context,
                session.imageCacheLimitMb * 1024L * 1024L,
            )
        }
    }

    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }

    val uriHandler = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                val tid = threadIdFromUri(uri)
                if (tid != null) {
                    nav.push(Screen.Thread(tid))
                } else {
                    openBrowser(context, uri)
                }
            }
        }
    }

    NgaLiteTheme(darkTheme = dark, fontScale = fontScale) {
        SystemBars(dark)
        BackHandler(enabled = !showLogin && nav.canPop) { nav.pop() }

        if (showLogin) {
            LoginScreen(
                session = session,
                client = client,
                onClose = { showLogin = false },
                onLoggedIn = { cookie, uid, name ->
                    session.saveLogin(cookie, uid, name)
                    loginEpoch++
                    showLogin = false
                },
            )
        } else {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {                val screen = nav.current
                val screenKey = when (screen) {
                    Screen.Home -> "home"
                    Screen.Directory -> "directory"
                    Screen.Settings -> "settings"
                    Screen.History -> "history"
                    is Screen.ThreadList -> "list:${screen.fid}"
                    is Screen.Thread -> "thread:${screen.tid}:${screen.page}"
                    is Screen.Search -> "search:${screen.fid ?: "all"}"
                }
                screenStateHolder.SaveableStateProvider(screenKey) {
                    when (screen) {
                    Screen.Home -> HomeScreen(
                        client = client,
                        session = session,
                        loginEpoch = loginEpoch,
                        onOpenForum = { forum ->
                            nav.push(Screen.ThreadList(forum.fid, forum.name))
                        },
                        onOpenDirectory = { nav.push(Screen.Directory) },
                        onOpenSettings = { nav.push(Screen.Settings) },
                        onOpenSearch = { nav.push(Screen.Search(null, null)) },
                        onOpenHistory = { nav.push(Screen.History) },
                        onLogin = { showLogin = true },
                    )

                    Screen.Directory -> ForumDirectoryScreen(
                        client = client,
                        onBack = { nav.pop() },
                        onOpenForum = { forum ->
                            nav.push(Screen.ThreadList(forum.fid, forum.name))
                        },
                    )

                    Screen.Settings -> SettingsScreen(
                        session = session,
                        client = client,
                        themeMode = themeMode,
                        fontScale = fontScale,
                        onThemeModeChange = {
                            themeMode = it
                            session.themeMode = it
                        },
                        onFontScaleChange = {
                            fontScale = it
                            session.fontScale = it
                        },
                        onBack = { nav.pop() },
                        onLogin = { showLogin = true },
                        onSessionChanged = { loginEpoch++ },
                    )

                    is Screen.ThreadList -> ThreadListScreen(
                        fid = screen.fid,
                        forumName = screen.name,
                        client = client,
                        loginEpoch = loginEpoch,
                        onBack = { nav.pop() },
                        onOpenThread = { thread ->
                            nav.push(Screen.Thread(thread.tid, thread.fid, thread.subject))
                        },
                        onLogin = { showLogin = true },
                        onOpenSearch = { nav.push(Screen.Search(screen.fid, screen.name)) },
                        onOpenHistory = { nav.push(Screen.History) },
                    )

                    is Screen.Thread -> ThreadDetailScreen(
                        tid = screen.tid,
                        initialTitle = screen.title,
                        initialPage = screen.page,
                        client = client,
                        smileys = smileys,
                        loginEpoch = loginEpoch,
                        onBack = { nav.pop() },
                        onLogin = { showLogin = true },
                        onOpenThread = { tid -> nav.push(Screen.Thread(tid)) },
                        onViewed = { detail ->
                            historyStore.record(
                                HistoryEntry(
                                    tid = detail.tid,
                                    fid = detail.fid,
                                    title = detail.subject,
                                    forumName = detail.forumName,
                                    page = detail.page,
                                    viewedAt = System.currentTimeMillis(),
                                )
                            )
                            historyVersion++
                        },
                    )

                    Screen.History -> HistoryScreen(
                        store = historyStore,
                        refreshKey = historyVersion,
                        onBack = { nav.pop() },
                        onOpen = { entry ->
                            nav.push(Screen.Thread(entry.tid, entry.fid, entry.title, entry.page))
                        },
                    )

                    is Screen.Search -> SearchScreen(
                        initialFid = screen.fid,
                        initialForumName = screen.forumName,
                        client = client,
                        loginEpoch = loginEpoch,
                        onBack = { nav.pop() },
                        onOpenThread = { thread ->
                            nav.push(Screen.Thread(thread.tid, thread.fid, thread.subject))
                        },
                        onLogin = { showLogin = true },
                    )
                }
                }
            }
            debugVideo?.let { url -> VideoPlayerDialog(url = url, onClose = { debugVideo = null }) }
        }
    }
}
