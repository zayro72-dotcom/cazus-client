package app.lite

import org.json.JSONArray
import org.json.JSONObject

object Cfg {
    private val logLevels = setOf("trace", "debug", "info", "warn", "error", "fatal", "panic")
    private val strategies = setOf("ipv4_only", "prefer_ipv4", "prefer_ipv6", "ipv6_only")

    private fun cleanDomains(source: List<String>): List<String> =
        source.asSequence()
            .map { it.trim().lowercase().removePrefix("*.").removePrefix(".") }
            .filter { it.isNotEmpty() && it.length <= 253 }
            .distinct()
            .take(500)
            .toList()

    fun build(
        out: JSONObject,
        ruDirect: Boolean,
        dnsMode: Int = 0,
        mtu: Int = 1400,
        stack: String = "gvisor",
        logLevel: String = "warn",
        dnsStrategy: String = "ipv4_only",
        blockIpv6: Boolean = false,
        autoDetect: Boolean = true,
        localDirect: Boolean = true,
        directDomains: List<String> = emptyList(),
        proxyDomains: List<String> = emptyList(),
        sniff: Boolean = false,
    ): String {
        out.put("tag", "proxy")
        val rules = JSONArray()
        if (sniff) rules.put(JSONObject().put("action", "sniff"))
        rules.put(JSONObject().put("protocol", "dns").put("action", "hijack-dns"))
        if (localDirect) {
            rules.put(JSONObject().put("ip_is_private", true).put("action", "route").put("outbound", "direct"))
        }
        val cleanDirect = cleanDomains(directDomains)
        if (cleanDirect.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("domain_suffix", JSONArray(cleanDirect))
                    .put("action", "route")
                    .put("outbound", "direct"),
            )
        }
        val cleanProxy = cleanDomains(proxyDomains)
        if (cleanProxy.isNotEmpty()) {
            rules.put(
                JSONObject()
                    .put("domain_suffix", JSONArray(cleanProxy))
                    .put("action", "route")
                    .put("outbound", "proxy"),
            )
        }
        if (ruDirect) {
            rules.put(
                JSONObject()
                    .put("domain_suffix", JSONArray(listOf("ru", "su", "xn--p1ai")))
                    .put("action", "route")
                    .put("outbound", "direct"),
            )
        }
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
        val strategy = when {
            blockIpv6 -> "ipv4_only"
            dnsStrategy in strategies -> dnsStrategy
            else -> "ipv4_only"
        }
        val dns = JSONObject()
            .put("servers", servers)
            .put("final", dnsFinal)
            .put("strategy", strategy)

        val address = JSONArray().put("172.19.0.1/30")
        if (!blockIpv6) address.put("fdfe:dcba:9876::1/126")
        val tun = JSONObject()
            .put("type", "tun")
            .put("address", address)
            .put("auto_route", true)
            .put("stack", if (stack == "system") "system" else "gvisor")
            .put("mtu", mtu.coerceIn(576, 9000))

        val route = JSONObject()
            .put("rules", rules)
            .put("final", "proxy")
            .put("auto_detect_interface", autoDetect)
            .put("default_domain_resolver", "local")

        val cfg = JSONObject()
            .put("log", JSONObject().put("level", if (logLevel in logLevels) logLevel else "warn"))
            .put("dns", dns)
            .put("inbounds", JSONArray().put(tun))
            .put("outbounds", JSONArray().put(out).put(JSONObject().put("type", "direct").put("tag", "direct")))
            .put("route", route)
        return cfg.toString()
    }
}
