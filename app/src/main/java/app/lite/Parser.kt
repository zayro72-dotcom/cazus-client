package app.lite
import android.util.Base64
import org.json.*
import java.net.URI
import java.net.URLDecoder

object Parser {
    fun b64(s: String) = String(Base64.decode(s.trim().replace('-', '+').replace('_', '/'), Base64.DEFAULT))

    // Подписка: base64-список ссылок или просто список строк
    fun subscription(text: String): List<JSONObject> {
        val body = if (text.contains("://")) text else runCatching { b64(text) }.getOrDefault(text)
        return body.lines().mapNotNull { runCatching { link(it.trim()) }.getOrNull() }
    }

    private fun q(u: URI): Map<String, String> = (u.rawQuery ?: "").split("&").filter { it.contains("=") }
        .associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }

    private fun tls(p: Map<String, String>, host: String, sec: String?): JSONObject? {
        if (sec != "tls" && sec != "reality") return JSONObject().takeIf { false }
        val t = JSONObject().put("enabled", true).put("server_name", p["sni"] ?: p["host"] ?: host)
        p["alpn"]?.let { t.put("alpn", JSONArray(it.split(","))) }
        if (p["allowInsecure"] == "1" || p["insecure"] == "1") t.put("insecure", true)
        val fp = p["fp"]
        if (fp != null || sec == "reality") t.put("utls", JSONObject().put("enabled", true).put("fingerprint", fp ?: "chrome"))
        if (sec == "reality") t.put("reality", JSONObject().put("enabled", true).put("public_key", p["pbk"] ?: "").put("short_id", p["sid"] ?: ""))
        return t
    }

    private fun transport(p: Map<String, String>): JSONObject? = when (p["type"]) {
        "ws" -> JSONObject().put("type", "ws").put("path", p["path"] ?: "/").apply { p["host"]?.let { put("headers", JSONObject().put("Host", it)) } }
        "grpc" -> JSONObject().put("type", "grpc").put("service_name", p["serviceName"] ?: "")
        "httpupgrade" -> JSONObject().put("type", "httpupgrade").put("path", p["path"] ?: "/").apply { p["host"]?.let { put("host", it) } }
        else -> null
    }

    fun link(l: String): JSONObject? {
        val scheme = l.substringBefore("://")
        if (scheme == "vmess") {
            val j = JSONObject(b64(l.substringAfter("://")))
            val o = JSONObject().put("type", "vmess").put("tag", j.optString("ps", "vmess"))
                .put("server", j.getString("add")).put("server_port", j.get("port").toString().toInt())
                .put("uuid", j.getString("id")).put("security", j.optString("scy", "auto")).put("alter_id", j.optString("aid", "0").toInt())
            val p = mapOf("type" to j.optString("net"), "path" to j.optString("path"), "host" to j.optString("host"), "sni" to j.optString("sni"))
            if (j.optString("tls") == "tls") o.put("tls", tls(p, j.getString("add"), "tls"))
            transport(p)?.let { o.put("transport", it) }
            return o
        }
        if (scheme == "ss") {
            val u = URI(l.replace("#", "#"))
            val name = URLDecoder.decode(u.rawFragment ?: "ss", "UTF-8")
            val ui = u.rawUserInfo ?: b64(u.host).also { }
            val (m, pw) = (if (u.rawUserInfo != null) b64(URLDecoder.decode(ui, "UTF-8")) else ui).split(":", limit = 2)
            return JSONObject().put("type", "shadowsocks").put("tag", name).put("server", u.host).put("server_port", u.port).put("method", m).put("password", pw)
        }
        val u = URI(l); val p = q(u)
        val name = URLDecoder.decode(u.rawFragment ?: u.host, "UTF-8")
        val o = JSONObject().put("tag", name).put("server", u.host).put("server_port", u.port)
        val user = URLDecoder.decode(u.rawUserInfo ?: "", "UTF-8")
        when (scheme) {
            "vless" -> { o.put("type", "vless").put("uuid", user); p["flow"]?.let { o.put("flow", it) }
                tls(p, u.host, p["security"])?.let { o.put("tls", it) }; transport(p)?.let { o.put("transport", it) } }
            "trojan" -> { o.put("type", "trojan").put("password", user)
                o.put("tls", tls(p, u.host, p["security"] ?: "tls")); transport(p)?.let { o.put("transport", it) } }
            "hy2", "hysteria2" -> { o.put("type", "hysteria2").put("password", user)
                o.put("tls", tls(p, u.host, "tls"))
                p["obfs"]?.let { o.put("obfs", JSONObject().put("type", it).put("password", p["obfs-password"] ?: "")) } }
            "tuic" -> { o.put("type", "tuic").put("uuid", user.substringBefore(":")).put("password", user.substringAfter(":", ""))
                o.put("congestion_control", p["congestion_control"] ?: "bbr"); o.put("tls", tls(p, u.host, "tls")) }
            else -> return null
        }
        return o
    }
}
