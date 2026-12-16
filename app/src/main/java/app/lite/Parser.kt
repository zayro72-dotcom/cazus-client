package app.lite

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder

object Parser {
    private val supported = setOf("vless", "vmess", "trojan", "ss", "hy2", "hysteria2", "tuic")
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    // Свой base64: не зависит от Android, поэтому парсер можно покрыть обычными тестами.
    fun b64(s: String): String {
        val t = s.trim().replace(Regex("\\s+"), "").replace('-', '+').replace('_', '/')
        val out = ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in t) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) continue
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    fun fetch(urlText: String): String {
        val c = URL(urlText).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 15000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "Cazus/3.8")
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    // Возвращает список валидных ссылок из одиночного ключа, списка ссылок или base64-подписки.
    fun links(text: String): List<String> {
        val normalized = text.trim()
        if (normalized.isEmpty()) return emptyList()
        val body = if (normalized.contains("://")) normalized else runCatching { b64(normalized) }.getOrDefault(normalized)
        return body.lineSequence()
            .map { it.trim() }
            .filter { line ->
                val scheme = line.substringBefore("://", "").lowercase()
                scheme in supported && line.contains("://")
            }
            .filter { line -> runCatching { link(line) != null }.getOrDefault(false) }
            .toList()
    }

    private fun q(u: URI): Map<String, String> = (u.rawQuery ?: "").split("&").filter { it.contains("=") }
        .associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }

    private fun tls(p: Map<String, String>, host: String, sec: String?): JSONObject? {
        if (sec != "tls" && sec != "reality") return null
        val sni = listOf(p["sni"], p["host"]).firstOrNull { !it.isNullOrBlank() } ?: host
        val t = JSONObject().put("enabled", true).put("server_name", sni)
        p["alpn"]?.let { t.put("alpn", JSONArray(it.split(","))) }
        if (p["allowInsecure"] == "1" || p["insecure"] == "1") t.put("insecure", true)
        val fp = p["fp"]
        if (fp != null || sec == "reality") t.put("utls", JSONObject().put("enabled", true).put("fingerprint", fp ?: "chrome"))
        if (sec == "reality") t.put("reality", JSONObject().put("enabled", true).put("public_key", p["pbk"] ?: "").put("short_id", p["sid"] ?: ""))
        return t
    }

    private fun transport(p: Map<String, String>): JSONObject? = when (p["type"]) {
        "ws" -> JSONObject().put("type", "ws").put("path", p["path"] ?: "/").apply { p["host"]?.let { put("headers", JSONObject().put("Host", it)) } }
        "grpc" -> JSONObject().put("type", "grpc").put("service_name", p["serviceName"] ?: p["service_name"] ?: "")
        "httpupgrade" -> JSONObject().put("type", "httpupgrade").put("path", p["path"] ?: "/").apply { p["host"]?.let { put("host", it) } }
        "http", "h2" -> JSONObject().put("type", "http").put("path", p["path"] ?: "/").apply {
            val h = p["host"]
            if (!h.isNullOrBlank()) put("host", JSONArray(listOf(h)))
        }
        else -> null
    }

    fun link(l: String): JSONObject? {
        val scheme = l.substringBefore("://").lowercase()
        if (scheme == "vmess") {
            val j = JSONObject(b64(l.substringAfter("://")))
            val o = JSONObject().put("type", "vmess").put("tag", j.optString("ps", "vmess"))
                .put("server", j.getString("add")).put("server_port", j.get("port").toString().toIntOrNull() ?: 443)
                .put("uuid", j.getString("id")).put("security", j.optString("scy", "auto"))
                .put("alter_id", j.optString("aid", "0").toIntOrNull() ?: 0)
            val p = mapOf(
                "type" to j.optString("net"),
                "path" to j.optString("path"),
                "host" to j.optString("host"),
                "sni" to j.optString("sni"),
            )
            if (j.optString("tls") == "tls") tls(p, j.getString("add"), "tls")?.let { o.put("tls", it) }
            transport(p)?.let { o.put("transport", it) }
            return o
        }
        if (scheme == "ss") {
            val raw = l.substringAfter("://").substringBefore("?")
            val name = runCatching { URLDecoder.decode(l.substringAfter("#", "ss"), "UTF-8") }.getOrDefault("ss").ifEmpty { "ss" }
            val body = raw.substringBefore("#").trimEnd('/')
            var userInfo = body.substringBefore("@")
            var hostPort = body.substringAfter("@", "")
            if (hostPort.isEmpty()) {
                // legacy формат: ss://base64(method:password@host:port)
                val decoded = b64(body)
                userInfo = decoded.substringBeforeLast("@")
                hostPort = decoded.substringAfterLast("@")
            } else if (!userInfo.contains(":")) {
                userInfo = runCatching { b64(userInfo) }.getOrDefault(userInfo)
            }
            val method = userInfo.substringBefore(":", "")
            val password = userInfo.substringAfter(":", "")
            val host = hostPort.substringBeforeLast(":")
            val port = hostPort.substringAfterLast(":").toIntOrNull() ?: return null
            return JSONObject().put("type", "shadowsocks").put("tag", name)
                .put("server", host).put("server_port", port).put("method", method).put("password", password)
        }
        val u = runCatching { URI(l) }.getOrNull() ?: return null
        val p = q(u)
        val host = u.host ?: return null
        val port = u.port.takeIf { it > 0 } ?: 443
        val name = runCatching { URLDecoder.decode(u.rawFragment ?: host, "UTF-8") }.getOrDefault(host).ifEmpty { host }
        val o = JSONObject().put("tag", name).put("server", host).put("server_port", port)
        val user = runCatching { URLDecoder.decode(u.rawUserInfo ?: "", "UTF-8") }.getOrDefault(u.rawUserInfo ?: "")
        when (scheme) {
            "vless" -> {
                o.put("type", "vless").put("uuid", user)
                p["flow"]?.let { o.put("flow", it) }
                tls(p, host, p["security"] ?: "none")?.let { o.put("tls", it) }
                transport(p)?.let { o.put("transport", it) }
            }
            "trojan" -> {
                o.put("type", "trojan").put("password", user)
                tls(p, host, p["security"] ?: "tls")?.let { o.put("tls", it) }
                transport(p)?.let { o.put("transport", it) }
            }
            "hy2", "hysteria2" -> {
                o.put("type", "hysteria2").put("password", user)
                tls(p, host, "tls")?.let { o.put("tls", it) }
                p["obfs"]?.let { o.put("obfs", JSONObject().put("type", it).put("password", p["obfs-password"] ?: "")) }
            }
            "tuic" -> {
                o.put("type", "tuic").put("uuid", user.substringBefore(":")).put("password", user.substringAfter(":", ""))
                o.put("congestion_control", p["congestion_control"] ?: "bbr")
                tls(p, host, "tls")?.let { o.put("tls", it) }
            }
            else -> return null
        }
        return o
    }
}
