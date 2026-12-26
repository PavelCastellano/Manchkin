package ru.munchkin.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class GameActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorOverlay: LinearLayout
    private lateinit var tvErrorDetails: TextView

    private var currentUrl: String = ""
    private var serverBaseUrl: String = ""

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim() ?: return@registerForActivityResult
        val parsed = UrlHelper.parseTarget(raw) ?: return@registerForActivityResult
        currentUrl = parsed.mobileUrl
        serverBaseUrl = parsed.baseUrl
        saveServerBase(parsed.baseUrl)
        hideError()
        webView.loadUrl(currentUrl)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_game)
        applySystemBarInsets()

        currentUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        serverBaseUrl = intent.getStringExtra(EXTRA_BASE_URL)
            ?: UrlHelper.extractBaseUrl(currentUrl).orEmpty()

        if (currentUrl.isBlank()) {
            finish()
            return
        }

        webView = findViewById(R.id.gameWebView)
        progressBar = findViewById(R.id.webProgress)
        errorOverlay = findViewById(R.id.errorOverlay)
        tvErrorDetails = findViewById(R.id.tvErrorDetails)

        findViewById<Button>(R.id.btnErrorRetry).setOnClickListener {
            hideError()
            webView.loadUrl(currentUrl)
        }
        findViewById<Button>(R.id.btnErrorScan).setOnClickListener { launchQrScanner() }
        findViewById<Button>(R.id.btnErrorChangeServer).setOnClickListener { finish() }

        configureWebView()
        setupBackNavigation()
        webView.loadUrl(currentUrl)
    }

    private fun applySystemBarInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        val root = findViewById<View>(R.id.rootContainer)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                    or WindowInsetsCompat.Type.displayCutout()
                    or WindowInsetsCompat.Type.ime(),
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(root)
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
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            setSupportZoom(false)
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = "$userAgentString MunchkinAndroidApp/1.0"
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

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val targetUrl = request?.url?.toString() ?: return false
                if (serverBaseUrl.isNotBlank() && UrlHelper.isSameOrigin(targetUrl, serverBaseUrl)) {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    val reason = error?.description?.toString().orEmpty()
                    showError("Не удалось подключиться к:\n$currentUrl\n\n$reason")
                }
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (errorOverlay.visibility == View.VISIBLE) {
                        finish()
                        return
                    }
                    // First close any open card/tool dialog inside the game UI; otherwise open native menu
                    webView.evaluateJavascript(
                        "(function(){var d=document.querySelector('dialog[open]');if(d){d.close();return 'closed';}return 'none';})()",
                    ) { result ->
                        if (result != "\"closed\"") {
                            showControllerMenu()
                        }
                    }
                }
            },
        )
    }

    private fun showControllerMenu() {
        val items = arrayOf(
            "📷  Сканировать QR другой комнаты",
            "🔄  Обновить экран игры",
            "🌐  Сменить сервер",
        )
        AlertDialog.Builder(this)
            .setTitle("Пульт Манчкин")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> launchQrScanner()
                    1 -> {
                        hideError()
                        webView.reload()
                    }
                    2 -> finish()
                }
            }
            .setNegativeButton("Вернуться в игру", null)
            .show()
    }

    private fun launchQrScanner() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(getString(R.string.scan_prompt))
            setBeepEnabled(false)
            setOrientationLocked(true)
            setCaptureActivity(PortraitCaptureActivity::class.java)
        }
        qrLauncher.launch(options)
    }

    private fun showError(details: String) {
        tvErrorDetails.text = details
        errorOverlay.visibility = View.VISIBLE
        progressBar.visibility = View.GONE
    }

    private fun hideError() {
        errorOverlay.visibility = View.GONE
    }

    private fun saveServerBase(baseUrl: String) {
        val prefs = getSharedPreferences(ConnectActivity.PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(ConnectActivity.KEY_RECENT_SERVERS, "") ?: ""
        val existing = raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val updated = (listOf(baseUrl) + existing).distinct().take(5)
        prefs.edit()
            .putString(ConnectActivity.KEY_LAST_SERVER, baseUrl)
            .putString(ConnectActivity.KEY_RECENT_SERVERS, updated.joinToString("\n"))
            .apply()
    }

    override fun onDestroy() {
        webView.stopLoading()
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_BASE_URL = "extra_base_url"
    }
}
