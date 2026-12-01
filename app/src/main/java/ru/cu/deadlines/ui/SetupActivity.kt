package ru.cu.deadlines.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import ru.cu.deadlines.R
import ru.cu.deadlines.net.verifyCookie
import ru.cu.deadlines.storage.CookieInput
import ru.cu.deadlines.storage.SessionStore
import ru.cu.deadlines.widget.WidgetRenderer
import ru.cu.deadlines.work.RefreshScheduler

/**
 * Один экран: либо вход через обычную страницу CU, либо вставка строки cookie.
 * Перед сохранением cookie проверяется живым запросом к профилю.
 */
class SetupActivity : Activity() {

    private enum class Mode { WEB, MANUAL }

    private lateinit var session: SessionStore
    private lateinit var web: WebView
    private lateinit var cookieField: EditText
    private lateinit var cookiePanel: View
    private lateinit var status: TextView
    private lateinit var save: Button
    private lateinit var logout: Button
    private lateinit var modeWeb: Button
    private lateinit var modeManual: Button

    private var mode = Mode.WEB
    private var capturedCookie: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)

        session = SessionStore(this)
        web = findViewById(R.id.web)
        cookieField = findViewById(R.id.cookie)
        cookiePanel = findViewById(R.id.cookiePanel)
        status = findViewById(R.id.status)
        save = findViewById(R.id.save)
        logout = findViewById(R.id.logout)
        modeWeb = findViewById(R.id.modeWeb)
        modeManual = findViewById(R.id.modeManual)

        setUpWeb()
        modeWeb.setOnClickListener { switchMode(Mode.WEB) }
        modeManual.setOnClickListener { switchMode(Mode.MANUAL) }
        save.setOnClickListener { confirm() }
        logout.setOnClickListener { forget() }

        askNotifications()
        switchMode(Mode.WEB)
        showCurrentState()
    }

    private fun setUpWeb() {
        @Suppress("SetJavaScriptEnabled")
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, false)

        web.webViewClient = object : WebViewClient() {
            // HttpOnly-куки не видны через getCookie, зато видны в заголовках запросов.
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                request.requestHeaders?.get("Cookie")
                    ?.takeIf { it.contains("=") }
                    ?.let { capturedCookie = it }
                return null
            }
        }
    }

    private fun switchMode(next: Mode) {
        mode = next
        val isWeb = next == Mode.WEB
        web.visibility = if (isWeb) View.VISIBLE else View.GONE
        cookiePanel.visibility = if (isWeb) View.GONE else View.VISIBLE
        if (isWeb && web.url == null) web.loadUrl(APP_URL)
        status.text = getString(if (isWeb) R.string.setup_state_web else R.string.setup_state_manual)
    }

    private fun showCurrentState() {
        logout.visibility = if (session.hasCookie) View.VISIBLE else View.GONE
        if (session.hasCookie) {
            status.text = getString(R.string.setup_ok) + " · " + getString(R.string.setup_cookie_stored)
        }
    }

    private fun confirm() {
        val raw = if (mode == Mode.WEB) {
            capturedCookie ?: CookieManager.getInstance().getCookie(APP_URL)
        } else {
            cookieField.text?.toString()
        }
        val cookie = CookieInput.normalize(raw)
        if (cookie == null) {
            status.text = getString(
                if (mode == Mode.WEB) R.string.setup_web_no_cookie else R.string.setup_needs_cookie
            )
            return
        }

        status.text = getString(R.string.setup_checking)
        save.isEnabled = false

        Thread {
            val result = verifyCookie(cookie)
            runOnUiThread {
                save.isEnabled = true
                result.fold(
                    onSuccess = {
                        session.cookie = cookie
                        status.text = getString(R.string.setup_ok)
                        RefreshScheduler.requestImmediate(this)
                        WidgetRenderer.renderAll(this)
                        finish()
                    },
                    onFailure = { error ->
                        status.text = getString(
                            R.string.setup_fail,
                            error.message ?: error::class.java.simpleName,
                        )
                    },
                )
            }
        }.start()
    }

    private fun forget() {
        session.clear()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        capturedCookie = null
        logout.visibility = View.GONE
        status.text = getString(R.string.setup_cookie_cleared)
        switchMode(Mode.WEB)
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
    }

    override fun onResume() {
        super.onResume()
        showCurrentState()
    }

    companion object {
        const val APP_URL = "https://my.centraluniversity.ru"
    }
}
