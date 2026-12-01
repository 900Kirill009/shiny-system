package ru.cu.deadlines.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.cu.deadlines.BuildConfig
import ru.cu.deadlines.net.verifyCookie
import ru.cu.deadlines.storage.CookieInput
import ru.cu.deadlines.storage.SessionStore
import ru.cu.deadlines.ui.theme.CuDeadlinesTheme
import ru.cu.deadlines.widget.WidgetRenderer

/**
 * Запасной вход через сайт CU. Открывается только по явной кнопке в приложении.
 * WebView урезан до одного домена: без файлов, без мостов в приложение,
 * без сторонних cookie, без HTTP и без отладки в релизе.
 */
class WebLoginActivity : ComponentActivity() {

    private val scope = CoroutineScope(Dispatchers.Main)
    private var web: WebView? = null
    private var captured: String? = null
    private var state by mutableStateOf(LoginState())

    data class LoginState(val message: String = "Откройте страницу CU и войдите как обычно", val busy: Boolean = false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val view = web
                if (view != null && view.canGoBack()) view.goBack() else close(false)
            }
        })
        setContent {
            CuDeadlinesTheme {
                LoginScreen(
                    state = state,
                    onClose = { close(false) },
                    onWebView = { view -> web = view },
                )
            }
        }
    }

    @Composable
    private fun LoginScreen(state: LoginState, onClose: () -> Unit, onWebView: (WebView) -> Unit) {
        Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Вход через сайт CU", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (state.busy) CircularProgressIndicator(Modifier.padding(8.dp))
                TextButton(onClick = onClose) { Text("Закрыть") }
            }
            Text(
                state.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).also { view ->
                        harden(view)
                        onWebView(view)
                        view.loadUrl(LOGIN_URL)
                    }
                },
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun harden(view: WebView) {
        with(view.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            setGeolocationEnabled(false)
            saveFormData = false
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            safeBrowsingEnabled = true
            textZoom = 100
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        view.isLongClickable = false
        view.setOnLongClickListener { true }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, false)
        }

        view.webViewClient = object : WebViewClient() {
            // HttpOnly-cookie не видна через getCookie, зато есть в заголовках запросов.
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                val host = request.url.host.orEmpty()
                if (request.url.scheme == "https" && allowedHost(host)) {
                    request.requestHeaders?.get("Cookie")
                        ?.let { header -> captured = CookieInput.normalize(header) ?: captured }
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme.orEmpty()
                val host = request.url.host.orEmpty()
                if (scheme == "https" && allowedHost(host)) return false
                Toast.makeText(this@WebLoginActivity, "Внешние ссылки здесь отключены", Toast.LENGTH_SHORT).show()
                return true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Toast.makeText(this@WebLoginActivity, "Страница входа упала, попробуйте снова", Toast.LENGTH_SHORT).show()
                close(false)
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                val fromManager = CookieManager.getInstance().getCookie(LOGIN_URL)
                    ?.let { CookieInput.normalize(it) }
                val cookie = captured ?: fromManager
                if (cookie != null && captured != cookie) captured = cookie
                if (state.busy) return
                val current = CookieInput.normalize(cookie)
                if (current != null && view.url.orEmpty().contains("/learn")) {
                    accept(current)
                } else {
                    state = state.copy(message = "Войдите на сайте — приложение само заберёт cookie")
                }
            }
        }
    }

    private fun accept(cookie: String) {
        state = state.copy(busy = true, message = "Проверяю сессию…")
        scope.launch {
            val result = withContext(Dispatchers.IO) { verifyCookie(cookie) }
            if (result.isSuccess) {
                SessionStore(this@WebLoginActivity).cookie = cookie
                withContext(Dispatchers.IO) { WidgetRenderer.renderAll(this@WebLoginActivity) }
                close(true)
            } else {
                state = state.copy(busy = false, message = "Сессия не подошла: ${result.exceptionOrNull()?.message ?: "ошибка"}")
            }
        }
    }

    private fun close(ok: Boolean) {
        runCatching {
            web?.stopLoading()
            web?.loadUrl("about:blank")
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        setResult(if (ok) RESULT_OK else RESULT_CANCELED, Intent())
        finish()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    private fun allowedHost(host: String): Boolean =
        host == "centraluniversity.ru" || host.endsWith(".centraluniversity.ru")

    companion object {
        private const val LOGIN_URL = "https://my.centraluniversity.ru"
    }
}
