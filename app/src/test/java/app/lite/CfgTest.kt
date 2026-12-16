package app.lite

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CfgTest {
    private fun outbound(): JSONObject = JSONObject()
        .put("type", "vless")
        .put("server", "example.com")
        .put("server_port", 443)
        .put("uuid", "11111111-1111-1111-1111-111111111111")

    @Test
    fun mtuAndStackAreApplied() {
        val cfg = JSONObject(Cfg.build(outbound(), false, 0, 1500, "system"))
        val tun = cfg.getJSONArray("inbounds").getJSONObject(0)
        assertEquals("tun", tun.optString("type"))
        assertTrue(tun.optInt("mtu") == 1500)
        assertEquals("system", tun.optString("stack"))
        assertEquals("proxy", cfg.getJSONArray("outbounds").getJSONObject(0).optString("tag"))
    }

    @Test
    fun mtuIsLimited() {
        val cfg = JSONObject(Cfg.build(outbound(), false, 0, 100000, "gvisor"))
        val tun = cfg.getJSONArray("inbounds").getJSONObject(0)
        assertTrue(tun.optInt("mtu") == 9000)
        val small = JSONObject(Cfg.build(outbound(), false, 0, 10, "gvisor"))
        assertTrue(small.getJSONArray("inbounds").getJSONObject(0).optInt("mtu") == 576)
    }

    @Test
    fun dnsModes() {
        val system = JSONObject(Cfg.build(outbound(), false, 2, 1400, "gvisor"))
        assertEquals("local", system.getJSONObject("dns").optString("final"))
        val cloudflare = JSONObject(Cfg.build(outbound(), false, 0, 1400, "gvisor"))
        val servers = cloudflare.getJSONObject("dns").getJSONArray("servers")
        assertEquals("https", servers.getJSONObject(0).optString("type"))
        assertEquals("1.1.1.1", servers.getJSONObject(0).optString("server"))
    }

    @Test
    fun ruDirectRule() {
        val cfg = JSONObject(Cfg.build(outbound(), true, 0, 1400, "gvisor"))
        val rules = cfg.getJSONObject("route").getJSONArray("rules")
        var found = false
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            if (rule.has("domain_suffix")) {
                found = true
                assertEquals("direct", rule.optString("outbound"))
            }
        }
        assertTrue(found)
    }

    @Test
    fun advancedOptionsAreApplied() {
        val cfg = JSONObject(
            Cfg.build(
                outbound(),
                ruDirect = false,
                dnsMode = 0,
                mtu = 1400,
                stack = "gvisor",
                logLevel = "debug",
                dnsStrategy = "prefer_ipv4",
                blockIpv6 = false,
                autoDetect = false,
            ),
        )
        assertEquals("debug", cfg.getJSONObject("log").optString("level"))
        assertEquals("prefer_ipv4", cfg.getJSONObject("dns").optString("strategy"))
        assertFalse(cfg.getJSONObject("route").optBoolean("auto_detect_interface"))
        assertEquals(2, cfg.getJSONArray("inbounds").getJSONObject(0).getJSONArray("address").length())
    }

    @Test
    fun ipv6CanBeDisabled() {
        val cfg = JSONObject(
            Cfg.build(
                outbound(),
                ruDirect = false,
                dnsMode = 0,
                mtu = 1400,
                stack = "gvisor",
                logLevel = "warn",
                dnsStrategy = "prefer_ipv6",
                blockIpv6 = true,
                autoDetect = true,
            ),
        )
        val tun = cfg.getJSONArray("inbounds").getJSONObject(0)
        assertEquals(1, tun.getJSONArray("address").length())
        assertEquals("ipv4_only", cfg.getJSONObject("dns").optString("strategy"))
    }

    @Test
    fun wrongValuesFallBackToDefaults() {
        val cfg = JSONObject(
            Cfg.build(outbound(), false, 0, 1400, "gvisor", "болтовня", "чепуха", false, true),
        )
        assertEquals("warn", cfg.getJSONObject("log").optString("level"))
        assertEquals("ipv4_only", cfg.getJSONObject("dns").optString("strategy"))
    }

    @Test
    fun localNetworkRuleCanBeToggled() {
        val withLocal = JSONObject(Cfg.build(outbound(), true, 0, 1400, "gvisor"))
        val withoutLocal = JSONObject(
            Cfg.build(outbound(), false, 0, 1400, "gvisor", localDirect = false),
        )
        assertTrue(hasRule(withLocal, "ip_is_private"))
        assertFalse(hasRule(withoutLocal, "ip_is_private"))
        // РФ-правило не должно зависеть от локального.
        assertTrue(hasRule(withLocal, "domain_suffix"))
    }

    @Test
    fun domainRulesAreAdded() {
        val cfg = JSONObject(
            Cfg.build(
                outbound(),
                ruDirect = false,
                directDomains = listOf(" Example.COM ", "*.ok.ru", ""),
                proxyDomains = listOf("google.com"),
            ),
        )
        val rules = cfg.getJSONObject("route").getJSONArray("rules")
        var directFound = false
        var proxyFound = false
        for (i in 0 until rules.length()) {
            val r = rules.getJSONObject(i)
            if (!r.has("domain_suffix")) continue
            val arr = r.getJSONArray("domain_suffix")
            if (r.optString("outbound") == "direct" && arr.length() == 2 && arr.optString(0) == "example.com") {
                directFound = true
            }
            if (r.optString("outbound") == "proxy" && arr.optString(0) == "google.com") proxyFound = true
        }
        assertTrue(directFound)
        assertTrue(proxyFound)
    }

    private fun hasRule(cfg: JSONObject, key: String): Boolean {
        val rules = cfg.getJSONObject("route").getJSONArray("rules")
        for (i in 0 until rules.length()) {
            if (rules.getJSONObject(i).has(key)) return true
        }
        return false
    }
}
