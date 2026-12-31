package ru.munchkin.tv

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class TvScreenActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorOverlay: LinearLayout
    private lateinit var tvErrorText: TextView

    private var currentUrl: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_tv_screen)
        enableImmersiveTvMode()

        currentUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        if (currentUrl.isBlank()) {
            finish()
            return
        }

        webView = findViewById(R.id.tvWebView)
        progressBar = findViewById(R.id.tvWebProgress)
        errorOverlay = findViewById(R.id.tvErrorOverlay)
        tvErrorText = findViewById(R.id.tvErrorText)

        findViewById<Button>(R.id.btnTvErrRetry).setOnClickListener {
            hideError()
            webView.loadUrl(currentUrl)
        }
        findViewById<Button>(R.id.btnTvErrBack).setOnClickListener { finish() }

        configureWebView()
        setupRemoteNavigation()
        webView.loadUrl(currentUrl)
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveTvMode()
    }

    private fun enableImmersiveTvMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.setBackgroundColor(getColor(R.color.bg_felt))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            // Auto-start Tavern background music immediately on TV without requiring remote click!
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = "$userAgentString MunchkinTvApp/1.0"
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                hideError()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                // Start Tavern background music smoothly as soon as Big Screen finishes loading
                view?.evaluateJavascript(
                    "(function(){ if (window.__munchkinBgm && window.__munchkinBgm.enabled) window.__munchkinBgm.unlockFromGesture(); })()",
                    null,
                )
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    val reason = error?.description?.toString().orEmpty()
                    showError("Не удалось открыть Большой экран:\n$currentUrl\n\n$reason")
                }
            }
        }
    }

    private fun setupRemoteNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (errorOverlay.visibility == View.VISIBLE) {
                        finish()
                        return
                    }
                    webView.evaluateJavascript(
                        "(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 'closed';}return 'none';})()",
                    ) { res ->
                        if (res != "\"closed\"") {
                            showTvRemoteMenu()
                        }
                    }
                }
            },
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showTvRemoteMenu()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showTvRemoteMenu() {
        val items = arrayOf(
            "📱  Показать / скрыть QR входа",
            "🎵  Музыка таверны (вкл / выкл)",
            "🔊  Звуковые эффекты (вкл / выкл)",
            "🔄  Обновить Большой экран",
            "🚪  Выбрать другую комнату",
        )
        AlertDialog.Builder(this)
            .setTitle("Манчкин ТВ — Меню пульта")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> webView.evaluateJavascript(
                        "(function(){var d=document.querySelector('dialog[open]');if(d){d.close();}else{document.querySelector('[data-act=\"show-qr-modal\"]')?.click();}})()",
                        null,
                    )
                    1 -> webView.evaluateJavascript(
                        "document.querySelector('[data-act=\"toggle-music\"]')?.click();",
                        null,
                    )
                    2 -> webView.evaluateJavascript(
                        "document.querySelector('[data-act=\"toggle-sound\"]')?.click();",
                        null,
                    )
                    3 -> {
                        hideError()
                        webView.reload()
                    }
                    4 -> finish()
                }
            }
            .setNegativeButton("Вернуться к столу", null)
            .show()
    }

    private fun showError(details: String) {
        tvErrorText.text = details
        errorOverlay.visibility = View.VISIBLE
        progressBar.visibility = View.GONE
        findViewById<Button>(R.id.btnTvErrRetry).requestFocus()
    }

    private fun hideError() {
        errorOverlay.visibility = View.GONE
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_BASE_URL = "extra_base_url"
        const val EXTRA_ROOM_CODE = "extra_room_code"
    }
}
