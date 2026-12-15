package app.lite
import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.*
import android.widget.*
import org.json.JSONObject
import java.net.URL

class MainActivity : Activity() {
    private var servers = listOf<JSONObject>()
    private var pendingCfg: String? = null
    private lateinit var spin: Spinner; private lateinit var dnsSpin: Spinner; private lateinit var status: TextView; private lateinit var url: EditText
    private val sp by lazy { getSharedPreferences("s", 0) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 80, 40, 40) }
        url = EditText(this).apply { hint = "Ссылка подписки или vless://..."; setText(sp.getString("url", "")) }
        val upd = Button(this).apply { text = "Обновить"; setOnClickListener { load() } }
        spin = Spinner(this)
        dnsSpin = Spinner(this)
        dnsSpin.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("DNS через VPN: Cloudflare 1.1.1.1", "DNS через VPN: Google 8.8.8.8", "Системный DNS (напрямую)"),
        )
        dnsSpin.setSelection(sp.getInt("dns", 0).coerceIn(0, 2))
        val ru = CheckBox(this).apply { text = "РФ-домены напрямую"; isChecked = true }
        val go = Button(this).apply { text = "Вкл / Выкл"; setOnClickListener { toggle(ru.isChecked) } }
        status = TextView(this)
        listOf(url, upd, spin, dnsSpin, ru, go, status).forEach { l.addView(it) }
        setContentView(l)
        if (servers.isEmpty() && url.text.isNotEmpty()) load()
        Handler(Looper.getMainLooper()).post(object : Runnable { override fun run() { status.text = Main.state; status.postDelayed(this, 1000) } })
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
