package app.lite
import org.json.*

object Cfg {
    fun build(out: JSONObject, ruDirect: Boolean, dnsMode: Int = 0, mtu: Int = 1400, stack: String = "gvisor"): String {
        out.put("tag", "proxy")
        val rules = JSONArray()
            .put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
            .put(JSONObject().put("ip_is_private", true).put("action", "route").put("outbound", "direct"))
        if (ruDirect) rules.put(JSONObject().put("domain_suffix", JSONArray(listOf("ru", "su", "xn--p1ai"))).put("action", "route").put("outbound", "direct"))
        val servers = JSONArray()
        val dnsFinal: String
        if (dnsMode == 2) {
            servers.put(JSONObject().put("type", "local").put("tag", "local"))
            dnsFinal = "local"
        } else {
            val dnsIp = if (dnsMode == 1) "8.8.8.8" else "1.1.1.1"
            servers.put(JSONObject().put("type", "https").put("tag", "remote").put("server", dnsIp).put("detour", "proxy"))
            servers.put(JSONObject().put("type", "local").put("tag", "local"))
            dnsFinal = "remote"
        }
        val dns = JSONObject()
            .put("servers", servers)
            .put("final", dnsFinal)
            .put("strategy", "ipv4_only")
        val tun = JSONObject()
            .put("type", "tun")
            .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
            .put("auto_route", true)
            .put("stack", if (stack == "system") "system" else "gvisor")
            .put("mtu", mtu.coerceIn(576, 9000))
        val route = JSONObject()
            .put("rules", rules)
            .put("final", "proxy")
            .put("auto_detect_interface", true)
            .put("default_domain_resolver", "local")
        val j = JSONObject()
            .put("log", JSONObject().put("level", "warn"))
            .put("dns", dns)
            .put("inbounds", JSONArray().put(tun))
            .put("outbounds", JSONArray().put(out).put(JSONObject().put("type", "direct").put("tag", "direct")))
            .put("route", route)
        return j.toString()
    }

    // Конфиг без TUN: все ключи как отдельные outbounds + локальный Clash API для параллельного пинга.
    fun buildPing(outbounds: List<JSONObject>, port: Int): String {
        val outs = JSONArray()
        for (o in outbounds) outs.put(o)
        outs.put(JSONObject().put("type", "direct").put("tag", "direct"))
        val dns = JSONObject()
            .put("servers", JSONArray().put(JSONObject().put("type", "local").put("tag", "local")))
            .put("final", "local")
            .put("strategy", "ipv4_only")
        val route = JSONObject()
            .put("final", "direct")
            .put("auto_detect_interface", true)
            .put("default_domain_resolver", "local")
        val experimental = JSONObject()
            .put("clash_api", JSONObject().put("external_controller", "127.0.0.1:$port"))
        return JSONObject()
            .put("log", JSONObject().put("level", "warn"))
            .put("dns", dns)
            .put("outbounds", outs)
            .put("route", route)
            .put("experimental", experimental)
            .toString()
    }
}
