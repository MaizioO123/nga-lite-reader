package com.ngalite.reader.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.util.Log
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ngalite.reader.data.NgaClient
import com.ngalite.reader.data.NgaHttp
import com.ngalite.reader.data.SessionStore
import com.ngalite.reader.ui.components.openBrowser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private const val ACCOUNT_URL = "https://bbs.nga.cn/nuke/account_copy.html?login"
private const val MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * NGA 的网页登录表单在 nuke/account_copy.html 里，由页面脚本按 ?login 参数渲染。
 * 这里把页面抓下来、注入一个最小 __API 桥，再用 WebView 加载：
 * - 不依赖外层 iframe（那套页面在 WebView 里会白屏）
 * - 账号密码只提交给 NGA 官方页面，应用只取 Cookie
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(
    session: SessionStore,
    client: NgaClient,
    onClose: () -> Unit,
    onLoggedIn: (cookie: String, uid: Long, name: String) -> Unit,
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var finishing by remember { mutableStateOf(false) }
    var html by remember { mutableStateOf<String?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var retryKey by remember { mutableIntStateOf(0) }

    BackHandler { onClose() }

    val webView = remember {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.WHITE)
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                loadsImagesAutomatically = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                userAgentString = MOBILE_UA
                builtInZoomControls = false
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = false
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    pageError = null
                    progress = 0
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    progress = 100
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return false
                    val host = (uri.host ?: return false).lowercase()
                    val internal = host == "nga.cn" || host.endsWith(".nga.cn") ||
                        host == "ngabbs.com" || host.endsWith(".ngabbs.com") ||
                        host == "178.com" || host.endsWith(".178.com")
                    if (!internal) {
                        openBrowser(context, uri.toString())
                        return true
                    }
                    return false
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    if (request?.isForMainFrame == true) {
                        pageError = "登录页加载失败：${error?.description ?: "网络错误"}"
                    }
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progress = newProgress
                }

                override fun onConsoleMessage(msg: android.webkit.ConsoleMessage): Boolean {
                    Log.i(
                        "NgaLite",
                        "console ${msg.messageLevel()} ${msg.message()} @${msg.sourceId()}:${msg.lineNumber()}",
                    )
                    return true
                }
            }
        }
    }

    LaunchedEffect(retryKey) {
        loadError = null
        html = null
        try {
            html = withContext(Dispatchers.IO) {
                val bytes = NgaHttp({ session.cookie }).get("nuke/account_copy.html?login")
                val raw = String(bytes, charset("GB18030"))
                raw
                    .replace("charset=GBK", "charset=UTF-8", ignoreCase = true)
                    .replaceFirst("<head>", "<head>" + APP_BRIDGE_SCRIPT)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "登录页加载失败"
        }
    }

    LaunchedEffect(html) {
        val content = html ?: return@LaunchedEffect
        webView.loadDataWithBaseURL(ACCOUNT_URL, content, "text/html", "UTF-8", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.destroy()
            }
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(500)
            if (finishing) break
            val cookie = CookieManager.getInstance().getCookie("https://bbs.nga.cn") ?: continue
            val uid = SessionStore.cookieValue(cookie, "ngaPassportUid")?.toLongOrNull()
            val cid = SessionStore.cookieValue(cookie, "ngaPassportCid")
            if (uid != null && uid > 0 && !cid.isNullOrBlank()) {
                finishing = true
                val name = try {
                    withContext(Dispatchers.IO) { client.fetchSelfName(uid) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } ?: "UID:$uid"
                onLoggedIn(cookie, uid, name)
                break
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "关闭")
            }
            Column(Modifier.weight(1f)) {
                Text("登录 NGA", style = MaterialTheme.typography.titleMedium)
                Text(
                    "登录页由 NGA 官方提供 · 本应用不保存密码",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(Modifier.fillMaxSize()) {
            if (html != null) {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (loadError == null) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(10.dp))
                        Text("正在加载 NGA 登录页…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(
                            loadError ?: "登录页加载失败",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { retryKey++ }) {
                            Text("重试")
                        }
                    }
                }
            }
            val error = pageError
            if (error != null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(16.dp),
                ) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    TextButton(
                        onClick = {
                            pageError = null
                            webView.reload()
                        },
                    ) { Text("重试") }
                }
            }
            if (finishing) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(10.dp))
                        Text("登录成功，正在同步账号信息…")
                    }
                }
            }
        }
    }
}

/**
 * account_copy.html 原本依赖外层登录壳提供的 window.parent.__API。
 * 这里提供一个最小实现：appid/style/ua 返回网页值，登录成功时把 Cookie 写到 .nga.cn。
 */
private const val APP_BRIDGE_SCRIPT = """
<script>
(function(){
  function setCookie(k, v){
    try { document.cookie = k + '=' + v + '; path=/; domain=.nga.cn'; } catch(e) {}
  }
  window.__API = {
    get: function(name, arg){
      switch(name){
        case 'appid': return '5004';
        case 'style': return 'web';
        case 'userAgent': return navigator.userAgent;
        case 'currentUid': return '';
        case 'currentToken':
        case 'currentSid':
        case 'currentUsername':
        case 'login_check':
        case 'checksum':
        case 'argSign':
        case 'deviceid':
          return '';
        case 'loginSuccess':
          try {
            var d = (typeof arg === 'string') ? JSON.parse(arg) : arg;
            if (d && d.uid !== undefined && d.token !== undefined) {
              setCookie('ngaPassportUid', String(d.uid));
              setCookie('ngaPassportCid', String(d.token));
            }
          } catch(e) {}
          return '';
        default: return '';
      }
    },
    getAsync: function(name, arg, callback){
      try { window[callback](name, arg, this.get(name, arg)); } catch(e) {}
    }
  };
  window.alertSuccess = {i: 0, txt: ''};
})();
</script>
"""
