package app.lite

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private val bg = Color.rgb(250, 250, 250)
    private val ink = Color.rgb(20, 20, 20)
    private val muted = Color.rgb(128, 128, 128)
    private val line = Color.rgb(232, 232, 232)
    private val soft = Color.rgb(239, 239, 239)
    private val green = Color.rgb(24, 140, 66)
    private val red = Color.rgb(200, 55, 55)

    private val sp by lazy { getSharedPreferences("lite", Context.MODE_PRIVATE) }
    private val profiles = mutableListOf<JSONObject>()
    private val pingViews = mutableMapOf<String, TextView>()
    private val dnsNames = listOf("Cloudflare 1.1.1.1", "Google 8.8.8.8", "Системный")

    private var selectedId = ""
    private var expandedId = ""
    private var pingUrl = "https://ifconfig.me/ip"
    private var dnsMode = 0
    private var ruDirect = true
    private var lastButtonActive: Boolean? = null
    private var pendingAction: (() -> Unit)? = null

    @Volatile private var pinging = false
    @Volatile private var pingStatus = ""

    private lateinit var listContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var connectBtn: TextView

    private data class PingTarget(val id: String, val name: String, val link: String)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        load()
        buildUi()
        renderList()
        updateStatus()
        Handler(Looper.getMainLooper()).post(object : Runnable {
            override fun run() {
                updateStatus()
                statusText.postDelayed(this, 500)
            }
        })
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun toast(message: String) {
        runOnUiThread {
            if (!isFinishing) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(8), dp(8))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "Lite"
            textSize = 22f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
        }
        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(muted)
        }
        titles.addView(title)
        titles.addView(statusText)
        val more = TextView(this).apply {
            text = "⋮"
            textSize = 26f
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(2), dp(14), dp(8))
            setOnClickListener { showOverflow(it) }
        }
        top.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(more, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(top)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), dp(16))
        }
        scroll.addView(
            listContainer,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(16))
        }
        val clip = TextView(this).apply {
            text = "📋"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundBg(ink, 16)
            isClickable = true
            isFocusable = true
            contentDescription = "Добавить ключ"
            setOnClickListener { showAddDialog() }
        }
        bottom.addView(clip, LinearLayout.LayoutParams(dp(52), dp(52)).apply { marginEnd = dp(12) })
        connectBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleConnection() }
        }
        bottom.addView(connectBtn, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(bottom)
        setContentView(root)
    }

    // ---- storage ----

    private fun load() {
        pingUrl = sp.getString("pingUrl", "https://ifconfig.me/ip") ?: "https://ifconfig.me/ip"
        dnsMode = sp.getInt("dns", 0).coerceIn(0, 2)
        ruDirect = sp.getBoolean("ru", true)
        selectedId = sp.getString("selected", "") ?: ""
        val raw = sp.getString("profiles", "")
        if (!raw.isNullOrBlank()) runCatching {
            val arr = JSONArray(raw)
            profiles.clear()
            for (i in 0 until arr.length()) profiles.add(arr.getJSONObject(i))
        }
        ensureSelection()
    }

    private fun save() {
        val arr = JSONArray()
        profiles.forEach { arr.put(it) }
        sp.edit().putString("profiles", arr.toString()).putString("selected", selectedId).apply()
    }

    // ---- list rendering ----

    private fun pingColor(value: String): Int = when {
        value.startsWith("✕") -> red
        value.endsWith("мс") -> green
        else -> muted
    }

    private fun showPing(id: String, value: String) {
        val view = pingViews[id] ?: return
        view.text = value
        view.setTextColor(pingColor(value))
    }

    private fun renderList() {
        listContainer.removeAllViews()
        pingViews.clear()
        val hasKeys = profiles.any { (it.optJSONArray("keys")?.length() ?: 0) > 0 }
        if (!hasKeys) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(130), 0, 0)
            }
            val hint = TextView(this).apply {
                text = "Нет ключей"
                textSize = 18f
                setTextColor(ink)
                typeface = Typeface.DEFAULT_BOLD
            }
            val sub = TextView(this).apply {
                text = "Нажмите 📋 внизу, чтобы вставить ключ\nили ссылку на профиль"
                textSize = 13f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            }
            box.addView(hint)
            box.addView(sub)
            listContainer.addView(box)
            return
        }

        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            if (keys.length() == 0) continue
            val header = TextView(this).apply {
                text = profile.optString("name", "Профиль").uppercase()
                textSize = 11f
                setTextColor(muted)
                letterSpacing = 0.08f
                setPadding(dp(8), dp(18), dp(8), dp(6))
            }
            listContainer.addView(header)

            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                val keyId = key.optString("id")
                val selected = keyId == selectedId
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(4), dp(2), dp(4))
                    minimumHeight = dp(52)
                    setOnClickListener { selectKey(keyId) }
                }
                val dot = TextView(this).apply {
                    text = if (selected) "●" else "○"
                    textSize = 13f
                    gravity = Gravity.CENTER
                    setTextColor(if (selected) ink else line)
                }
                val name = TextView(this).apply {
                    text = key.optString("name", "Ключ")
                    textSize = 15f
                    setTextColor(ink)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                }
                val ping = key.optString("ping")
                val pingView = TextView(this).apply {
                    text = ping
                    textSize = 11f
                    maxLines = 1
                    setPadding(dp(8), 0, dp(2), 0)
                    setTextColor(pingColor(ping))
                }
                pingViews[keyId] = pingView
                val more = TextView(this).apply {
                    text = "⋯"
                    textSize = 22f
                    setTextColor(ink)
                    gravity = Gravity.CENTER
                    setPadding(dp(10), dp(4), dp(10), dp(6))
                    setOnClickListener {
                        expandedId = if (expandedId == keyId) "" else keyId
                        renderList()
                    }
                }
                row.addView(dot, LinearLayout.LayoutParams(dp(22), LinearLayout.LayoutParams.WRAP_CONTENT))
                row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(pingView)
                row.addView(more)
                listContainer.addView(row)

                if (expandedId == keyId) {
                    val actions = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(32), 0, dp(8), dp(10))
                    }
                    val pingRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.END
                    }
                    pingRow.addView(softButton("Пинг").apply { setOnClickListener { pingSingle(keyId) } })
                    actions.addView(
                        pingRow,
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
                    )
                    val refreshRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.START
                        setPadding(0, dp(4), 0, 0)
                    }
                    refreshRow.addView(softButton("Обновить").apply { setOnClickListener { refreshProfileOfKey(keyId) } })
                    actions.addView(
                        refreshRow,
                        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
                    )
                    listContainer.addView(actions)
                }

                val divider = View(this).apply { setBackgroundColor(line) }
                listContainer.addView(
                    divider,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { marginStart = dp(30) },
                )
            }
        }
    }

    private fun softButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(ink)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = roundBg(soft, 10)
        isClickable = true
        isFocusable = true
    }

    private fun darkButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = roundBg(ink, 12)
        isClickable = true
        isFocusable = true
    }

    private fun updateStatus() {
        if (!::statusText.isInitialized || !::connectBtn.isInitialized) return
        val state = Main.state
        val selectedName = findKey(selectedId)?.optString("name").orEmpty()
        statusText.text = when {
            pinging -> pingStatus.ifEmpty { "Пинг…" }
            state == "on" -> if (selectedName.isNotEmpty()) "Подключено · $selectedName" else "Подключено"
            state == "connecting" -> "Подключение…"
            state == "off" -> "Выключено"
            else -> state
        }
        statusText.setTextColor(
            when {
                pinging -> muted
                state == "on" -> green
                state.startsWith("Ошибка") -> red
                else -> muted
            },
        )
        val active = state == "on" || state == "connecting"
        if (lastButtonActive != active) {
            lastButtonActive = active
            connectBtn.text = if (active) "Отключить" else "Подключить"
            connectBtn.background = roundBg(if (active) soft else ink, 16)
            connectBtn.setTextColor(if (active) ink else Color.WHITE)
        }
    }

    // ---- menu ----

    private fun showOverflow(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Пинг всех ключей")
        popup.menu.add(0, 2, 1, "Настройки")
        popup.menu.add(0, 3, 2, "Удалить ключ")
        popup.menu.add(0, 4, 3, "Удалить профиль")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> pingAll()
                2 -> showSettings()
                3 -> confirmDeleteKey()
                4 -> confirmDeleteProfile()
            }
            true
        }
        popup.show()
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), 0)
        }
        fun label(text: String) = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(muted)
            setPadding(0, dp(12), 0, dp(4))
        }
        box.addView(label("Сайт для проверки пинга"))
        val urlInput = EditText(this).apply {
            setText(pingUrl)
            textSize = 14f
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        box.addView(urlInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(label("DNS"))
        val dnsSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, dnsNames)
            setSelection(dnsMode.coerceIn(0, 2))
        }
        box.addView(dnsSpin, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val ru = CheckBox(this).apply {
            text = "РФ-домены напрямую"
            textSize = 14f
            setTextColor(ink)
            isChecked = ruDirect
            setPadding(0, dp(10), 0, 0)
        }
        box.addView(ru)

        AlertDialog.Builder(this)
            .setTitle("Настройки")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                var candidate = urlInput.text.toString().trim()
                if (candidate.startsWith("http://")) candidate = "https://" + candidate.removePrefix("http://")
                if (candidate.isNotEmpty() && !candidate.startsWith("https://")) {
                    candidate = "https://$candidate"
                }
                if (candidate.isEmpty()) candidate = "https://ifconfig.me/ip"
                val valid = runCatching {
                    val u = URL(candidate)
                    u.protocol == "https" && !u.host.isNullOrEmpty()
                }.getOrDefault(false)
                if (valid) {
                    pingUrl = candidate
                    sp.edit().putString("pingUrl", pingUrl).apply()
                } else {
                    toast("Некорректный адрес, оставлен прежний")
                }
                dnsMode = dnsSpin.selectedItemPosition.coerceIn(0, 2)
                ruDirect = ru.isChecked
                sp.edit().putInt("dns", dnsMode).putBoolean("ru", ruDirect).apply()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    // ---- add key / profile ----

    private fun showAddDialog() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), 0)
        }
        val input = EditText(this).apply {
            hint = "Ключ или ссылка на профиль"
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        val paste = softButton("Вставить из буфера")
        val add = darkButton("Добавить")
        row.addView(
            paste,
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(8) },
        )
        row.addView(add, LinearLayout.LayoutParams(0, dp(44), 1f))
        box.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val dialog = AlertDialog.Builder(this)
            .setTitle("Добавить ключ")
            .setView(box)
            .setNegativeButton("Отмена", null)
            .create()
        paste.setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            val clip = cm?.primaryClip
            val text = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this)?.toString()?.trim().orEmpty()
            } else ""
            if (text.isEmpty()) {
                toast("Буфер пуст")
            } else {
                input.setText(text)
                input.setSelection(text.length)
            }
        }
        add.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) {
                toast("Введите ключ или ссылку")
            } else {
                dialog.dismiss()
                addInput(text)
            }
        }
        dialog.show()
    }

    private fun addInput(text: String) {
        if (text.startsWith("http://") || text.startsWith("https://")) {
            toast("Загрузка профиля…")
            Thread {
                val result = runCatching { Parser.links(Parser.fetch(text)) }
                runOnUiThread {
                    result.onSuccess { links ->
                        if (links.isEmpty()) {
                            toast("В профиле нет подходящих ключей")
                        } else {
                            val profile = newProfile(nextProfileName(), text, links)
                            profiles.add(profile)
                            ensureSelection()
                            save()
                            renderList()
                            toast("Добавлен профиль: ${links.size} ключ(ей)")
                        }
                    }.onFailure {
                        toast("Ошибка загрузки: ${it.message ?: "сеть"}")
                    }
                }
            }.start()
        } else {
            val links = Parser.links(text)
            if (links.isEmpty()) {
                toast("Не удалось распознать ключ")
                return
            }
            if (links.size == 1) {
                val profile = findOrCreateProfile1()
                if (addLinks(profile, links) == 0) {
                    toast("Ключ уже добавлен")
                    return
                }
                ensureSelection()
                save()
                renderList()
                toast("Ключ добавлен")
            } else {
                val profile = newProfile(nextProfileName(), text, links)
                profiles.add(profile)
                ensureSelection()
                save()
                renderList()
                toast("Добавлен профиль: ${links.size} ключ(ей)")
            }
        }
    }

    private fun newProfile(name: String, source: String, links: List<String>): JSONObject {
        val profile = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("name", name)
            .put("source", source)
            .put("keys", JSONArray())
        addLinks(profile, links)
        return profile
    }

    private fun addLinks(profile: JSONObject, links: List<String>): Int {
        var keys = profile.optJSONArray("keys")
        if (keys == null) {
            keys = JSONArray()
            profile.put("keys", keys)
        }
        val existing = mutableSetOf<String>()
        for (i in 0 until keys.length()) existing.add(keys.getJSONObject(i).optString("link"))
        var added = 0
        for (link in links) {
            if (!existing.add(link)) continue
            val cfg = runCatching { Parser.link(link) }.getOrNull() ?: continue
            keys.put(
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("link", link)
                    .put("name", displayName(cfg, link))
                    .put("ping", ""),
            )
            added++
        }
        return added
    }

    private fun displayName(cfg: JSONObject?, link: String): String {
        val tag = cfg?.optString("tag")?.trim().orEmpty()
        if (tag.isNotEmpty()) return tag
        val host = cfg?.optString("server").orEmpty().ifEmpty {
            runCatching { URI(link).host }.getOrNull().orEmpty()
        }
        val port = cfg?.opt("server_port")?.toString().orEmpty()
        return when {
            host.isEmpty() -> "Ключ"
            port.isNotEmpty() -> "$host:$port"
            else -> host
        }
    }

    private fun findOrCreateProfile1(): JSONObject {
        profiles.firstOrNull { it.optString("name") == "Профиль1" && it.optString("source").isEmpty() }?.let { return it }
        val profile = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("name", "Профиль1")
            .put("source", "")
            .put("keys", JSONArray())
        profiles.add(0, profile)
        return profile
    }

    private fun nextProfileName(): String {
        val names = profiles.map { it.optString("name") }.toSet()
        var n = 2
        while ("Профиль$n" in names) n++
        return "Профиль$n"
    }

    // ---- refresh ----

    private fun refreshProfileOfKey(keyId: String) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val profile = findProfileOfKey(keyId) ?: return
        val source = profile.optString("source")
        if (source.isBlank()) {
            toast("Одиночный ключ уже актуален")
            return
        }
        toast("Обновление…")
        Thread {
            val result = runCatching {
                if (source.startsWith("http://") || source.startsWith("https://")) Parser.fetch(source) else source
            }
            runOnUiThread {
                result.onSuccess { body ->
                    val links = Parser.links(body)
                    if (links.isEmpty()) {
                        toast("В источнике нет ключей")
                    } else {
                        val oldKeys = profile.optJSONArray("keys") ?: JSONArray()
                        val oldByLink = mutableMapOf<String, JSONObject>()
                        for (i in 0 until oldKeys.length()) {
                            val k = oldKeys.getJSONObject(i)
                            oldByLink[k.optString("link")] = k
                        }
                        val fresh = JSONArray()
                        val seen = mutableSetOf<String>()
                        for (link in links) {
                            if (!seen.add(link)) continue
                            val old = oldByLink[link]
                            if (old != null) {
                                val cfg = runCatching { Parser.link(link) }.getOrNull()
                                if (cfg != null) old.put("name", displayName(cfg, link))
                                fresh.put(old)
                            } else {
                                val cfg = runCatching { Parser.link(link) }.getOrNull() ?: continue
                                fresh.put(
                                    JSONObject()
                                        .put("id", UUID.randomUUID().toString())
                                        .put("link", link)
                                        .put("name", displayName(cfg, link))
                                        .put("ping", ""),
                                )
                            }
                        }
                        profile.put("keys", fresh)
                        ensureSelection()
                        save()
                        renderList()
                        toast("Обновлено: ${fresh.length()} ключ(ей)")
                    }
                }.onFailure {
                    toast("Ошибка обновления: ${it.message ?: "сеть"}")
                }
            }
        }.start()
    }

    // ---- deletion ----

    private fun confirmDeleteKey() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val key = findKey(selectedId) ?: firstKey()
        if (key == null) {
            toast("Нет ключей")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Вы уверены?")
            .setMessage("Удалить ключ «${key.optString("name", "Ключ")}»?")
            .setPositiveButton("Удалить") { _, _ -> deleteKey(key.optString("id")) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun deleteKey(id: String) {
        val profile = findProfileOfKey(id) ?: return
        val old = profile.optJSONArray("keys") ?: return
        val fresh = JSONArray()
        for (i in 0 until old.length()) {
            val k = old.getJSONObject(i)
            if (k.optString("id") != id) fresh.put(k)
        }
        profile.put("keys", fresh)
        if (fresh.length() == 0) profiles.remove(profile)
        if (expandedId == id) expandedId = ""
        if (selectedId == id) {
            selectedId = firstKey()?.optString("id") ?: ""
            if (Main.state == "on" || Main.state == "connecting") {
                runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
            }
        }
        ensureSelection()
        save()
        renderList()
    }

    private fun confirmDeleteProfile() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val key = findKey(selectedId) ?: firstKey()
        val profile = key?.let { findProfileOfKey(it.optString("id")) }
            ?: profiles.firstOrNull { (it.optJSONArray("keys")?.length() ?: 0) > 0 }
        if (profile == null) {
            toast("Нет профилей")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Вы уверены?")
            .setMessage("Удалить профиль «${profile.optString("name", "Профиль")}» и все его ключи?")
            .setPositiveButton("Удалить") { _, _ -> deleteProfile(profile) }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun deleteProfile(profile: JSONObject) {
        val keys = profile.optJSONArray("keys")
        var selectedDeleted = false
        var expandedDeleted = false
        if (keys != null) {
            for (i in 0 until keys.length()) {
                val id = keys.getJSONObject(i).optString("id")
                if (id == selectedId) selectedDeleted = true
                if (id == expandedId) expandedDeleted = true
            }
        }
        profiles.remove(profile)
        if (selectedDeleted) {
            selectedId = firstKey()?.optString("id") ?: ""
            if (Main.state == "on" || Main.state == "connecting") {
                runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
            }
        }
        if (expandedDeleted) expandedId = ""
        ensureSelection()
        save()
        renderList()
    }

    // ---- connection ----

    private fun selectKey(id: String) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        if (selectedId == id) return
        selectedId = id
        expandedId = ""
        save()
        renderList()
        if (Main.state == "on" || Main.state == "connecting") {
            val key = findKey(id) ?: return
            val cfg = buildCfg(key) ?: return
            Thread {
                stopVpnBlocking()
                startVpn(cfg)
            }.start()
        }
    }

    private fun toggleConnection() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        if (Main.state == "on" || Main.state == "connecting") {
            runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
            return
        }
        val key = findKey(selectedId) ?: firstKey()
        if (key == null) {
            toast("Сначала добавьте ключ")
            return
        }
        val cfg = buildCfg(key) ?: return
        withVpnPermission { startVpn(cfg) }
    }

    private fun buildCfg(key: JSONObject): String? {
        val link = key.optString("link")
        val cfg = runCatching { Parser.link(link) }.getOrNull()
        if (cfg == null) {
            toast("Не удалось разобрать ключ")
            return null
        }
        return runCatching { Cfg.build(cfg, ruDirect, dnsMode) }.getOrNull() ?: run {
            toast("Ошибка конфигурации")
            null
        }
    }

    private fun startVpn(cfg: String) {
        Main.state = "connecting"
        val intent = Intent(this, VpnSvc::class.java).putExtra("cfg", cfg)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun withVpnPermission(action: () -> Unit) {
        val permission = VpnService.prepare(this)
        if (permission == null) {
            action()
        } else {
            pendingAction = action
            @Suppress("DEPRECATION")
            startActivityForResult(permission, 1)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1) {
            val action = pendingAction
            pendingAction = null
            if (resultCode == RESULT_OK && action != null) {
                action()
            } else if (resultCode != RESULT_OK) {
                toast("Доступ к VPN не выдан")
            }
        }
    }

    // ---- ping ----

    private fun pingSingle(keyId: String) {
        if (pinging) {
            toast("Пинг уже выполняется")
            return
        }
        val key = findKey(keyId) ?: return
        val parsed = runCatching { Parser.link(key.optString("link")) }.getOrNull()
        if (parsed == null) {
            toast("Не удалось разобрать ключ")
            return
        }
        val target = PingTarget(key.optString("id"), key.optString("name", "Ключ"), key.optString("link"))
        startPing(listOf(target))
    }

    private fun pingAll() {
        if (pinging) {
            toast("Пинг уже выполняется")
            return
        }
        val targets = mutableListOf<PingTarget>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                targets.add(PingTarget(key.optString("id"), key.optString("name", "Ключ"), key.optString("link")))
            }
        }
        if (targets.isEmpty()) {
            toast("Нет ключей")
            return
        }
        startPing(targets)
    }

    private fun startPing(targets: List<PingTarget>) {
        if (targets.isEmpty() || pinging) return
        val wasOn = Main.state == "on" || Main.state == "connecting"
        val restoreId = selectedId
        val checkUrl = pingUrl
        pinging = true
        pingStatus = if (targets.size == 1) "Пинг: ${targets[0].name}…" else "Пинг всех ключей…"
        for (target in targets) {
            findKey(target.id)?.put("ping", "…")
            showPing(target.id, "…")
        }
        Thread {
            val results = ConcurrentHashMap<String, String>()
            try {
                stopVpnBlocking()
                val outbounds = mutableListOf<JSONObject>()
                val tagged = mutableListOf<Pair<String, PingTarget>>()
                for ((index, target) in targets.withIndex()) {
                    val obj = runCatching { Parser.link(target.link) }.getOrNull()
                    if (obj == null) {
                        results[target.id] = "✕"
                        continue
                    }
                    val tag = "k$index"
                    obj.put("tag", tag)
                    outbounds.add(obj)
                    tagged.add(tag to target)
                }
                if (outbounds.isNotEmpty()) {
                    val port = findFreePort()
                    val cfg = Cfg.buildPing(outbounds, port)
                    startVpn(cfg)
                    if (!waitClash(port, 16000)) {
                        for ((_, target) in tagged) results[target.id] = "✕"
                        stopVpnBlocking()
                    } else {
                        val pool = Executors.newFixedThreadPool(minOf(tagged.size, 8).coerceAtLeast(1))
                        val latch = CountDownLatch(tagged.size)
                        for ((tag, target) in tagged) {
                            pool.execute {
                                val value = clashDelay(port, tag, checkUrl)
                                results[target.id] = value
                                runOnUiThread { showPing(target.id, value) }
                                latch.countDown()
                            }
                        }
                        latch.await(20000, TimeUnit.MILLISECONDS)
                        pool.shutdownNow()
                        stopVpnBlocking()
                    }
                }
            } catch (e: Throwable) {
                runCatching { stopVpnBlocking() }
            } finally {
                if (wasOn) {
                    val restore = findKey(restoreId) ?: firstKey()
                    if (restore != null) {
                        val cfg = buildCfg(restore)
                        if (cfg != null) startVpn(cfg)
                    }
                }
                pinging = false
                pingStatus = ""
                runOnUiThread {
                    for (target in targets) {
                        val value = results[target.id] ?: "✕"
                        findKey(target.id)?.put("ping", value)
                        showPing(target.id, value)
                    }
                    save()
                    updateStatus()
                }
            }
        }.start()
    }

    private fun findFreePort(): Int = try {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
    } catch (e: Throwable) {
        19090
    }

    private fun waitClash(port: Int, timeoutMs: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (Main.state.startsWith("Ошибка")) return false
            try {
                val conn = URL("http://127.0.0.1:$port/version").openConnection() as HttpURLConnection
                conn.connectTimeout = 1000
                conn.readTimeout = 1500
                val code = conn.responseCode
                runCatching { conn.disconnect() }
                if (code == 200) return true
            } catch (_: Throwable) {
            }
            try {
                Thread.sleep(150)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return false
    }

    private fun clashDelay(port: Int, tag: String, url: String): String {
        return try {
            val encodedUrl = URLEncoder.encode(url, "UTF-8")
            val encodedTag = URLEncoder.encode(tag, "UTF-8")
            val conn = URL("http://127.0.0.1:$port/proxies/$encodedTag/delay?timeout=8000&url=$encodedUrl").openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 12000
            val code = conn.responseCode
            val body = (if (code == 200) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            runCatching { conn.disconnect() }
            if (code == 200) {
                val delay = JSONObject(body).optInt("delay", 0)
                if (delay > 0) "$delay мс" else "✕"
            } else {
                "✕"
            }
        } catch (e: Throwable) {
            "✕"
        }
    }

    private fun stopVpnBlocking() {
        if (Main.state == "off" && !Main.tunOpen) return
        if (Main.state.startsWith("Ошибка") && !Main.tunOpen) {
            Main.state = "off"
            return
        }
        runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
        waitUntil(10000) { Main.state == "off" && !Main.tunOpen }
        try {
            Thread.sleep(150)
        } catch (_: InterruptedException) {
        }
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (condition()) return true
            try {
                Thread.sleep(100)
            } catch (_: InterruptedException) {
                return false
            }
        }
        return condition()
    }

    // ---- data helpers ----

    private fun ensureSelection() {
        if (selectedId.isNotEmpty() && findKey(selectedId) != null) return
        selectedId = firstKey()?.optString("id") ?: ""
    }

    private fun findKey(id: String): JSONObject? {
        if (id.isEmpty()) return null
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                if (key.optString("id") == id) return key
            }
        }
        return null
    }

    private fun findProfileOfKey(keyId: String): JSONObject? {
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                if (keys.getJSONObject(i).optString("id") == keyId) return profile
            }
        }
        return null
    }

    private fun firstKey(): JSONObject? {
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            if (keys.length() > 0) return keys.getJSONObject(0)
        }
        return null
    }
}
