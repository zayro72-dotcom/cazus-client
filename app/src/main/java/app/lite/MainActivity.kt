package app.lite
import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.*
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

class MainActivity : Activity() {
    private var servers = listOf<JSONObject>()
    private var pendingCfg: String? = null
    private lateinit var spin: Spinner; private lateinit var dnsSpin: Spinner; private lateinit var status: TextView
    private lateinit var url: EditText; private lateinit var logView: TextView; private lateinit var diagView: TextView
    private val sp by lazy { getSharedPreferences("s", 0) }
    private val dnsNames = listOf("Cloudflare 1.1.1.1 (через VPN)", "Google 8.8.8.8 (через VPN)", "Системный (напрямую)")
    @Volatile private var testResult = "нажми «Проверить связь»"

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 40) }
        url = EditText(this).apply { hint = "Ссылка подписки или vless://..."; setText(sp.getString("url", "")) }
        val upd = Button(this).apply { text = "Обновить"; setOnClickListener { load() } }
        spin = Spinner(this)
        dnsSpin = Spinner(this)
        dnsSpin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, dnsNames)
        dnsSpin.setSelection(sp.getInt("dns", 0).coerceIn(0, 2))
        val ru = CheckBox(this).apply { text = "РФ-домены напрямую"; isChecked = true }
        val go = Button(this).apply { text = "Вкл / Выкл"; setOnClickListener { toggle(ru.isChecked) } }
        status = TextView(this).apply { textSize = 18f }
        diagView = TextView(this).apply { textSize = 12f; setTextIsSelectable(true) }
        val checkBtn = Button(this).apply { text = "Проверить связь"; setOnClickListener { runDiagnostics() } }
        logView = TextView(this).apply {
            textSize = 10f
            setTextIsSelectable(true)
            visibility = View.GONE
        }
        val logScroll = ScrollView(this).apply {
            addView(logView)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 450)
            visibility = View.GONE
        }
        val logBtn = Button(this).apply {
            text = "Лог"
            setOnClickListener {
                if (logScroll.visibility == View.GONE) {
                    logView.text = Main.logsText().ifEmpty { "Лог пуст — включи VPN и подожди пару секунд" }
                    logScroll.visibility = View.VISIBLE
                } else {
                    logScroll.visibility = View.GONE
                }
            }
        }
        listOf(url, upd, spin, dnsSpin, ru, go, status, diagView, checkBtn, logBtn, logScroll).forEach { l.addView(it) }
        setContentView(ScrollView(this).apply { addView(l) })
        if (servers.isEmpty() && url.text.isNotEmpty()) load()
        Handler(Looper.getMainLooper()).post(object : Runnable {
            override fun run() {
                status.text = "VPN: ${Main.state}"
                updateDiag()
                if (logScroll.visibility == View.VISIBLE) logView.text = Main.logsText()
                status.postDelayed(this, 1000)
            }
        })
    }

    private fun updateDiag() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val vpnNet = cm.allNetworks.firstOrNull {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
        val iface = vpnNet?.let { cm.getLinkProperties(it)?.interfaceName } ?: ""
        val sb = StringBuilder()
        sb.append("Приложение: ${Main.state}\n")
        sb.append("TUN: ${if (Main.tunOpen) "открыт" else "закрыт"}\n")
        sb.append("VPN Android: ${if (vpnNet != null) "да" else "нет"}${if (iface.isNotEmpty()) " ($iface)" else ""}\n")
        sb.append("Сервер: ${Main.activeServer.ifEmpty { "не выбран" }}\n")
        sb.append("DNS: ${Main.dnsLabel.ifEmpty { dnsNames[dnsSpin.selectedItemPosition.coerceIn(0, 2)] }}\n")
        sb.append("Проверка:\n${testResult}")
        diagView.text = sb.toString()
    }

    private fun runDiagnostics() {
        testResult = "проверяю…"
        updateDiag()
        Thread {
            val sb = StringBuilder()
            try {
                val t0 = SystemClock.elapsedRealtime()
                val addrs = InetAddress.getAllByName("example.com")
                val ms = SystemClock.elapsedRealtime() - t0
                sb.append("DNS example.com: OK за ${ms}мс (${addrs.joinToString { it.hostAddress ?: "?" }})\n")
            } catch (e: Throwable) {
                sb.append("DNS example.com: ОШИБКА ${e.javaClass.simpleName}: ${e.message}\n")
            }
            fun testUrl(url: String, label: String) {
                try {
                    val t0 = SystemClock.elapsedRealtime()
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 10000
                    c.readTimeout = 10000
                    c.instanceFollowRedirects = true
                    val code = c.responseCode
                    val ms = SystemClock.elapsedRealtime() - t0
                    val stream = if (code in 200..299) c.inputStream else c.errorStream
                    val body = stream?.bufferedReader()?.use { it.readText() }?.replace("\n", " ")?.take(100) ?: ""
                    c.disconnect()
                    sb.append("$label: HTTP $code за ${ms}мс ${body}\n")
                } catch (e: Throwable) {
                    sb.append("$label: ОШИБКА ${e.javaClass.simpleName}: ${e.message}\n")
                }
            }
            testUrl("https://ifconfig.me/ip", "HTTPS ifconfig.me")
            testUrl("https://api.ipify.org", "HTTPS ipify.org")
            testUrl("https://2ip.ru/", "HTTPS 2ip.ru")
            testResult = sb.toString().trim()
            runOnUiThread { updateDiag() }
        }.start()
    }

    private fun load() {
        val s = url.text.toString().trim(); sp.edit().putString("url", s).apply()
        Thread {
            val r = runCatching {
                if (s.startsWith("http")) Parser.subscription(URL(s).readText()) else Parser.subscription(s)
            }
            runOnUiThread {
                servers = r.getOrDefault(emptyList<JSONObject>())
                spin.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, servers.map { it.optString("tag") })
                status.text = if (r.isSuccess) "Серверов: ${servers.size}" else "Ошибка: ${r.exceptionOrNull()?.message}"
            }
        }.start()
    }

    private fun toggle(ru: Boolean) {
        if (Main.state == "on" || Main.state == "connecting") {
            startService(Intent(this, VpnSvc::class.java).setAction("stop"))
            return
        }
        val srv = servers.getOrNull(spin.selectedItemPosition) ?: return
        val dnsMode = dnsSpin.selectedItemPosition
        sp.edit().putInt("dns", dnsMode).apply()
        Main.activeServer = "${srv.optString("tag")} (${srv.optString("server")}:${srv.optString("server_port")})"
        Main.dnsLabel = dnsNames[dnsMode.coerceIn(0, 2)]
        val cfg = Cfg.build(JSONObject(srv.toString()), ru, dnsMode)
        val perm = VpnService.prepare(this)
        if (perm != null) {
            pendingCfg = cfg
            startActivityForResult(perm, 1)
            return
        }
        startVpn(cfg)
    }

    private fun startVpn(cfg: String) {
        Main.clearLogs()
        testResult = "нажми «Проверить связь»"
        Main.state = "connecting"
        val i = Intent(this, VpnSvc::class.java).putExtra("cfg", cfg)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1) {
            val cfg = pendingCfg
            pendingCfg = null
            if (resultCode == RESULT_OK && cfg != null) {
                startVpn(cfg)
            } else if (resultCode != RESULT_OK) {
                Toast.makeText(this, "Доступ к VPN не выдан", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
