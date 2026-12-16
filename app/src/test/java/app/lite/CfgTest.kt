package app.lite

import org.json.JSONObject
import org.junit.Assert.assertEquals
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
    fun pingConfigHasClashApi() {
        val outs = listOf(outbound().apply { put("tag", "k0") })
        val cfg = JSONObject(Cfg.buildPing(outs, 19090))
        assertEquals("127.0.0.1:19090", cfg.getJSONObject("experimental").getJSONObject("clash_api").optString("external_controller"))
        assertTrue(!cfg.has("inbounds"))
        assertEquals("k0", cfg.getJSONArray("outbounds").getJSONObject(0).optString("tag"))
    }
}
