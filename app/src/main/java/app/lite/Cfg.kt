package app.lite
import org.json.*

object Cfg {
    fun build(out: JSONObject, ruDirect: Boolean): String {
        out.put("tag", "proxy")
        val rules = JSONArray()
            .put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
            .put(JSONObject().put("ip_is_private", true).put("action", "route").put("outbound", "direct"))
        if (ruDirect) rules.put(JSONObject().put("domain_suffix", JSONArray(listOf("ru", "su", "xn--p1ai"))).put("action", "route").put("outbound", "direct"))
        val servers = JSONArray()
            .put(JSONObject().put("type", "https").put("tag", "remote").put("server", "1.1.1.1").put("detour", "proxy"))
            .put(JSONObject().put("type", "local").put("tag", "local"))
        val dns = JSONObject()
            .put("servers", servers)
            .put("final", "remote")
            .put("strategy", "ipv4_only")
        val tun = JSONObject()
            .put("type", "tun")
            .put("address", JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126"))
            .put("auto_route", true)
            .put("stack", "mixed")
            .put("mtu", 1400)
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
}
