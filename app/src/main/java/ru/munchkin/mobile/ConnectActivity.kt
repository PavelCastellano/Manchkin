package ru.munchkin.mobile

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class ConnectActivity : AppCompatActivity() {

    private val ioExecutor = Executors.newSingleThreadExecutor()

    private lateinit var etServerUrl: EditText
    private lateinit var etRoomCode: EditText
    private lateinit var tvStatus: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnQuickLast: Button
    private lateinit var recentContainer: LinearLayout
    private lateinit var recentList: LinearLayout

    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents?.trim() ?: return@registerForActivityResult
        val parsed = UrlHelper.parseTarget(raw)
        if (parsed == null) {
            showStatus(getString(R.string.err_invalid_qr), isError = true)
            return@registerForActivityResult
        }
        saveServerBase(parsed.baseUrl)
        openGame(parsed.mobileUrl, parsed.baseUrl)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_connect)
        applySystemBarInsets()

        etServerUrl = findViewById(R.id.etServerUrl)
        etRoomCode = findViewById(R.id.etRoomCode)
        tvStatus = findViewById(R.id.tvStatus)
        btnConnect = findViewById(R.id.btnConnect)
        btnQuickLast = findViewById(R.id.btnQuickLast)
        recentContainer = findViewById(R.id.recentContainer)
        recentList = findViewById(R.id.recentList)

        findViewById<Button>(R.id.btnScanQr).setOnClickListener { launchQrScanner() }
        btnConnect.setOnClickListener { connectFromInputs() }

        etRoomCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                connectFromInputs()
                true
            } else {
                false
            }
        }

        val lastServer = getLastServer()
        if (!lastServer.isNullOrBlank()) {
            etServerUrl.setText(lastServer)
        }
        refreshRecentUi()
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

    override fun onResume() {
        super.onResume()
        refreshRecentUi()
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdownNow()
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

    private fun connectFromInputs() {
        val rawServer = etServerUrl.text.toString()
        val roomCode = etRoomCode.text.toString()
        val parsed = UrlHelper.parseTarget(rawServer, roomCode)
        if (parsed == null) {
            showStatus(getString(R.string.err_invalid_url), isError = true)
            return
        }
        verifyAndOpen(parsed)
    }

    private fun verifyAndOpen(parsed: ParsedTarget) {
        btnConnect.isEnabled = false
        showStatus(getString(R.string.checking_server), isError = false)
        ioExecutor.execute {
            val reachable = checkServerReachable(parsed.baseUrl)
            runOnUiThread {
                btnConnect.isEnabled = true
                if (reachable) {
                    tvStatus.visibility = View.GONE
                    saveServerBase(parsed.baseUrl)
                    openGame(parsed.mobileUrl, parsed.baseUrl)
                } else {
                    showStatus(
                        "${getString(R.string.err_unreachable)}\n(${parsed.baseUrl})",
                        isError = true,
                    )
                }
            }
        }
    }

    private fun checkServerReachable(baseUrl: String): Boolean {
        return try {
            val conn = (URL("$baseUrl/api/info").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            conn.disconnect()
            code in 200..399
        } catch (_: Exception) {
            false
        }
    }

    private fun openGame(mobileUrl: String, baseUrl: String) {
        val intent = Intent(this, GameActivity::class.java).apply {
            putExtra(GameActivity.EXTRA_URL, mobileUrl)
            putExtra(GameActivity.EXTRA_BASE_URL, baseUrl)
        }
        startActivity(intent)
    }

    private fun showStatus(message: String, isError: Boolean) {
        tvStatus.text = message
        tvStatus.setTextColor(
            getColor(if (isError) R.color.danger_text else R.color.gold_bright),
        )
        tvStatus.visibility = View.VISIBLE
    }

    private fun refreshRecentUi() {
        val recent = getRecentServers()
        val last = recent.firstOrNull()
        if (last != null) {
            btnQuickLast.visibility = View.VISIBLE
            btnQuickLast.text = "⚡  $last"
            btnQuickLast.setOnClickListener {
                val parsed = UrlHelper.parseTarget(last, etRoomCode.text.toString())
                if (parsed != null) verifyAndOpen(parsed)
            }
        } else {
            btnQuickLast.visibility = View.GONE
        }

        if (recent.size > 1) {
            recentContainer.visibility = View.VISIBLE
            recentList.removeAllViews()
            val density = resources.displayMetrics.density
            recent.drop(1).forEach { serverUrl ->
                val itemBtn = Button(this).apply {
                    text = serverUrl
                    isAllCaps = false
                    setTextColor(getColor(R.color.text_secondary))
                    setBackgroundResource(R.drawable.bg_btn_secondary)
                    textSize = 13f
                    val lp = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        (42 * density).toInt(),
                    )
                    lp.topMargin = (6 * density).toInt()
                    layoutParams = lp
                    setOnClickListener {
                        etServerUrl.setText(serverUrl)
                        val parsed = UrlHelper.parseTarget(serverUrl, etRoomCode.text.toString())
                        if (parsed != null) verifyAndOpen(parsed)
                    }
                }
                recentList.addView(itemBtn)
            }
        } else {
            recentContainer.visibility = View.GONE
        }
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getLastServer(): String? = prefs().getString(KEY_LAST_SERVER, null)

    private fun getRecentServers(): List<String> {
        val raw = prefs().getString(KEY_RECENT_SERVERS, "") ?: ""
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun saveServerBase(baseUrl: String) {
        val updated = (listOf(baseUrl) + getRecentServers()).distinct().take(5)
        prefs().edit()
            .putString(KEY_LAST_SERVER, baseUrl)
            .putString(KEY_RECENT_SERVERS, updated.joinToString("\n"))
            .apply()
    }

    companion object {
        const val PREFS_NAME = "munchkin_mobile_prefs"
        const val KEY_LAST_SERVER = "last_server"
        const val KEY_RECENT_SERVERS = "recent_servers"
    }
}
