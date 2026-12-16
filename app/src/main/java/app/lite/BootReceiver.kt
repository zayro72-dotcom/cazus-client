package app.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.VpnService
import android.os.Build
import org.json.JSONArray

// Автозапуск VPN после перезагрузки телефона (если включено в настройках).
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val sp = context.getSharedPreferences("lite", Context.MODE_PRIVATE)
        if (!sp.getBoolean("autostart", false)) return
        val keyId = sp.getString("selected", "").orEmpty()
        if (keyId.isEmpty()) return
        // Без ранее выданного разрешения на VPN запускать нечего.
        if (runCatching { VpnService.prepare(context) }.getOrNull() != null) return
        val raw = Store(context).load() ?: return
        val cfg = runCatching { findCfg(raw, keyId, sp) }.getOrNull() ?: return
        val service = Intent(context, VpnSvc::class.java).putExtra("cfg", cfg)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service) else context.startService(service)
        }
    }

    private fun findCfg(raw: String, keyId: String, sp: SharedPreferences): String? {
        val arr = JSONArray(raw)
        for (i in 0 until arr.length()) {
            val keys = arr.getJSONObject(i).optJSONArray("keys") ?: continue
            for (j in 0 until keys.length()) {
                val key = keys.getJSONObject(j)
                if (key.optString("id") != keyId) continue
                val parsed = Parser.link(key.optString("link")) ?: return null
                return Cfg.build(
                    parsed,
                    ruDirect = sp.getBoolean("ru", true),
                    dnsMode = sp.getInt("dns", 0),
                    mtu = sp.getInt("mtu", 1400),
                    stack = sp.getString("stack", "gvisor") ?: "gvisor",
                    logLevel = sp.getString("log", "warn") ?: "warn",
                    dnsStrategy = sp.getString("dnsStrategy", "ipv4_only") ?: "ipv4_only",
                    blockIpv6 = sp.getBoolean("blockIpv6", false),
                    autoDetect = sp.getBoolean("autoDetect", true),
                    localDirect = sp.getBoolean("localDirect", true),
                    directDomains = (sp.getStringSet("routeDirect", emptySet()) ?: emptySet()).toList(),
                    proxyDomains = (sp.getStringSet("routeProxy", emptySet()) ?: emptySet()).toList(),
                    sniff = sp.getBoolean("sniff", false),
                )
            }
        }
        return null
    }
}
