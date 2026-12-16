package app.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Проверки разбора ключей: самый хрупкий код в приложении.
class ParserTest {
    private val vlessReality =
        "vless://a23e7788-eb53-46cf-8db3-ad1851625477@eternal-blast-7wsw4mfb.expresshost.cloud:10443" +
            "?type=tcp&encryption=none&security=reality&support-x25519ml768=true" +
            "&pbk=vIj06QRC4Qh4wMN9vuLwqY7akVEhdoq78_Br1bNuIHE&fp=firefox" +
            "&sni=ispurity.duckdns.org&sid=b6921b93138e0673&spx=%2F1fcc203514ade41#eternal"

    private val vmessBase64 =
        "eyJ2IjoiMiIsInBzIjoidm1lc3MgdGVzdCIsImFkZCI6InZtZXNzLmV4YW1wbGUuY29tIiwicG9ydCI6IjQ0MyIsImlkIjoi" +
            "MTExMTExMTEtMTExMS0xMTExLTExMTEtMTExMTExMTExMTExIiwiYWlkIjoiMCIsInNjeSI6ImF1dG8iLCJuZXQiOiJ3cyIs" +
            "Imhvc3QiOiJ2bWVzcy5leGFtcGxlLmNvbSIsInBhdGgiOiIvd3MiLCJ0bHMiOiJ0bHMiLCJzbmkiOiJ2bWVzcy5leGFt" +
            "cGxlLmNvbSJ9"

    @Test
    fun vlessReality() {
        val o = Parser.link(vlessReality)!!
        assertEquals("vless", o.optString("type"))
        assertEquals("eternal-blast-7wsw4mfb.expresshost.cloud", o.optString("server"))
        assertTrue(o.optInt("server_port") == 10443)
        val tls = o.optJSONObject("tls")!!
        assertEquals("ispurity.duckdns.org", tls.optString("server_name"))
        val reality = tls.optJSONObject("reality")!!
        assertTrue(reality.optBoolean("enabled"))
        assertEquals("vIj06QRC4Qh4wMN9vuLwqY7akVEhdoq78_Br1bNuIHE", reality.optString("public_key"))
        assertEquals("b6921b93138e0673", reality.optString("short_id"))
        assertEquals("firefox", tls.optJSONObject("utls")!!.optString("fingerprint"))
        assertNull(o.optJSONObject("transport"))
    }

    @Test
    fun vmessWithWebSocket() {
        val o = Parser.link("vmess://$vmessBase64")!!
        assertEquals("vmess", o.optString("type"))
        assertEquals("vmess.example.com", o.optString("server"))
        assertTrue(o.optInt("server_port") == 443)
        assertEquals("11111111-1111-1111-1111-111111111111", o.optString("uuid"))
        assertEquals("ws", o.optJSONObject("transport")!!.optString("type"))
        assertEquals("/ws", o.optJSONObject("transport")!!.optString("path"))
        assertTrue(o.optJSONObject("tls")!!.optBoolean("enabled"))
    }

    @Test
    fun trojanWithTls() {
        val o = Parser.link("trojan://pass123@trojan.example.com:443?sni=trojan.example.com#trojan%20test")!!
        assertEquals("trojan", o.optString("type"))
        assertEquals("pass123", o.optString("password"))
        assertEquals("trojan.example.com", o.optString("server"))
        assertEquals("trojan test", o.optString("tag"))
        assertEquals("trojan.example.com", o.optJSONObject("tls")!!.optString("server_name"))
    }

    @Test
    fun shadowsocksLegacy() {
        val o = Parser.link("ss://YWVzLTI1Ni1nY206cGFzczEyM0Bzcy5leGFtcGxlLmNvbTo4Mzg4#ss%20test")!!
        assertEquals("shadowsocks", o.optString("type"))
        assertEquals("aes-256-gcm", o.optString("method"))
        assertEquals("pass123", o.optString("password"))
        assertEquals("ss.example.com", o.optString("server"))
        assertTrue(o.optInt("server_port") == 8388)
    }

    @Test
    fun hysteria2() {
        val o = Parser.link("hy2://pass@hy.example.com:443?sni=hy.example.com#hy%20test")!!
        assertEquals("hysteria2", o.optString("type"))
        assertEquals("pass", o.optString("password"))
        assertTrue(o.optInt("server_port") == 443)
    }

    @Test
    fun tuic() {
        val o = Parser.link("tuic://33333333-3333-3333-3333-333333333333:pw@tuic.example.com:443?sni=tuic.example.com#tuic%20test")!!
        assertEquals("tuic", o.optString("type"))
        assertEquals("33333333-3333-3333-3333-333333333333", o.optString("uuid"))
        assertEquals("pw", o.optString("password"))
    }

    @Test
    fun vlessOverWebSocket() {
        val link = "vless://22222222-2222-2222-2222-222222222222@vless.example.com:8443" +
            "?type=ws&security=tls&sni=vless.example.com&path=%2Fws&host=vless.example.com#ws"
        val o = Parser.link(link)!!
        val transport = o.optJSONObject("transport")!!
        assertEquals("ws", transport.optString("type"))
        assertEquals("/ws", transport.optString("path"))
        assertEquals("vless.example.com", transport.optJSONObject("headers")!!.optString("Host"))
    }

    @Test
    fun subscriptionWithTwoKeys() {
        val subscription =
            "dmxlc3M6Ly8yMjIyMjIyMi0yMjIyLTIyMjItMjIyMi0yMjIyMjIyMjIyMjJAdmxlc3MuZXhhbXBsZS5jb206ODQ0Mz90eXBlPXdz" +
                "JnNlY3VyaXR5PXRscyZzbmk9dmxlc3MuZXhhbXBsZS5jb20mcGF0aD0lMkZ3cyZob3N0PXZsZXNzLmV4YW1wbGUuY29tI3ZsZXNz" +
                "JTIwdGVzdAp0cm9qYW46Ly9wYXNzMTIzQHRyb2phbi5leGFtcGxlLmNvbTo0NDM/c25pPXRyb2phbi5leGFtcGxlLmNvbSN0cm9q" +
                "YW4lMjB0ZXN0Cg=="
        val links = Parser.links(subscription)
        assertEquals(2, links.size)
        assertTrue(links[0].startsWith("vless://"))
        assertTrue(links[1].startsWith("trojan://"))
    }

    @Test
    fun plainListOfKeys() {
        val links = Parser.links(
            "vless://22222222-2222-2222-2222-222222222222@a.example.com:443?security=tls\n" +
                "\n" +
                "мусор\n" +
                "trojan://pw@b.example.com:443\n",
        )
        assertEquals(2, links.size)
    }

    @Test
    fun garbageIsRejected() {
        assertTrue(Parser.links("просто текст без ключей").isEmpty())
        assertNull(Parser.link("http://example.com/"))
    }

    @Test
    fun base64WithoutPadding() {
        assertEquals("aes-256-gcm:pass", Parser.b64("YWVzLTI1Ni1nY206cGFzcw"))
        assertEquals("aes-256-gcm:pass", Parser.b64("YWVzLTI1Ni1nY206cGFzcw=="))
    }
}
