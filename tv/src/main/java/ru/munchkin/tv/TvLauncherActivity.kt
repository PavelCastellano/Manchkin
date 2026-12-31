package ru.munchkin.tv

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class TvLauncherActivity : AppCompatActivity() {

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var tvServerStatus: TextView
    private lateinit var tvEmptyRooms: TextView
    private lateinit var roomsList: LinearLayout
    private lateinit var etTvServer: EditText
    private lateinit var etTvRoomCode: EditText
    private lateinit var tvScanLog: TextView
    private lateinit var btnTvRefresh: Button
    private lateinit var btnTvScanLan: Button

    private var lastRenderedRoomsSig: String = ""
    private var pollingActive = false
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!pollingActive) return
            fetchRooms(silent = true)
            mainHandler.postDelayed(this, 4000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_tv_launcher)
        enableImmersiveTvMode()

        tvServerStatus = findViewById(R.id.tvServerStatus)
        tvEmptyRooms = findViewById(R.id.tvEmptyRooms)
        roomsList = findViewById(R.id.roomsList)
        etTvServer = findViewById(R.id.etTvServer)
        etTvRoomCode = findViewById(R.id.etTvRoomCode)
        tvScanLog = findViewById(R.id.tvScanLog)
        btnTvRefresh = findViewById(R.id.btnTvRefresh)
        btnTvScanLan = findViewById(R.id.btnTvScanLan)

        val savedServer = getSavedServer()
        etTvServer.setText(savedServer)

        btnTvRefresh.setOnClickListener { fetchRooms(silent = false) }
        btnTvScanLan.setOnClickListener { scanLanForServer() }
        findViewById<Button>(R.id.btnTvOpenManual).setOnClickListener { openManualRoom() }

        etTvRoomCode.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                openManualRoom()
                true
            } else {
                false
            }
        }

        btnTvRefresh.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveTvMode()
        pollingActive = true
        fetchRooms(silent = false)
        mainHandler.removeCallbacks(pollRunnable)
        mainHandler.postDelayed(pollRunnable, 4000L)
    }

    override fun onPause() {
        super.onPause()
        pollingActive = false
        mainHandler.removeCallbacks(pollRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdownNow()
    }

    private fun enableImmersiveTvMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun fetchRooms(silent: Boolean) {
        val base = TvDiscoveryHelper.normalizeBaseUrl(etTvServer.text.toString())
        if (base == null) {
            tvServerStatus.text = "⚠ Неверный адрес"
            tvServerStatus.setTextColor(getColor(R.color.danger_text))
            return
        }
        if (!silent) {
            tvServerStatus.text = "Подключение к $base…"
            tvServerStatus.setTextColor(getColor(R.color.gold))
        }
        ioExecutor.execute {
            val json = httpGet("$base/api/info", timeoutMs = 2500)
            runOnUiThread {
                if (json == null) {
                    tvServerStatus.text = "⚠ Нет связи с $base"
                    tvServerStatus.setTextColor(getColor(R.color.danger_text))
                    if (!silent) {
                        tvScanLog.text = "Нажмите «🔍 Найти ПК в Wi-Fi», если IP компьютера изменился."
                    }
                    return@runOnUiThread
                }
                saveServer(base)
                val rooms = TvDiscoveryHelper.parseActiveRooms(json)
                tvServerStatus.text = "● Сервер онлайн: $base"
                tvServerStatus.setTextColor(getColor(R.color.emerald_text))
                renderRooms(base, rooms)
            }
        }
    }

    private fun renderRooms(baseUrl: String, rooms: List<ActiveRoomInfo>) {
        val sig = "$baseUrl|" + rooms.joinToString(",") { "${it.code}:${it.players}:${it.phase}" }
        if (sig == lastRenderedRoomsSig) return
        lastRenderedRoomsSig = sig

        roomsList.removeAllViews()
        if (rooms.isEmpty()) {
            tvEmptyRooms.visibility = View.VISIBLE
            return
        }
        tvEmptyRooms.visibility = View.GONE
        val density = resources.displayMetrics.density
        var firstCard: View? = null

        rooms.forEach { room ->
            val card = Button(this).apply {
                text = "⚔  Комната ${room.code}   •   ${room.players}/${room.maxPlayers} игр.   •   ${TvDiscoveryHelper.phaseLabelRu(room.phase)}"
                isAllCaps = false
                isFocusable = true
                isFocusableInTouchMode = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(
                    (18 * density).toInt(),
                    (14 * density).toInt(),
                    (18 * density).toInt(),
                    (14 * density).toInt(),
                )
                setTextColor(getColor(R.color.gold_bright))
                textSize = 16f
                setBackgroundResource(R.drawable.bg_tv_card_selector)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
                lp.bottomMargin = (10 * density).toInt()
                layoutParams = lp
                setOnClickListener { openRoomScreen(baseUrl, room.code) }
            }
            if (firstCard == null) firstCard = card
            roomsList.addView(card)
        }
        firstCard?.requestFocus()
    }

    private fun openManualRoom() {
        val base = TvDiscoveryHelper.normalizeBaseUrl(etTvServer.text.toString())
        val code = etTvRoomCode.text.toString().trim()
        if (base == null) {
            tvScanLog.text = "Введите корректный IP сервера (например 192.168.0.110:8000)."
            return
        }
        if (code.isEmpty()) {
            fetchRooms(silent = false)
            return
        }
        saveServer(base)
        openRoomScreen(base, code)
    }

    private fun openRoomScreen(baseUrl: String, roomCode: String) {
        val url = TvDiscoveryHelper.buildBigScreenUrl(baseUrl, roomCode) ?: return
        val intent = Intent(this, TvScreenActivity::class.java).apply {
            putExtra(TvScreenActivity.EXTRA_URL, url)
            putExtra(TvScreenActivity.EXTRA_BASE_URL, baseUrl)
            putExtra(TvScreenActivity.EXTRA_ROOM_CODE, roomCode)
        }
        startActivity(intent)
    }

    private fun scanLanForServer() {
        btnTvScanLan.isEnabled = false
        tvScanLog.text = "Сканирую локальную Wi-Fi сеть (порт 8000)…"
        ioExecutor.execute {
            val prefix = detectLocalSubnetPrefix() ?: "192.168.0."
            val found = AtomicReference<String?>(null)
            val pool = Executors.newFixedThreadPool(32)
            val tasks = (1..254).map { hostOctet ->
                pool.submit {
                    if (found.get() != null) return@submit
                    val candidate = "http://$prefix$hostOctet:${TvDiscoveryHelper.DEFAULT_PORT}"
                    val body = httpGet("$candidate/api/info", timeoutMs = 280)
                    if (body != null && body.contains("\"expansions\"")) {
                        found.compareAndSet(null, candidate)
                    }
                }
            }
            tasks.forEach { runCatching { it.get() } }
            pool.shutdownNow()

            val hit = found.get()
            runOnUiThread {
                btnTvScanLan.isEnabled = true
                if (hit != null) {
                    etTvServer.setText(hit)
                    saveServer(hit)
                    tvScanLog.text = "✓ Найден игровой сервер: $hit"
                    fetchRooms(silent = false)
                } else {
                    tvScanLog.text = "Сервер в сети ${prefix}x:8000 не найден. Проверьте, запущен ли start_game.bat на ПК."
                }
            }
        }
    }

    private fun detectLocalSubnetPrefix(): String? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return TvDiscoveryHelper.subnetPrefix(ip)
                        }
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
            }
            val code = conn.responseCode
            val text = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
            conn.disconnect()
            text
        } catch (_: Exception) {
            null
        }
    }

    private fun prefs() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getSavedServer(): String =
        prefs().getString(KEY_SERVER, TvDiscoveryHelper.DEFAULT_SERVER_URL) ?: TvDiscoveryHelper.DEFAULT_SERVER_URL

    private fun saveServer(baseUrl: String) {
        prefs().edit().putString(KEY_SERVER, baseUrl).apply()
    }

    companion object {
        const val PREFS_NAME = "munchkin_tv_prefs"
        const val KEY_SERVER = "tv_server_url"
    }
}
