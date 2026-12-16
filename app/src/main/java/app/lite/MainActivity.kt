package app.lite

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : Activity() {
    private val bg = Color.parseColor("#E9E5E0")
    private val surface = Color.parseColor("#F6F3EF")
    private val soft = Color.parseColor("#DAD4CC")
    private val ink = Color.parseColor("#1A1816")
    private val muted = Color.parseColor("#645E58")
    private val line = Color.parseColor("#D0CAC1")
    private val dotOff = Color.parseColor("#A39C94")
    private val green = Color.parseColor("#17683D")
    private val red = Color.parseColor("#B3342B")
    private val amber = Color.parseColor("#A15C00")
    private val busy = Color.parseColor("#57514B")

    private val medium by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val light by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }

    private val sp by lazy { getSharedPreferences("lite", Context.MODE_PRIVATE) }
    private val store by lazy { Store(this) }
    private val profiles = mutableListOf<JSONObject>()
    private val pingViews = mutableMapOf<String, TextView>()
    private val keyDots = mutableMapOf<String, View>()
    private val collapsedProfiles = mutableSetOf<String>()
    private val shownCount = mutableMapOf<String, Int>()
    private val dnsNames = listOf("Cloudflare 1.1.1.1", "Google 8.8.8.8", "Системный")
    private val stackNames = listOf("gvisor (быстрее)", "system (совместимее)")

    private var selectedId = ""
    private var expandedId = ""
    private var pingUrl = "https://ifconfig.me/ip"
    private var dnsMode = 0
    private var ruDirect = true
    private var mtu = 1400
    private var stack = "gvisor"
    private var autoStart = false
    private var sortMode = 0
    private var query = ""
    private var allowedApps: Set<String> = emptySet()
    private var lastButtonState: String? = null
    private var pendingAction: (() -> Unit)? = null

    @Volatile private var pinging = false

    @Volatile private var pingStatus = ""

    private lateinit var listContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var connectBtn: TextView
    private lateinit var searchRow: LinearLayout
    private lateinit var searchInput: EditText

    private data class PingTarget(val id: String, val name: String, val link: String)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setBackgroundDrawable(ColorDrawable(bg))
        window.statusBarColor = bg
        window.navigationBarColor = bg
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

    private fun dpF(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    private fun roundBg(color: Int, radius: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dpF(1.5f), strokeColor)
        }

    // Точка-индикатор: залитая или кольцо, без текстовых символов ●/○.
    private fun dotBg(filled: Boolean, color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        if (filled) {
            setColor(color)
        } else {
            setColor(Color.TRANSPARENT)
            setStroke(dpF(1.5f), color)
        }
    }

    private fun dot(filled: Boolean, color: Int): View = View(this).apply { background = dotBg(filled, color) }

    private fun ripple(): RippleDrawable = RippleDrawable(ColorStateList.valueOf(0x22000000), null, null)

    private fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(roundBg(surface, 20))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ink)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(muted)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(ink)
    }

    private fun confirm(message: String, onYes: () -> Unit) {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Вы уверены?")
            .setMessage(message)
            .setPositiveButton("Удалить") { _, _ -> onYes() }
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
    }

    private fun toast(message: String) {
        runOnUiThread {
            if (!isFinishing) Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    // ---- интерфейс ----

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(14), dp(8), dp(4))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "Cazus VPN"
            textSize = 22f
            setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD
        }
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, 0)
        }
        statusDot = dot(true, muted)
        statusRow.addView(
            statusDot,
            LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(6) },
        )
        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(muted)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        statusRow.addView(
            statusText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        titles.addView(title)
        titles.addView(statusRow)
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

        searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), 0, dp(12), dp(10))
            visibility = View.GONE
        }
        searchInput = EditText(this).apply {
            hint = "Поиск"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val value = s?.toString().orEmpty()
                    if (value != query) {
                        query = value
                        renderList()
                    }
                }
            })
        }
        searchRow.addView(searchInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(40)))
        root.addView(searchRow)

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
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val clip = TextView(this).apply {
            text = "+"
            textSize = 28f
            typeface = light
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = roundBg(soft, 18)
            foreground = ripple()
            isClickable = true
            isFocusable = true
            contentDescription = "Добавить ключ"
            setOnClickListener { showAddDialog() }
        }
        bottom.addView(clip, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginEnd = dp(12) })
        connectBtn = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            typeface = medium
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleConnection() }
        }
        bottom.addView(connectBtn, LinearLayout.LayoutParams(0, dp(56), 1f))
        root.addView(bottom)
        setContentView(root)
    }

    // ---- хранение ----

    private fun load() {
        pingUrl = sp.getString("pingUrl", "https://ifconfig.me/ip") ?: "https://ifconfig.me/ip"
        dnsMode = sp.getInt("dns", 0).coerceIn(0, 2)
        ruDirect = sp.getBoolean("ru", true)
        selectedId = sp.getString("selected", "") ?: ""
        mtu = sp.getInt("mtu", 1400).coerceIn(576, 9000)
        stack = if (sp.getString("stack", "gvisor") == "system") "system" else "gvisor"
        autoStart = sp.getBoolean("autostart", false)
        sortMode = sp.getInt("sort", 0).coerceIn(0, 2)
        allowedApps = sp.getStringSet("apps", emptySet())?.toSet() ?: emptySet()
        val collapsed = sp.getStringSet("collapsed", emptySet()) ?: emptySet()
        collapsedProfiles.clear()
        collapsedProfiles.addAll(collapsed)

        // Раньше профили лежали в SharedPreferences — переносим в зашифрованный файл.
        val legacy = sp.getString("profiles", "")
        val raw = store.load() ?: legacy
        if (!raw.isNullOrBlank()) runCatching {
            val arr = JSONArray(raw)
            profiles.clear()
            for (i in 0 until arr.length()) profiles.add(arr.getJSONObject(i))
        }
        if (!legacy.isNullOrBlank()) {
            store.save(raw ?: legacy)
            sp.edit().remove("profiles").apply()
        }
        ensureSelection()
    }

    private fun save() {
        val arr = JSONArray()
        profiles.forEach { arr.put(it) }
        store.save(arr.toString())
        sp.edit().putString("selected", selectedId).apply()
    }

    private fun saveCollapsed() {
        sp.edit().putStringSet("collapsed", collapsedProfiles.toSet()).apply()
    }

    // ---- список ----

    private fun pingColor(value: String): Int = when {
        value.startsWith("✕") -> red
        value.endsWith("мс") -> {
            val ms = value.dropLast(3).trim().toIntOrNull() ?: 0
            if (ms >= 300) amber else green
        }
        else -> muted
    }

    private fun showPing(id: String, value: String) {
        val view = pingViews[id] ?: return
        view.text = value
        view.setTextColor(pingColor(value))
    }

    private fun pingWeight(value: String): Int = when {
        value.endsWith("мс") -> value.dropLast(3).trim().toIntOrNull() ?: Int.MAX_VALUE - 1
        value.startsWith("✕") -> Int.MAX_VALUE
        else -> Int.MAX_VALUE - 2
    }

    private fun matches(key: JSONObject, q: String): Boolean =
        key.optString("name").lowercase().contains(q) || key.optString("link").lowercase().contains(q)

    private fun orderedKeys(keys: JSONArray): MutableList<JSONObject> {
        val list = mutableListOf<JSONObject>()
        for (i in 0 until keys.length()) list.add(keys.getJSONObject(i))
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) list else list.filter { matches(it, q) }.toMutableList()
        when (sortMode) {
            1 -> filtered.sortBy { pingWeight(it.optString("ping")) }
            2 -> filtered.sortBy { it.optString("name").lowercase() }
        }
        return filtered
    }

    private fun isStale(profile: JSONObject): Boolean {
        val source = profile.optString("source")
        if (!source.startsWith("http://") && !source.startsWith("https://")) return false
        val at = profile.optLong("updatedAt", 0L)
        if (at <= 0L) return true
        return System.currentTimeMillis() - at > 7L * 24 * 60 * 60 * 1000
    }

    private fun renderList() {
        listContainer.removeAllViews()
        pingViews.clear()
        keyDots.clear()
        val hasKeys = profiles.any { (it.optJSONArray("keys")?.length() ?: 0) > 0 }
        searchRow.visibility = if (hasKeys) View.VISIBLE else View.GONE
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
                text = "Нажмите + внизу, чтобы вставить ключ\nили ссылку на профиль"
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

        val searching = query.trim().isNotEmpty()
        var visible = 0
        var first = true
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            if (keys.length() == 0) continue
            val pid = profile.optString("id")
            val items = orderedKeys(keys)
            if (items.isEmpty()) continue
            visible += items.size

            val collapsed = !searching && pid in collapsedProfiles
            listContainer.addView(profileHeader(profile, pid, items.size, collapsed, first))
            first = false
            if (collapsed) continue

            val shown = if (searching) items.size else minOf(shownCount[pid] ?: PAGE_SIZE, items.size)
            for (i in 0 until shown) addKeyRow(items[i])
            if (shown < items.size) {
                val rest = items.size - shown
                listContainer.addView(
                    softButton("Показать ещё ($rest)").apply {
                        setOnClickListener {
                            shownCount[pid] = shown + PAGE_SIZE
                            renderList()
                        }
                    },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        .apply { topMargin = dp(8) },
                )
            }
        }

        if (visible == 0) {
            val empty = TextView(this).apply {
                text = "Ничего не найдено"
                textSize = 14f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(60), 0, 0)
            }
            listContainer.addView(empty)
        }
    }

    private fun profileHeader(
        profile: JSONObject,
        pid: String,
        count: Int,
        collapsed: Boolean,
        first: Boolean,
    ): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(if (first) 8 else 24), dp(8), dp(4))
            foreground = ripple()
            setOnClickListener {
                if (pid in collapsedProfiles) collapsedProfiles.remove(pid) else collapsedProfiles.add(pid)
                saveCollapsed()
                renderList()
            }
        }
        val name = TextView(this).apply {
            text = profile.optString("name", "Профиль").uppercase()
            textSize = 11f
            typeface = medium
            setTextColor(muted)
            letterSpacing = 0.1f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val info = TextView(this).apply {
            text = "· $count" + if (isStale(profile)) " · обновите" else ""
            textSize = 11f
            typeface = medium
            setTextColor(if (isStale(profile)) amber else muted)
            maxLines = 1
        }
        val chevron = TextView(this).apply {
            text = if (collapsed) "▸" else "▾"
            textSize = 12f
            setTextColor(muted)
            setPadding(dp(6), 0, 0, 0)
        }
        header.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(info)
        header.addView(chevron)
        return header
    }

    private fun addKeyRow(key: JSONObject) {
        val keyId = key.optString("id")
        val selected = keyId == selectedId
        val failed = key.optString("ping").startsWith("✕")
        // Выбранный ключ — карточка: строка и раскрытые действия в одном фоне.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (selected) {
                background = roundBg(surface, 12)
                setPadding(0, dp(2), 0, dp(2))
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(2), dp(4))
            minimumHeight = dp(52)
            foreground = ripple()
            setOnClickListener { selectKey(keyId) }
            setOnLongClickListener {
                copyLink(key)
                true
            }
        }
        val marker = dot(selected, if (selected) ink else dotOff)
        keyDots[keyId] = marker
        val name = TextView(this).apply {
            text = key.optString("name", "Ключ")
            textSize = 16f
            setTextColor(if (failed) muted else ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = if (selected) medium else Typeface.DEFAULT
        }
        val ping = key.optString("ping")
        val pingView = TextView(this).apply {
            text = ping
            textSize = 12f
            typeface = medium
            fontFeatureSettings = "tnum"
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
            isClickable = true
            isFocusable = true
            foreground = ripple()
            setOnClickListener {
                expandedId = if (expandedId == keyId) "" else keyId
                renderList()
            }
        }
        row.addView(
            marker,
            LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginStart = dp(4)
                marginEnd = dp(12)
            },
        )
        row.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(pingView)
        row.addView(more, LinearLayout.LayoutParams(dp(44), dp(44)))
        card.addView(
            row,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )

        if (expandedId == keyId) {
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(26), 0, dp(10), dp(10))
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
            refreshRow.addView(
                softButton("Копировать").apply {
                    setOnClickListener { copyLink(key) }
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { marginStart = dp(8) },
            )
            actions.addView(
                refreshRow,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
            val at = key.optLong("pingAt", 0L)
            if (at > 0L) {
                val stamp = TextView(this).apply {
                    text = "Проверено " + SimpleDateFormat("HH:mm dd.MM", Locale.getDefault()).format(Date(at))
                    textSize = 11f
                    setTextColor(muted)
                    setPadding(0, dp(6), 0, 0)
                }
                actions.addView(stamp)
            }
            card.addView(
                actions,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }

        listContainer.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(1) },
        )
        // У выбранного ключа разделитель не нужен: он и так отделён фоном.
        if (!selected) {
            val divider = View(this).apply { setBackgroundColor(line) }
            listContainer.addView(
                divider,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    marginStart = dp(30)
                    marginEnd = dp(8)
                },
            )
        }
    }

    private fun softButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        typeface = medium
        setTextColor(ink)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        minHeight = dp(36)
        background = roundBg(soft, 12)
        foreground = ripple()
        isClickable = true
        isFocusable = true
    }

    private fun darkButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = medium
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        background = roundBg(ink, 12)
        foreground = ripple()
        isClickable = true
        isFocusable = true
    }

    private fun updateStatus() {
        if (!::statusText.isInitialized || !::connectBtn.isInitialized || !::statusDot.isInitialized) return
        val state = Main.state
        val selectedName = findKey(selectedId)?.optString("name").orEmpty()
        val dots = ".".repeat(((SystemClock.elapsedRealtime() / 500) % 3).toInt())
        statusText.text = when {
            pinging -> pingStatus.ifEmpty { "Пинг…" }
            state == "on" -> if (selectedName.isNotEmpty()) "Подключено · $selectedName" else "Подключено"
            state == "connecting" -> "Подключение$dots"
            state == "off" -> "Выключено"
            else -> state
        }
        val tone = when {
            pinging -> muted
            state == "on" -> green
            state.startsWith("Ошибка") -> red
            state == "connecting" -> busy
            else -> muted
        }
        statusText.setTextColor(tone)
        statusDot.background = dotBg(true, tone)

        val buttonState = when {
            state == "on" -> "on"
            state == "connecting" -> "connecting"
            else -> "off"
        }
        if (lastButtonState != buttonState) {
            lastButtonState = buttonState
            when (buttonState) {
                "on" -> {
                    connectBtn.text = "Отключить"
                    connectBtn.background = roundBg(soft, 18, green)
                    connectBtn.setTextColor(ink)
                }
                "connecting" -> {
                    connectBtn.text = "Подключение$dots"
                    connectBtn.background = roundBg(busy, 18)
                    connectBtn.setTextColor(Color.WHITE)
                }
                else -> {
                    connectBtn.text = "Подключить"
                    connectBtn.background = roundBg(ink, 18)
                    connectBtn.setTextColor(Color.WHITE)
                }
            }
        } else if (buttonState == "connecting") {
            connectBtn.text = "Подключение$dots"
        }

        // Точка выбранного ключа становится зелёной, когда туннель поднят.
        keyDots[selectedId]?.background = dotBg(true, if (buttonState == "on") green else ink)
    }

    // ---- меню ----

    private fun showOverflow(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Пинг всех ключей")
        popup.menu.add(0, 2, 1, "Обновить все профили")
        val sort = popup.menu.addSubMenu(0, 100, 2, "Сортировка")
        sort.add(0, 101, 0, "По умолчанию")
        sort.add(0, 102, 1, "По пингу")
        sort.add(0, 103, 2, "По имени")
        popup.menu.add(0, 3, 3, "Удалить ключи с ✕")
        popup.menu.add(0, 4, 4, "Удалить ключ")
        popup.menu.add(0, 5, 5, "Удалить профиль")
        popup.menu.add(0, 6, 6, "Экспорт профилей")
        popup.menu.add(0, 7, 7, "Импорт профилей")
        popup.menu.add(0, 8, 8, "Настройки")
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> pingAll()
                2 -> refreshAllProfiles()
                3 -> confirmDeleteFailed()
                4 -> confirmDeleteKey()
                5 -> confirmDeleteProfile()
                6 -> exportProfiles()
                7 -> importProfiles()
                8 -> showSettings()
                101 -> setSort(0)
                102 -> setSort(1)
                103 -> setSort(2)
            }
            true
        }
        popup.show()
    }

    private fun setSort(mode: Int) {
        sortMode = mode
        sp.edit().putInt("sort", mode).apply()
        renderList()
        toast(
            when (mode) {
                1 -> "Сортировка: по пингу"
                2 -> "Сортировка: по имени"
                else -> "Сортировка: по умолчанию"
            },
        )
    }

    // ---- настройки ----

    private fun showSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(8))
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
            textSize = 15f
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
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
        box.addView(label("MTU (576–9000)"))
        val mtuInput = EditText(this).apply {
            setText(mtu.toString())
            textSize = 15f
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        box.addView(mtuInput, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        box.addView(label("Стек TUN"))
        val stackSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, stackNames)
            setSelection(if (stack == "system") 1 else 0)
        }
        box.addView(stackSpin, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        val auto = CheckBox(this).apply {
            text = "Включать VPN после перезагрузки"
            textSize = 14f
            setTextColor(ink)
            isChecked = autoStart
            setPadding(0, dp(10), 0, 0)
        }
        box.addView(auto)
        box.addView(
            softButton("Приложения через VPN").apply {
                setTextColor(ink)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener { showAppPicker() }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) },
        )
        val appsInfo = TextView(this).apply {
            text = if (allowedApps.isEmpty()) "Сейчас: все приложения" else "Сейчас: ${allowedApps.size} прил."
            textSize = 11f
            setTextColor(muted)
            setPadding(0, dp(6), 0, 0)
        }
        box.addView(appsInfo)

        val scroll = ScrollView(this).apply { addView(box) }
        val settingsDialog = AlertDialog.Builder(this)
            .setTitle("Настройки")
            .setView(scroll)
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
                mtu = mtuInput.text.toString().toIntOrNull()?.coerceIn(576, 9000) ?: mtu
                stack = if (stackSpin.selectedItemPosition == 1) "system" else "gvisor"
                val wasAuto = autoStart
                autoStart = auto.isChecked
                sp.edit()
                    .putInt("dns", dnsMode)
                    .putBoolean("ru", ruDirect)
                    .putInt("mtu", mtu)
                    .putString("stack", stack)
                    .putBoolean("autostart", autoStart)
                    .apply()
                if (wasAuto != autoStart) {
                    toast(if (autoStart) "VPN будет включаться после перезагрузки" else "Автозапуск выключен")
                }
                if (Main.state == "on" || Main.state == "connecting") {
                    toast("Переподключите VPN, чтобы применить настройки")
                }
            }
            .setNegativeButton("Отмена", null)
            .create()
        settingsDialog.show()
        styleDialog(settingsDialog)
    }

    private fun showAppPicker() {
        val pm = packageManager
        val apps = runCatching {
            pm.getInstalledApplications(0)
                .filter { it.packageName != packageName && pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { pm.getApplicationLabel(it).toString() to it.packageName }
                .sortedBy { it.first.lowercase() }
        }.getOrDefault(emptyList())
        if (apps.isEmpty()) {
            toast("Не удалось получить список приложений")
            return
        }
        val names = apps.map { it.first }.toTypedArray()
        val checked = BooleanArray(apps.size) { apps[it].second in allowedApps }
        val pickerDialog = AlertDialog.Builder(this)
            .setTitle("Только эти приложения через VPN")
            .setMultiChoiceItems(names, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Сохранить") { _, _ ->
                val set = mutableSetOf<String>()
                for (i in apps.indices) if (checked[i]) set.add(apps[i].second)
                allowedApps = set
                sp.edit().putStringSet("apps", set).apply()
                toast(if (set.isEmpty()) "VPN для всех приложений" else "Приложений в VPN: ${set.size}")
            }
            .setNeutralButton("Все приложения") { _, _ ->
                allowedApps = emptySet()
                sp.edit().putStringSet("apps", emptySet()).apply()
                toast("VPN для всех приложений")
            }
            .setNegativeButton("Отмена", null)
            .create()
        pickerDialog.show()
        styleDialog(pickerDialog)
    }

    // ---- добавление ключа ----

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
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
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
        styleDialog(dialog)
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
                            collapsedProfiles.remove(profile.optString("id"))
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
                collapsedProfiles.remove(profile.optString("id"))
                ensureSelection()
                save()
                renderList()
                toast("Ключ добавлен")
            } else {
                val profile = newProfile(nextProfileName(), text, links)
                profiles.add(profile)
                collapsedProfiles.remove(profile.optString("id"))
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
            .put("updatedAt", System.currentTimeMillis())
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

    // ---- обновление профилей ----

    private fun applyRefresh(profile: JSONObject, links: List<String>) {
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
            val cfg = runCatching { Parser.link(link) }.getOrNull() ?: continue
            val old = oldByLink[link]
            if (old != null) {
                old.put("name", displayName(cfg, link))
                fresh.put(old)
            } else {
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
        profile.put("updatedAt", System.currentTimeMillis())
    }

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
                        applyRefresh(profile, links)
                        ensureSelection()
                        save()
                        renderList()
                        toast("Обновлено: ${profile.optJSONArray("keys")?.length() ?: 0} ключ(ей)")
                    }
                }.onFailure {
                    toast("Ошибка обновления: ${it.message ?: "сеть"}")
                }
            }
        }.start()
    }

    private fun refreshAllProfiles() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val targets = profiles.filter {
            val s = it.optString("source")
            (s.startsWith("http://") || s.startsWith("https://")) && (it.optJSONArray("keys")?.length() ?: 0) > 0
        }
        if (targets.isEmpty()) {
            toast("Нет профилей по ссылке")
            return
        }
        toast("Обновление профилей…")
        Thread {
            val fetched = mutableListOf<Pair<JSONObject, List<String>>>()
            var failed = 0
            for (profile in targets) {
                val source = profile.optString("source")
                val links = runCatching { Parser.links(Parser.fetch(source)) }.getOrDefault(emptyList())
                if (links.isEmpty()) failed++ else fetched.add(profile to links)
            }
            runOnUiThread {
                var added = 0
                for ((profile, links) in fetched) {
                    val before = profile.optJSONArray("keys")?.length() ?: 0
                    applyRefresh(profile, links)
                    val after = profile.optJSONArray("keys")?.length() ?: 0
                    if (after > before) added += after - before
                }
                ensureSelection()
                save()
                renderList()
                toast(
                    when {
                        fetched.isEmpty() -> "Не удалось обновить"
                        failed > 0 -> "Обновлено: ${fetched.size}, ошибок: $failed, новых: $added"
                        else -> "Обновлено профилей: ${fetched.size}, новых ключей: $added"
                    },
                )
            }
        }.start()
    }

    // ---- удаление ----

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
        confirm("Удалить ключ «${key.optString("name", "Ключ")}»?") { deleteKey(key.optString("id")) }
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

    private fun confirmDeleteFailed() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        var count = 0
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                if (keys.getJSONObject(i).optString("ping").startsWith("✕")) count++
            }
        }
        if (count == 0) {
            toast("Нет ключей с ошибкой пинга")
            return
        }
        confirm("Удалить $count ключ(ей), пинг которых не прошёл?") { deleteFailed() }
    }

    private fun deleteFailed() {
        val removedIds = mutableSetOf<String>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            val fresh = JSONArray()
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                if (key.optString("ping").startsWith("✕")) {
                    removedIds.add(key.optString("id"))
                } else {
                    fresh.put(key)
                }
            }
            profile.put("keys", fresh)
        }
        val emptyProfiles = profiles.filter { (it.optJSONArray("keys")?.length() ?: 0) == 0 }
        profiles.removeAll(emptyProfiles)
        if (selectedId in removedIds) {
            selectedId = firstKey()?.optString("id") ?: ""
            if (Main.state == "on" || Main.state == "connecting") {
                runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
            }
        }
        if (expandedId in removedIds) expandedId = ""
        ensureSelection()
        save()
        renderList()
        toast("Удалено: ${removedIds.size}")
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
        confirm("Удалить профиль «${profile.optString("name", "Профиль")}» и все его ключи?") { deleteProfile(profile) }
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
        collapsedProfiles.remove(profile.optString("id"))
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

    // ---- экспорт / импорт ----

    @Suppress("DEPRECATION")
    private fun exportProfiles() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        if (profiles.isEmpty()) {
            toast("Нет профилей")
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "cazus-profiles.json")
        }
        runCatching { startActivityForResult(intent, REQ_EXPORT) }
            .onFailure { toast("Нет файлового менеджера") }
    }

    @Suppress("DEPRECATION")
    private fun importProfiles() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching { startActivityForResult(intent, REQ_IMPORT) }
            .onFailure { toast("Нет файлового менеджера") }
    }

    private fun writeExport(uri: Uri) {
        val body = JSONObject()
            .put("app", "cazus")
            .put("version", 1)
            .put("exported", System.currentTimeMillis())
            .put("profiles", JSONArray().also { arr -> profiles.forEach { arr.put(it) } })
        val text = body.toString()
        Thread {
            val result = runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: error("нет доступа к файлу")
            }
            runOnUiThread {
                if (result.isSuccess) toast("Профилей сохранено: ${profiles.size}") else toast("Ошибка экспорта")
            }
        }.start()
    }

    private fun readImport(uri: Uri) {
        toast("Чтение файла…")
        Thread {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
                    ?: error("нет доступа к файлу")
            }
            runOnUiThread {
                result.onSuccess { text ->
                    val added = runCatching { mergeImported(text) }.getOrElse {
                        toast("Файл не похож на резервную копию")
                        return@onSuccess
                    }
                    if (added > 0) {
                        ensureSelection()
                        save()
                        renderList()
                        toast("Импортировано ключей: $added")
                    } else {
                        toast("Новых ключей нет")
                    }
                }.onFailure { toast("Ошибка импорта") }
            }
        }.start()
    }

    private fun mergeImported(text: String): Int {
        val trimmed = text.trim()
        val imported = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).optJSONArray("profiles") ?: JSONArray()
        }
        val existing = mutableSetOf<String>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) existing.add(keys.getJSONObject(i).optString("link"))
        }
        var added = 0
        for (i in 0 until imported.length()) {
            val source = imported.optJSONObject(i) ?: continue
            val keys = source.optJSONArray("keys") ?: continue
            var target: JSONObject? = null
            for (j in 0 until keys.length()) {
                val key = keys.optJSONObject(j) ?: continue
                val link = key.optString("link")
                if (link.isEmpty() || !existing.add(link)) continue
                if (target == null) {
                    val name = source.optString("name").ifEmpty { nextProfileName() }
                    val created = JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("name", if (name.endsWith("(импорт)")) name else "$name (импорт)")
                        .put("source", source.optString("source"))
                        .put("updatedAt", System.currentTimeMillis())
                        .put("keys", JSONArray())
                    profiles.add(created)
                    target = created
                }
                val container = target?.optJSONArray("keys") ?: JSONArray()
                container.put(
                    JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("link", link)
                        .put("name", key.optString("name").ifEmpty { displayName(runCatching { Parser.link(link) }.getOrNull(), link) })
                        .put("ping", ""),
                )
                added++
            }
        }
        return added
    }

    // ---- подключение ----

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

    private fun copyLink(key: JSONObject) {
        val link = key.optString("link")
        if (link.isEmpty()) return
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("key", link))
        toast("Ссылка скопирована")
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
        return runCatching { Cfg.build(cfg, ruDirect, dnsMode, mtu, stack) }.getOrNull() ?: run {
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
            startActivityForResult(permission, REQ_VPN)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_VPN -> {
                val action = pendingAction
                pendingAction = null
                if (resultCode == RESULT_OK && action != null) {
                    action()
                } else if (resultCode != RESULT_OK) {
                    toast("Доступ к VPN не выдан")
                }
            }
            REQ_EXPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) writeExport(uri)
            }
            REQ_IMPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) readImport(uri)
            }
        }
    }

    // ---- пинг ----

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
        val total = targets.size
        pingStatus = if (total == 1) "Пинг: ${targets[0].name}…" else "Пинг: 0 из $total…"
        for (target in targets) {
            findKey(target.id)?.put("ping", "…")
            showPing(target.id, "…")
        }
        Thread {
            val results = ConcurrentHashMap<String, String>()
            val done = AtomicInteger(0)
            try {
                stopVpnBlocking()
                val outbounds = mutableListOf<JSONObject>()
                val tagged = mutableListOf<Pair<String, PingTarget>>()
                for ((index, target) in targets.withIndex()) {
                    val obj = runCatching { Parser.link(target.link) }.getOrNull()
                    if (obj == null) {
                        results[target.id] = "✕"
                        done.incrementAndGet()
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
                                val finished = done.incrementAndGet()
                                if (total > 1) pingStatus = "Пинг: $finished из $total…"
                                latch.countDown()
                            }
                        }
                        latch.await(30000, TimeUnit.MILLISECONDS)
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
                val now = System.currentTimeMillis()
                runOnUiThread {
                    for (target in targets) {
                        val value = results[target.id] ?: "✕"
                        findKey(target.id)?.let { key ->
                            key.put("ping", value)
                            key.put("pingAt", now)
                        }
                        showPing(target.id, value)
                    }
                    save()
                    renderList()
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

    // Повторная попытка: Clash API иногда не успевает прогреть соединение.
    private fun clashDelay(port: Int, tag: String, url: String): String {
        var value = clashDelayOnce(port, tag, url)
        if (value == "✕") {
            try {
                Thread.sleep(500)
            } catch (_: InterruptedException) {
                return value
            }
            value = clashDelayOnce(port, tag, url)
        }
        return value
    }

    private fun clashDelayOnce(port: Int, tag: String, url: String): String {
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

    // ---- данные ----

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

    companion object {
        private const val REQ_VPN = 1
        private const val REQ_EXPORT = 10
        private const val REQ_IMPORT = 11
        private const val PAGE_SIZE = 25
    }
}
