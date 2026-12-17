package app.lite

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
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
    // Палитра. Значения — в applyPalette(): на момент создания объекта ресурсы ещё недоступны.
    private var dark = false
    private var bg = 0
    private var surface = 0
    private var selRow = 0
    private var soft = 0
    private var ink = 0
    private var muted = 0
    private var line = 0
    private var softBtn = 0
    private var dotOff = 0
    private var green = 0
    private var red = 0
    private var amber = 0
    private var btn = 0
    private var onBtn = 0
    private var busy = 0
    private var rippleColor = 0

    private fun applyPalette() {
        fun c(s: String) = Color.parseColor(s)
        if (dark) {
            bg = c("#141312")
            surface = c("#201E1C")
            selRow = c("#201E1C")
            soft = c("#302D2A")
            softBtn = c("#302D2A")
            ink = c("#ECE8E3")
            muted = c("#A39D96")
            line = c("#34312E")
            dotOff = c("#5E5953")
            green = c("#4CC08A")
            red = c("#F0766B")
            amber = c("#E0A13A")
            btn = c("#DCD6CF")
            onBtn = c("#141312")
            busy = c("#8C867F")
            rippleColor = 0x22FFFFFF
        } else {
            bg = c("#E9E5E0")
            surface = c("#F6F3EF")
            selRow = c("#D3CDC4")
            soft = c("#DAD4CC")
            softBtn = c("#DAD4CC")
            ink = c("#1A1816")
            muted = c("#645E58")
            line = c("#D0CAC1")
            dotOff = c("#A39C94")
            green = c("#17683D")
            red = c("#B3342B")
            amber = c("#A15C00")
            btn = c("#1A1816")
            onBtn = c("#F6F3EF")
            busy = c("#57514B")
            rippleColor = 0x22000000
        }
    }

    private val medium by lazy { Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val light by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }

    private val sp by lazy { getSharedPreferences("lite", Context.MODE_PRIVATE) }
    private val store by lazy { Store(this) }
    private val profiles: MutableList<JSONObject> get() = Data.profiles
    private class KeyRowView(
        val card: LinearLayout,
        val marker: View,
        val name: TextView,
        val actions: LinearLayout,
        val divider: View,
    )
    private val keyRowViews = HashMap<String, KeyRowView>()

    // Адаптер для окна «Перенести…»: строки профилей и ключей, переиспользование View.
    private inner class MoveAdapter : BaseAdapter() {
        var rows: MutableList<Pair<JSONObject?, JSONObject?>> = mutableListOf()
        var destId = ""
        var expandedPid = ""
        var checkedIds: Set<String> = emptySet()
        var onDest: ((String) -> Unit)? = null
        var onExpand: ((String) -> Unit)? = null
        var onCheck: ((String, Boolean) -> Unit)? = null

        override fun getCount(): Int = rows.size

        override fun getItem(position: Int): Any = rows[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getViewTypeCount(): Int = 2

        override fun getItemViewType(position: Int): Int = if (rows[position].second == null) 0 else 1

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            val profile = row.first
            val key = row.second
            return if (profile != null) {
                val pid = profile.optString("id")
                val view = (convertView as? LinearLayout) ?: LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                    addView(
                        RadioButton(this@MainActivity),
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                    addView(
                        TextView(this@MainActivity),
                        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
                    )
                    addView(
                        TextView(this@MainActivity),
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ),
                    )
                }
                val rb = view.getChildAt(0) as RadioButton
                val title = view.getChildAt(1) as TextView
                val expand = view.getChildAt(2) as TextView
                rb.buttonTintList = ColorStateList.valueOf(ink)
                rb.isChecked = pid == destId
                rb.setOnClickListener { onDest?.invoke(pid) }
                title.text = "${profile.optString("name", "Профиль")} · ${profile.optJSONArray("keys")?.length() ?: 0}"
                title.textSize = 15f
                title.typeface = medium
                title.setTextColor(ink)
                title.maxLines = 1
                title.ellipsize = TextUtils.TruncateAt.END
                title.setOnClickListener { onDest?.invoke(pid) }
                expand.text = if (expandedPid == pid) "▾" else "▸"
                expand.textSize = 18f
                expand.setTextColor(ink)
                expand.gravity = Gravity.CENTER
                expand.setPadding(dp(12), dp(4), dp(12), dp(4))
                expand.setOnClickListener { onExpand?.invoke(pid) }
                view
            } else {
                val k = key ?: return View(this@MainActivity)
                val id = k.optString("id")
                val cb = (convertView as? CheckBox) ?: CheckBox(this@MainActivity)
                cb.setOnCheckedChangeListener(null)
                cb.textSize = 14f
                cb.setTextColor(ink)
                cb.buttonTintList = ColorStateList.valueOf(ink)
                val pingText = k.optString("ping")
                cb.text = k.optString("name", "Ключ") + if (pingText.isNotEmpty()) "  ·  $pingText" else ""
                cb.isChecked = id in checkedIds
                cb.setPadding(dp(36), dp(6), dp(4), dp(6))
                cb.setOnCheckedChangeListener { _, isChecked -> onCheck?.invoke(id, isChecked) }
                cb
            }
        }
    }
    private val pingViews = mutableMapOf<String, TextView>()
    private val keyDots = mutableMapOf<String, View>()
    private val collapsedProfiles = mutableSetOf<String>()
    private val shownCount = mutableMapOf<String, Int>()
    private val dnsNames = listOf("Cloudflare 1.1.1.1", "Google 8.8.8.8", "Системный")
    private val stackNames = listOf("gvisor (быстрее)", "system (совместимее)")
    private val strategyValues = listOf("ipv4_only", "prefer_ipv4", "prefer_ipv6", "ipv6_only")
    private val strategyNames = listOf("Только IPv4", "Сначала IPv4", "Сначала IPv6", "Только IPv6")
    private val logValues = listOf("warn", "info", "debug", "error")
    private val logNames = listOf("warn — только проблемы", "info — обычный", "debug — подробный", "error — только ошибки")
    private val subAutoNames = listOf("Выкл", "При запуске", "Раз в час", "Своё время", "Раз в 12 часов", "Раз в сутки")

    private var selectedId = ""
    private var expandedId = ""
    private var dnsMode = 0
    private var ruDirect = true
    private var mtu = 1400
    private var stack = "gvisor"
    private var autoStart = false
    private var sortMode = 0
    private var themeMode = 0
    private var query = ""
    private var logLevel = "warn"
    private var dnsStrategy = "ipv4_only"
    private var blockIpv6 = false
    private var autoDetect = true
    private var localDirect = true
    private var routeDirect: List<String> = emptyList()
    private var routeProxy: List<String> = emptyList()
    private var subAuto = 0
    private var subAutoMin = 60
    private var sniff = false
    private var reloadOnNet = true
    private var pingTimeout = 3000
    private var pingThreads = 8
    private var pingOnStart = false
    private var failover = false
    private var allowedApps: Set<String> = emptySet()
    private var dualInternet = ""
    private var dualWhite = ""
    private var lastButtonState: String? = null
    private var pendingAction: (() -> Unit)? = null
    private var qrToSave = ""

    private val uiHandler = Handler(Looper.getMainLooper())

    // Список рисуется порциями: сначала первая, остальные — по кадрам.
    private var renderGen = 0

    private var saveScheduled = false
    private val saveRunnable = Runnable { flushSaveNow() }

    // Поиск запускается не на каждую букву, а через короткую паузу.
    private val searchRunnable = Runnable { renderList() }

    // Индекс id → ключ/профиль: поиск за O(1) вместо перебора всех ключей.
    private val keyById = HashMap<String, JSONObject>()
    private val profileByKeyId = HashMap<String, JSONObject>()
    private var indexValid = false

    // Кэш нижнего регистра для поиска по ключам.
    private val lowerCache = HashMap<String, Pair<String, String>>()

    // Кэш DNS: хост → адрес, чтобы в пинг не попадало время резолва.
    private val dnsCache = ConcurrentHashMap<String, Resolved>()

    // Тикер статуса: работает, только пока идёт «Подключение…» или пинг.
    private var tickerRunning = false
    private val ticker = object : Runnable {
        override fun run() {
            updateStatus()
            if (needsTicker()) {
                statusText.postDelayed(this, 500)
            } else {
                tickerRunning = false
            }
        }
    }
    private var lastStatusTone = Int.MIN_VALUE
    private var lastSelectedDotColor = Int.MIN_VALUE

    // Автопереключение ключа, если активный перестал отвечать.
    private var failoverBusy = false
    private var failoverFails = 0
    private val failoverRunnable = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            if (!failover || pinging || !Data.loaded || Main.state != "on") {
                failoverFails = 0
                uiHandler.postDelayed(this, 5000)
                return
            }
            if (failoverBusy) {
                uiHandler.postDelayed(this, 5000)
                return
            }
            val key = findKey(selectedId)
            val parsed = key?.let { k -> runCatching { Parser.link(k.optString("link")) }.getOrNull() }
            val host = parsed?.optString("server").orEmpty()
            val port = parsed?.optInt("server_port", 0) ?: 0
            if (host.isEmpty() || port <= 0) {
                uiHandler.postDelayed(this, 15000)
                return
            }
            failoverBusy = true
            Thread {
                dnsCache.remove(host)
                val value = tcpPingHost(host, port, 2500)
                uiHandler.post {
                    failoverBusy = false
                    if (isFinishing || isDestroyed) return@post
                    if (!failover || pinging || Main.state != "on") {
                        failoverFails = 0
                    } else if (value == "✕") {
                        failoverFails++
                        if (failoverFails >= 2) {
                            failoverFails = 0
                            switchToWorkingKey()
                        }
                    } else {
                        failoverFails = 0
                    }
                }
            }.start()
            uiHandler.postDelayed(this, 15000)
        }
    }

    private data class Resolved(val address: InetAddress, val at: Long)

    // Сохранение уходит в отдельный поток: при больших профилях не подвешивает UI.
    private val saveLock = Any()
    private val savePool = Executors.newSingleThreadExecutor()
    @Volatile private var pendingSave: String? = null
    @Volatile private var saveRunning = false

    // Иконки приложений грузятся лениво, по мере показа строк.
    private val iconCache = ConcurrentHashMap<String, Bitmap>()
    private val iconPending = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val iconPool = Executors.newFixedThreadPool(3)
    private var iconRefreshScheduled = false

    @Volatile private var pinging = false
    @Volatile private var pingCancelled = false

    @Volatile private var pingStatus = ""

    private lateinit var listContainer: LinearLayout
    private lateinit var listScroll: ScrollView
    private var pendingScrollY = 0
    private lateinit var pingBanner: LinearLayout
    private lateinit var pingBannerText: TextView
    private lateinit var statusText: TextView
    private lateinit var statusDot: View
    private lateinit var connectBtn: TextView
    private lateinit var searchRow: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var searchClear: TextView

    private data class PingTarget(val id: String, val name: String, val link: String)

    override fun onCreate(state: Bundle?) {
        val mode = getSharedPreferences("lite", Context.MODE_PRIVATE).getInt("theme", 0)
        dark = when (mode) {
            1 -> false
            2 -> true
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        setTheme(
            if (dark) {
                android.R.style.Theme_Material_NoActionBar
            } else {
                android.R.style.Theme_Material_Light_NoActionBar
            },
        )
        super.onCreate(state)
        applyPalette()
        window.setBackgroundDrawable(ColorDrawable(bg))
        window.statusBarColor = bg
        window.navigationBarColor = bg
        var flags = 0
        if (!dark) {
            flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            if (Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = flags
        loadPrefs()
        buildUi()
        updateStatus()
        loadData()
    }

    // «Назад»: сначала очищаем поиск и сворачиваем все профили, только потом выходим.
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (query.isNotEmpty() || (::searchInput.isInitialized && searchInput.text?.isNotEmpty() == true)) {
            searchInput.setText("")
            query = ""
            uiHandler.removeCallbacks(searchRunnable)
            renderList()
            return
        }
        val anyOpen = profiles.any {
            val n = it.optJSONArray("keys")?.length() ?: 0
            n > 0 && it.optString("id") !in collapsedProfiles
        }
        if (anyOpen || expandedId.isNotEmpty()) {
            for (profile in profiles) {
                if ((profile.optJSONArray("keys")?.length() ?: 0) > 0) {
                    collapsedProfiles.add(profile.optString("id"))
                }
            }
            expandedId = ""
            saveCollapsed()
            renderList()
            return
        }
        super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        // Сервис сообщает о смене состояния (подключено/ошибка) через Main.listener.
        Main.listener = { if (!isFinishing) updateStatus() }
        updateStatus()
        uiHandler.removeCallbacks(failoverRunnable)
        uiHandler.postDelayed(failoverRunnable, 5000)
        maybeAutoUpdate(true)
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

    // Прозрачная «коробка» профиля с рамкой 1dp.
    private fun boxBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(16).toFloat()
        setColor(Color.TRANSPARENT)
        setStroke(dp(1), color)
    }

    // Раскладывает кнопки потоком: слева направо, с переносом на новую строку.
    private inner class FlowLayout(context: Context) : ViewGroup(context) {
        private val hGap = dp(8)
        private val vGap = dp(6)

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = View.MeasureSpec.getSize(widthMeasureSpec)
            var x = 0
            var y = 0
            var rowH = 0
            var maxW = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == View.GONE) continue
                child.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                )
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > width) {
                    x = 0
                    y += rowH + vGap
                    rowH = 0
                }
                x += cw + hGap
                if (ch > rowH) rowH = ch
                if (x - hGap > maxW) maxW = x - hGap
            }
            val totalH = if (childCount == 0) 0 else y + rowH
            setMeasuredDimension(
                View.resolveSize(maxW, widthMeasureSpec),
                View.resolveSize(totalH, heightMeasureSpec),
            )
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val width = r - l
            var x = 0
            var y = 0
            var rowH = 0
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                if (child.visibility == View.GONE) continue
                val cw = child.measuredWidth
                val ch = child.measuredHeight
                if (x > 0 && x + cw > width) {
                    x = 0
                    y += rowH + vGap
                    rowH = 0
                }
                child.layout(x, y, x + cw, y + ch)
                x += cw + hGap
                if (ch > rowH) rowH = ch
            }
        }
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

    private fun ripple(): RippleDrawable = RippleDrawable(ColorStateList.valueOf(rippleColor), null, null)

    private fun styleDialog(dialog: AlertDialog) {
        dialog.window?.setBackgroundDrawable(roundBg(surface, 20))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ink)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(muted)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(ink)
    }

    private fun confirm(message: String, positive: String = "Удалить", onYes: () -> Unit) {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Вы уверены?")
            .setMessage(message)
            .setPositiveButton(positive) { _, _ -> onYes() }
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
            setPadding(dp(20), dp(14), dp(16), dp(4))
        }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "Казус"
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
        val settingsBtn = TextView(this).apply {
            text = "Настройки"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            minimumHeight = dp(44)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isClickable = true
            isFocusable = true
            setOnClickListener { showSettings() }
        }
        top.addView(titles, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(settingsBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(top)

        searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), 0, dp(16), dp(10))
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
                    if (::searchClear.isInitialized) {
                        searchClear.visibility = if (value.isEmpty()) View.GONE else View.VISIBLE
                    }
                    if (value == query) return
                    query = value
                    uiHandler.removeCallbacks(searchRunnable)
                    uiHandler.postDelayed(searchRunnable, 180)
                }
            })
        }
        searchRow.addView(searchInput, LinearLayout.LayoutParams(0, dp(40), 1f))
        searchClear = TextView(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, 0, 0)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            setOnClickListener {
                searchInput.setText("")
                query = ""
                uiHandler.removeCallbacks(searchRunnable)
                renderList()
            }
        }
        searchRow.addView(searchClear, LinearLayout.LayoutParams(dp(36), dp(40)))
        root.addView(searchRow)

        // Заметный прогресс пинга с кнопкой «Отмена».
        pingBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(8), dp(10))
            background = roundBg(soft, 12)
            visibility = View.GONE
        }
        pingBannerText = TextView(this).apply {
            textSize = 14f
            typeface = medium
            setTextColor(ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        pingBanner.addView(
            pingBannerText,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        val cancelPingBtn = TextView(this).apply {
            text = "Отмена"
            textSize = 14f
            typeface = medium
            setTextColor(red)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = roundBg(surface, 12)
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setOnClickListener { cancelPing() }
        }
        pingBanner.addView(
            cancelPingBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        root.addView(
            pingBanner,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply {
                    marginStart = dp(12)
                    marginEnd = dp(12)
                    bottomMargin = dp(8)
                },
        )

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        listScroll = scroll
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(16))
        }
        scroll.addView(
            listContainer,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT),
        )
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // Плавное затухание списка над нижней панелью.
        root.addView(
            View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.TRANSPARENT, bg),
                )
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(24)),
        )

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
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

    private fun loadPrefs() {
        dnsMode = sp.getInt("dns", 0).coerceIn(0, 2)
        ruDirect = sp.getBoolean("ru", true)
        selectedId = sp.getString("selected", "") ?: ""
        mtu = sp.getInt("mtu", 1400).coerceIn(576, 9000)
        stack = if (sp.getString("stack", "gvisor") == "system") "system" else "gvisor"
        autoStart = sp.getBoolean("autostart", false)
        sortMode = sp.getInt("sort", 0).coerceIn(0, 2)
        themeMode = sp.getInt("theme", 0).coerceIn(0, 2)
        logLevel = sp.getString("log", "warn") ?: "warn"
        dnsStrategy = sp.getString("dnsStrategy", "ipv4_only") ?: "ipv4_only"
        blockIpv6 = sp.getBoolean("blockIpv6", false)
        autoDetect = sp.getBoolean("autoDetect", true)
        localDirect = sp.getBoolean("localDirect", true)
        routeDirect = (sp.getStringSet("routeDirect", emptySet()) ?: emptySet()).sorted()
        routeProxy = (sp.getStringSet("routeProxy", emptySet()) ?: emptySet()).sorted()
        subAuto = sp.getInt("subAuto", 0).coerceIn(0, subAutoNames.size - 1)
        subAutoMin = sp.getInt("subAutoMin", 60).coerceIn(5, 10080)
        sniff = sp.getBoolean("sniff", false)
        reloadOnNet = sp.getBoolean("reloadOnNet", true)
        failover = sp.getBoolean("failover", false)
        pingTimeout = sp.getInt("pingTimeout", 3000).coerceIn(500, 15000)
        pingThreads = sp.getInt("pingThreads", 8).coerceIn(1, 32)
        pingOnStart = sp.getBoolean("pingOnStart", false)
        allowedApps = sp.getStringSet("apps", emptySet())?.toSet() ?: emptySet()
        dualInternet = sp.getString("dualInternet", DEFAULT_DUAL_INTERNET) ?: ""
        dualWhite = sp.getString("dualWhite", DEFAULT_DUAL_WHITE) ?: ""
        val collapsed = sp.getStringSet("collapsed", emptySet()) ?: emptySet()
        collapsedProfiles.clear()
        collapsedProfiles.addAll(collapsed)
    }

    // Профили читаются один раз за процесс: при смене темы Activity пересоздаётся,
    // но список уже в памяти, поэтому экран появляется мгновенно.
    private fun loadData() {
        val coldStart = !Data.loaded
        if (!coldStart) {
            invalidateIndex()
            ensureSelection()
            renderList()
            updateStatus()
            return
        }
        listContainer.removeAllViews()
        listContainer.addView(
            TextView(this).apply {
                text = "Загрузка…"
                textSize = 14f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(60), 0, 60)
            },
        )
        Thread {
            // Раньше профили лежали в SharedPreferences — переносим в зашифрованный файл.
            val legacy = sp.getString("profiles", "")
            val raw = store.load() ?: legacy
            val list = mutableListOf<JSONObject>()
            if (!raw.isNullOrBlank()) {
                runCatching {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) list.add(arr.getJSONObject(i))
                }
            }
            if (!legacy.isNullOrBlank()) {
                store.save(raw ?: legacy)
                sp.edit().remove("profiles").apply()
            }
            Data.setLoaded(list)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                invalidateIndex()
                ensureSelection()
                renderList()
                updateStatus()
                maybeAutoUpdate(false)
                if (pingOnStart) {
                    connectBtn.postDelayed({ if (!isFinishing && Data.loaded && firstKey() != null) pingAll() }, 1500)
                }
            }
        }.start()
    }

    // Сохранение склеивается: серия быстрых действий пишется один раз через 300 мс.
    private fun save() {
        invalidateIndex()
        if (saveScheduled) return
        saveScheduled = true
        uiHandler.postDelayed(saveRunnable, 300)
    }

    private fun flushSaveNow() {
        uiHandler.removeCallbacks(saveRunnable)
        saveScheduled = false
        val arr = JSONArray()
        profiles.forEach { arr.put(it) }
        val text = arr.toString()
        sp.edit().putString("selected", selectedId).apply()
        synchronized(saveLock) {
            pendingSave = text
            if (!saveRunning) {
                saveRunning = true
                savePool.execute { writerLoop() }
            }
        }
    }

    private fun writerLoop() {
        while (true) {
            val text = synchronized(saveLock) {
                val next = pendingSave
                if (next == null) {
                    saveRunning = false
                } else {
                    pendingSave = null
                }
                next
            } ?: return
            runCatching { store.save(text) }
        }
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
        value.endsWith("мс") -> value.dropLast(3).trim().toIntOrNull() ?: Int.MAX_VALUE - 3
        // «…» и пусто — между рабочими и нерабочими.
        else -> if (value.startsWith("✕")) Int.MAX_VALUE else Int.MAX_VALUE - 2
    }

    private fun matches(key: JSONObject, q: String): Boolean {
        val id = key.optString("id")
        val cached = lowerCache[id]
        val pair = if (cached != null) {
            cached
        } else {
            val fresh = key.optString("name").lowercase() to key.optString("link").lowercase()
            lowerCache[id] = fresh
            fresh
        }
        return pair.first.contains(q) || pair.second.contains(q)
    }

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

    private fun renderList(keepScroll: Boolean = false) {
        renderGen++
        val gen = renderGen
        pendingScrollY = if (keepScroll && ::listScroll.isInitialized) listScroll.scrollY else 0
        listContainer.removeAllViews()
        pingViews.clear()
        keyDots.clear()
        keyRowViews.clear()
        lastSelectedDotColor = Int.MIN_VALUE
        val hasProfiles = profiles.isNotEmpty()
        searchRow.visibility = if (hasProfiles) View.VISIBLE else View.GONE
        if (!hasProfiles) {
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
                gravity = Gravity.CENTER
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
        // Всё, что появится ниже, собираем в очередь: первые 5 строк — сразу,
        // остальные добавляются порциями по кадру, чтобы интерфейс не замирал.
        val queue = mutableListOf<() -> Unit>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            val pid = profile.optString("id")
            val items = orderedKeys(keys)
            if (searching && items.isEmpty()) continue
            if (keys.length() > 0 && items.isEmpty()) continue

            val collapsed = !searching && pid in collapsedProfiles
            val count = items.size
            val content = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), 0, dp(4), dp(4))
                visibility = if (collapsed) View.GONE else View.VISIBLE
            }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = boxBg(line)
            }
            box.addView(
                profileHeader(profile, pid, count, collapsed),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
            box.addView(
                content,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
            queue.add {
                listContainer.addView(
                    box,
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        .apply { bottomMargin = dp(12) },
                )
            }
            if (collapsed) continue
            if (items.isEmpty()) {
                queue.add {
                    content.addView(
                        TextView(this).apply {
                            text = "Пока нет ключей"
                            textSize = 13f
                            setTextColor(muted)
                            setPadding(dp(32), dp(6), dp(8), dp(10))
                        },
                    )
                }
                continue
            }

            val limit = if (searching) SEARCH_LIMIT else (shownCount[pid] ?: PAGE_SIZE)
            val shown = minOf(limit, items.size)
            for (i in 0 until shown) {
                val item = items[i]
                queue.add { addKeyRow(item, content) }
            }
            if (searching) {
                if (items.size > shown) {
                    queue.add {
                        content.addView(
                            TextView(this).apply {
                                text = "Ещё ${items.size - shown} совпадений — уточните поиск"
                                textSize = 12f
                                setTextColor(muted)
                                setPadding(dp(32), dp(6), dp(8), dp(6))
                            },
                        )
                    }
                }
            } else if (shown < items.size) {
                val rest = items.size - shown
                queue.add { showMoreButton(content, pid, rest) }
            }
        }

        if (queue.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Ничего не найдено"
                textSize = 14f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(60), 0, 0)
            }
            listContainer.addView(empty)
        } else {
            flushQueue(gen, queue)
        }
    }

    private fun showMoreButton(content: LinearLayout, pid: String, rest: Int): TextView {
        val btn = softButton("Показать ещё ($rest)")
        btn.setOnClickListener { appendMoreKeys(pid, content) }
        content.addView(
            btn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply {
                    topMargin = dp(8)
                    marginStart = dp(32)
                    bottomMargin = dp(4)
                },
        )
        return btn
    }

    // Догружает следующую порцию ключей прямо в конец профиля, без перестройки списка:
    // прокрутка остаётся на месте, ничего не телепортирует.
    private fun appendMoreKeys(pid: String, content: LinearLayout) {
        val profile = profiles.firstOrNull { it.optString("id") == pid } ?: return
        val keys = profile.optJSONArray("keys") ?: return
        val items = orderedKeys(keys)
        val already = shownCount[pid] ?: PAGE_SIZE
        val target = minOf(already + PAGE_SIZE, items.size)
        val start = minOf(already, items.size)
        val last = content.getChildAt(content.childCount - 1)
        if (last is TextView && last.text.toString().startsWith("Показать ещё")) {
            content.removeView(last)
        }
        for (i in start until target) addKeyRow(items[i], content)
        shownCount[pid] = target
        if (target < items.size) {
            showMoreButton(content, pid, items.size - target)
        }
    }

    // Порциями по RENDER_STEP: первая — сразу, остальные через кадр.
    private fun flushQueue(gen: Int, queue: MutableList<() -> Unit>) {
        if (queue.isEmpty()) return
        var index = 0
        val step = object : Runnable {
            override fun run() {
                if (gen != renderGen) return
                val end = minOf(index + RENDER_STEP, queue.size)
                while (index < end) {
                    queue[index]()
                    index++
                }
                if (index < queue.size) {
                    uiHandler.postDelayed(this, 8)
                } else if (pendingScrollY > 0 && ::listScroll.isInitialized) {
                    val y = pendingScrollY
                    pendingScrollY = 0
                    listScroll.post { listScroll.scrollY = y }
                }
            }
        }
        step.run()
    }

    private fun profileHeader(
        profile: JSONObject,
        pid: String,
        count: Int,
        collapsed: Boolean,
    ): LinearLayout {
        val connected = Main.state == "on" && findProfileOfKey(selectedId)?.optString("id") == pid
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(48)
            setPadding(dp(4), 0, dp(4), 0)
            foreground = ripple()
            setOnClickListener {
                if (pid in collapsedProfiles) collapsedProfiles.remove(pid) else collapsedProfiles.add(pid)
                saveCollapsed()
                renderList()
            }
        }
        val chevron = TextView(this).apply {
            text = if (collapsed) "▸" else "▾"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (pid in collapsedProfiles) collapsedProfiles.remove(pid) else collapsedProfiles.add(pid)
                saveCollapsed()
                renderList()
            }
        }
        val name = TextView(this).apply {
            text = profile.optString("name", "Профиль").uppercase()
            textSize = 12f
            typeface = medium
            setTextColor(if (connected) green else ink)
            letterSpacing = 0.1f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val info = TextView(this).apply {
            text = "$count" + if (isStale(profile)) " · обновите" else ""
            textSize = 12f
            setTextColor(if (isStale(profile)) amber else muted)
            maxLines = 1
            setPadding(dp(6), 0, dp(6), 0)
        }
        val menuBtn = TextView(this).apply {
            text = "⋯"
            textSize = 22f
            setTextColor(ink)
            gravity = Gravity.CENTER
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setOnClickListener { showProfileMenu(it, profile, pid) }
        }
        header.addView(chevron, LinearLayout.LayoutParams(dp(44), dp(44)))
        header.addView(name, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(info)
        header.addView(menuBtn, LinearLayout.LayoutParams(dp(44), dp(44)))
        return header
    }

    private fun showProfileMenu(anchor: View, profile: JSONObject, pid: String) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Пинг")
        if (dualReady()) popup.menu.add(0, 2, 1, "Двойной пинг")
        popup.menu.add(0, 3, 2, "Обновить")
        val sort = popup.menu.addSubMenu(0, 100, 3, "Сортировка")
        sort.add(0, 101, 0, "По умолчанию")
        sort.add(0, 102, 1, "По пингу")
        sort.add(0, 103, 2, "По имени")
        popup.menu.add(0, 4, 4, "Удалить несколько ключей")
        popup.menu.add(0, 5, 5, "Удалить нерабочие ключи")
        popup.menu.add(0, 6, 6, "Удалить все, кроме рабочих")
        popup.menu.add(0, 7, 7, "Удалить профиль")
        popup.setOnMenuItemClickListener { item ->
            if (!Data.loaded) {
                toast("Загрузка…")
                return@setOnMenuItemClickListener true
            }
            when (item.itemId) {
                1 -> pingProfile(profile)
                2 -> dualPingProfile(profile)
                3 -> refreshProfile(profile)
                4 -> showDeleteSomeKeys(profile)
                5 -> confirmDeleteFailedIn(profile)
                6 -> confirmDeleteExceptWorkingIn(profile)
                7 -> confirm("Удалить профиль «${profile.optString("name", "Профиль")}» и все его ключи?") {
                    deleteProfile(profile)
                }
                101 -> setSort(0)
                102 -> setSort(1)
                103 -> setSort(2)
            }
            true
        }
        popup.show()
    }

    private fun profileTargets(profile: JSONObject): List<PingTarget> {
        val list = mutableListOf<PingTarget>()
        val keys = profile.optJSONArray("keys") ?: return list
        for (i in 0 until keys.length()) {
            val key = keys.getJSONObject(i)
            list.add(PingTarget(key.optString("id"), key.optString("name", "Ключ"), key.optString("link")))
        }
        return list
    }

    private fun pingProfile(profile: JSONObject) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val targets = profileTargets(profile)
        if (targets.isEmpty()) {
            toast("Нет ключей")
            return
        }
        startPing(targets)
    }

    private fun dualPingProfile(profile: JSONObject) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val targets = profileTargets(profile)
        if (targets.isEmpty()) {
            toast("Нет ключей")
            return
        }
        dualPing(targets)
    }

    private fun applyRowSelected(row: KeyRowView, selected: Boolean) {
        // Невыбранный ключ — кольцо, выбранный — залитая точка.
        row.marker.background = if (selected) dotBg(true, ink) else dotBg(false, dotOff)
        row.name.typeface = if (selected) medium else Typeface.DEFAULT
        if (selected) {
            row.card.background = roundBg(selRow, 12)
            row.card.setPadding(0, dp(2), 0, dp(2))
        } else {
            row.card.background = null
            row.card.setPadding(0, 0, 0, 0)
        }
        row.divider.visibility = if (selected) View.GONE else View.VISIBLE
    }

    // Обновляет выбранный ключ и раскрытые действия на месте, не перестраивая список
    // (поэтому прокрутка не прыгает в начало).
    private fun refreshSelectionInPlace() {
        for ((id, vr) in keyRowViews) {
            applyRowSelected(vr, id == selectedId)
            vr.actions.visibility = if (id == expandedId) View.VISIBLE else View.GONE
        }
        lastSelectedDotColor = Int.MIN_VALUE
        updateStatus()
    }

    private fun addKeyRow(key: JSONObject, parent: LinearLayout) {
        val keyId = key.optString("id")
        val selected = keyId == selectedId
        val expanded = keyId == expandedId
        val failed = key.optString("ping").startsWith("✕")
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(0), dp(4))
            minimumHeight = dp(52)
            foreground = ripple()
            setOnClickListener { selectKey(keyId) }
            setOnLongClickListener {
                copyLink(key)
                true
            }
        }
        val marker = dot(false, dotOff)
        keyDots[keyId] = marker
        val name = TextView(this).apply {
            text = key.optString("name", "Ключ")
            textSize = 16f
            setTextColor(if (failed) muted else ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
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
                refreshSelectionInPlace()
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

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), 0, dp(10), dp(10))
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        val flow = FlowLayout(this)
        flow.addView(actionButton("Пинг").apply { setOnClickListener { pingSingle(keyId) } })
        if (dualReady()) {
            flow.addView(actionButton("Двойной пинг").apply { setOnClickListener { dualPingSingle(keyId) } })
        }
        flow.addView(actionButton("Обновить").apply { setOnClickListener { refreshProfileOfKey(keyId) } })
        flow.addView(actionButton("Копировать").apply { setOnClickListener { copyLink(key) } })
        flow.addView(actionButton("QR").apply { setOnClickListener { showKeyQr(key) } })
        flow.addView(actionButton("Перенести...").apply { setOnClickListener { showMoveKeyDialog(key) } })
        actions.addView(
            flow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2) },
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

        parent.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(1) },
        )
        val divider = View(this).apply { setBackgroundColor(line) }
        parent.addView(
            divider,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply {
                marginStart = dp(30)
                marginEnd = dp(12)
            },
        )
        val vr = KeyRowView(card, marker, name, actions, divider)
        keyRowViews[keyId] = vr
        applyRowSelected(vr, selected)
    }

    private fun softButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        typeface = medium
        setTextColor(ink)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
        minHeight = dp(36)
        background = roundBg(softBtn, 12)
        foreground = ripple()
        isClickable = true
        isFocusable = true
    }

    // Кнопки внутри карточки ключа: в светлой теме поверх selRow, в тёмной — свои.
    private fun actionButton(text: String): TextView {
        val b = softButton(text)
        b.background = roundBg(if (dark) softBtn else surface, 12)
        return b
    }

    private fun darkButton(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        typeface = medium
        setTextColor(onBtn)
        gravity = Gravity.CENTER
        background = roundBg(btn, 12)
        foreground = ripple()
        isClickable = true
        isFocusable = true
    }

    private fun needsTicker(): Boolean = Main.state == "connecting" || pinging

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
        // Фон точки пересоздаём только при реальной смене цвета.
        if (tone != lastStatusTone) {
            lastStatusTone = tone
            statusDot.background = dotBg(true, tone)
        }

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
                    connectBtn.setTextColor(onBtn)
                }
                else -> {
                    connectBtn.text = "Подключить"
                    connectBtn.background = roundBg(btn, 18)
                    connectBtn.setTextColor(onBtn)
                }
            }
        } else if (buttonState == "connecting") {
            connectBtn.text = "Подключение$dots"
        }

        // Точка выбранного ключа становится зелёной, когда туннель поднят.
        val dotColor = if (buttonState == "on") green else ink
        if (dotColor != lastSelectedDotColor) {
            lastSelectedDotColor = dotColor
            keyDots[selectedId]?.background = dotBg(true, dotColor)
        }

        // Баннер с прогрессом пинга и кнопкой отмены.
        if (::pingBanner.isInitialized) {
            if (pinging) {
                pingBanner.visibility = View.VISIBLE
                pingBannerText.text = pingStatus.ifEmpty { "Пинг…" }
            } else if (pingBanner.visibility != View.GONE) {
                pingBanner.visibility = View.GONE
            }
        }

        // Пока идёт анимация или пинг — тикаем; в покое таймер не крутится.
        if (needsTicker() && !tickerRunning) {
            tickerRunning = true
            statusText.postDelayed(ticker, 500)
        }
    }

    // ---- меню ----

    private fun showOverflow(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, 1, 0, "Пинг всех ключей")
        if (dualReady()) popup.menu.add(0, 9, 1, "Двойной пинг всех ключей")
        popup.menu.add(0, 2, 2, "Обновить все профили")
        val sort = popup.menu.addSubMenu(0, 100, 3, "Сортировка")
        sort.add(0, 101, 0, "По умолчанию")
        sort.add(0, 102, 1, "По пингу")
        sort.add(0, 103, 2, "По имени")
        popup.menu.add(0, 3, 4, "Удалить ключи с ✕")
        popup.menu.add(0, 10, 5, "Удалить все, кроме рабочих")
        popup.menu.add(0, 4, 6, "Удалить ключ")
        popup.menu.add(0, 5, 7, "Удалить профиль")
        popup.menu.add(0, 6, 8, "Экспорт профилей")
        popup.menu.add(0, 7, 9, "Импорт профилей")
        popup.menu.add(0, 11, 10, "Импорт QR из картинки")
        popup.menu.add(0, 8, 11, "Настройки")
        popup.setOnMenuItemClickListener { item ->
            if (!Data.loaded) {
                toast("Загрузка…")
                return@setOnMenuItemClickListener true
            }
            when (item.itemId) {
                1 -> pingAll()
                9 -> dualPingAll()
                2 -> refreshAllProfiles()
                3 -> confirmDeleteFailed()
                10 -> confirmDeleteNotWorking()
                4 -> confirmDeleteKey()
                5 -> confirmDeleteProfile()
                6 -> exportProfiles()
                7 -> importProfiles()
                11 -> importQrImage()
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
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        fun row(title: String, subtitle: String, action: () -> Unit) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = roundBg(soft, 12)
                foreground = ripple()
                isClickable = true
                isFocusable = true
                setOnClickListener { action() }
            }
            item.addView(
                TextView(this).apply {
                    text = title
                    textSize = 15f
                    typeface = medium
                    setTextColor(ink)
                },
            )
            if (subtitle.isNotEmpty()) {
                item.addView(
                    TextView(this).apply {
                        text = subtitle
                        textSize = 12f
                        setTextColor(muted)
                        setPadding(0, dp(2), 0, 0)
                    },
                )
            }
            box.addView(
                item,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(8) },
            )
        }

        row(
            "Приложения через VPN",
            if (allowedApps.isEmpty()) "Сейчас: все приложения" else "Сейчас: ${allowedApps.size} прил.",
        ) { showAppPicker() }

        // Пинговать сразу 2 сайта + точная настройка.
        val dualItem = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            background = roundBg(soft, 12)
        }
        val dualTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        dualTexts.addView(
            TextView(this).apply {
                text = "Пинговать сразу 2 сайта"
                textSize = 15f
                typeface = medium
                setTextColor(ink)
            },
        )
        val dualSub = if (dualReady()) {
            "Обычно используется для проверки «Обхода Белых Списков»\nЗадано: ${targetLabel(dualInternet)} · ${targetLabel(dualWhite)}"
        } else {
            "Обычно используется для проверки «Обхода Белых Списков»"
        }
        dualTexts.addView(
            TextView(this).apply {
                text = dualSub
                textSize = 12f
                setTextColor(muted)
                setPadding(0, dp(2), 0, 0)
            },
        )
        dualItem.addView(
            dualTexts,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )
        val tune = TextView(this).apply {
            text = "Точная настройка"
            textSize = 12f
            typeface = medium
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = roundBg(surface, 12)
            foreground = ripple()
            isClickable = true
            isFocusable = true
            setOnClickListener { showDualSettings() }
        }
        dualItem.addView(
            tune,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(8) },
        )
        dualItem.setOnClickListener { showDualSettings() }
        box.addView(
            dualItem,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
        row(
            "Маршрутизация",
            if (routeDirect.isEmpty() && routeProxy.isEmpty()) {
                "Домены: пока только РФ и локальная сеть"
            } else {
                "Напрямую: ${routeDirect.size} · через VPN: ${routeProxy.size}"
            },
        ) { showRoutingSettings() }
        row("Тема", themeLabel(themeMode)) { chooseTheme() }
        row("Продвинутые настройки", "MTU, DNS, стек, логи, пинг, автозапуск") { showAdvancedSettings() }
        row("Сбросить пинг", "Очистить результаты у всех ключей") {
            confirm("Очистить результаты пинга у всех ключей?", "Очистить") { resetPings() }
        }
        row("Сбросить настройки", "Вернуть значения по умолчанию") {
            confirm("Вернуть все настройки к значениям по умолчанию?", "Сбросить") { resetSettings() }
        }
        row("Экспорт профилей", "Сохранить ключи в JSON-файл") { exportProfiles() }
        row("Импорт профилей", "Загрузить ключи из JSON-файла") { importProfiles() }
        row("Импорт QR из картинки", "Распознать ключ из QR-кода") { importQrImage() }
        row("Связь с автором", "Telegram: @okinfa") {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/okinfa"))
            runCatching { startActivity(intent) }.onFailure { toast("@okinfa") }
        }
        box.addView(
            TextView(this).apply {
                text = "Клиент не передаёт никакие данные (и не может): он работает локально на вашем устройстве. Используйте только те ключи, которым доверяете."
                textSize = 11f
                setTextColor(muted)
                setPadding(0, dp(14), 0, dp(4))
            },
        )

        val dialog = AlertDialog.Builder(this)
            .setTitle("Настройки")
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton("Закрыть", null)
            .create()
        dialog.show()
        styleDialog(dialog)
    }

    private fun themeLabel(mode: Int): String = when (mode) {
        1 -> "Сейчас: светлая"
        2 -> "Сейчас: тёмная"
        else -> "Сейчас: как в системе"
    }

    private fun chooseTheme() {
        val names = arrayOf("Как в системе", "Светлая", "Тёмная")
        val dialog = AlertDialog.Builder(this)
            .setTitle("Тема")
            .setSingleChoiceItems(names, themeMode.coerceIn(0, 2)) { d, which ->
                themeMode = which
                sp.edit().putInt("theme", which).apply()
                d.dismiss()
                // Activity пересоздастся и подхватит новую палитру.
                recreate()
            }
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
    }

    private fun normalizeUrl(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val withScheme = if (text.contains("://")) text else "https://$text"
        val uri = runCatching { Uri.parse(withScheme) }.getOrNull() ?: return null
        if (uri.host?.trim().isNullOrEmpty()) return null
        return withScheme
    }

    // HTTP(S)-проверка: сайт считается доступным, если вернул любой HTTP-ответ.
    private fun httpCheck(rawUrl: String, timeout: Int): String {
        val url = normalizeUrl(rawUrl) ?: return "✕"
        val start = SystemClock.elapsedRealtime()
        var opened: HttpURLConnection? = null
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            opened = conn
            conn.connectTimeout = timeout
            conn.readTimeout = timeout
            conn.instanceFollowRedirects = false
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", "Cazus/4.3")
            conn.setRequestProperty("Connection", "close")
            conn.connect()
            val code = conn.responseCode
            if (code > 0) {
                val ms = (SystemClock.elapsedRealtime() - start).toInt()
                if (ms < 1) "1 мс" else "$ms мс"
            } else {
                "✕"
            }
        } catch (e: Throwable) {
            "✕"
        } finally {
            runCatching { opened?.disconnect() }
        }
    }

    // Есть ли интернет вообще без VPN: проверяем нейтральные сайты, не входящие
    // в белые списки. Нужно, чтобы отличить белые списки от блокировки первого сайта.
    private fun neutralInternetWorks(timeout: Int): Boolean {
        val probes = listOf(
            "https://example.com",
            "https://www.cloudflare.com",
            "http://connectivitycheck.gstatic.com/generate_204",
        )
        for (probe in probes) {
            if (httpCheck(probe, timeout) != "✕") return true
        }
        return false
    }

    // Разбирает ссылку вида https://site.ru/path или site.ru в хост и порт.
    private fun parseTarget(raw: String): Pair<String, Int>? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val withScheme = if (text.contains("://")) text else "https://$text"
        val uri = runCatching { Uri.parse(withScheme) }.getOrNull() ?: return null
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) return null
        val scheme = uri.scheme?.lowercase().orEmpty()
        val port = when {
            uri.port > 0 -> uri.port
            scheme == "http" -> 80
            else -> 443
        }
        return host to port
    }

    private fun dualReady(): Boolean = parseTarget(dualInternet) != null && parseTarget(dualWhite) != null

    private fun targetLabel(raw: String): String {
        val t = parseTarget(raw) ?: return raw
        return if (t.second == 443) t.first else "${t.first}:${t.second}"
    }

    private fun showDualSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        fun urlInput(value: String, hintText: String) = EditText(this).apply {
            setText(value)
            hint = hintText
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
        }
        box.addView(
            TextView(this).apply {
                text = "В первую строку вставьте ссылку на сайт для проверки выхода в интернет.\n" +
                    "Во вторую строку вставьте ссылку на сайт, который включен в Белые Списки."
                textSize = 13f
                setTextColor(muted)
                setPadding(0, 0, 0, dp(10))
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        val internet = urlInput(dualInternet, "Сайт для проверки выхода в интернет")
        val white = urlInput(dualWhite, "Сайт из Белых Списков")
        box.addView(
            internet,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        box.addView(
            white,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("Точная настройка")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNeutralButton("Очистить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val a = internet.text.toString().trim()
            val b = white.text.toString().trim()
            when {
                a.isEmpty() || b.isEmpty() -> toast("Заполните обе строки")
                parseTarget(a) == null || parseTarget(b) == null -> toast("Не удалось разобрать ссылку")
                else -> {
                    dualInternet = a
                    dualWhite = b
                    sp.edit().putString("dualInternet", a).putString("dualWhite", b).apply()
                    dialog.dismiss()
                    toast("Двойной пинг включён")
                }
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            dualInternet = ""
            dualWhite = ""
            sp.edit().putString("dualInternet", "").putString("dualWhite", "").apply()
            dialog.dismiss()
            toast("Двойной пинг выключен")
        }
    }

    // Конструктор маршрутизации: домены напрямую и только через VPN.
    private fun showRoutingSettings() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        fun area(value: List<String>, hintText: String) = EditText(this).apply {
            setText(value.joinToString("\n"))
            hint = hintText
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
        }
        box.addView(
            TextView(this).apply {
                text = "Домены напрямую (по одному в строке)"
                textSize = 12f
                setTextColor(muted)
                setPadding(0, 0, 0, dp(4))
            },
        )
        val directInput = area(routeDirect, "например: ozon.ru")
        box.addView(
            directInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        box.addView(
            TextView(this).apply {
                text = "Домены только через VPN (по одному в строке)"
                textSize = 12f
                setTextColor(muted)
                setPadding(0, dp(10), 0, dp(4))
            },
        )
        val proxyInput = area(routeProxy, "например: google.com")
        box.addView(
            proxyInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("Маршрутизация")
            .setView(box)
            .setPositiveButton("Сохранить", null)
            .setNeutralButton("Очистить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            fun parse(text: String): List<String> = text.lineSequence()
                .map { it.trim().lowercase().removePrefix("*.").removePrefix(".") }
                .filter { it.isNotEmpty() }
                .distinct()
                .toList()
            routeDirect = parse(directInput.text.toString())
            routeProxy = parse(proxyInput.text.toString())
            sp.edit()
                .putStringSet("routeDirect", routeDirect.toSet())
                .putStringSet("routeProxy", routeProxy.toSet())
                .apply()
            dialog.dismiss()
            toast("Маршрутизация сохранена. Переподключите VPN.")
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            routeDirect = emptyList()
            routeProxy = emptyList()
            sp.edit().remove("routeDirect").remove("routeProxy").apply()
            dialog.dismiss()
            toast("Маршрутизация очищена")
        }
    }

    private fun showAdvancedSettings() {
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
        fun input(value: String) = EditText(this).apply {
            setText(value)
            textSize = 15f
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        fun check(text: String, value: Boolean) = CheckBox(this).apply {
            this.text = text
            textSize = 14f
            setTextColor(ink)
            buttonTintList = ColorStateList.valueOf(ink)
            isChecked = value
            setPadding(0, dp(8), 0, 0)
        }
        fun full(view: View) {
            box.addView(
                view,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }

        box.addView(label("DNS"))
        val dnsSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, dnsNames)
            setSelection(dnsMode.coerceIn(0, 2))
        }
        full(dnsSpin)

        box.addView(label("Стратегия DNS"))
        val strategySpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, strategyNames)
            setSelection(strategyValues.indexOf(dnsStrategy).coerceAtLeast(0))
        }
        full(strategySpin)

        box.addView(label("MTU (576–9000)"))
        val mtuInput = input(mtu.toString())
        full(mtuInput)

        box.addView(label("Стек TUN"))
        val stackSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, stackNames)
            setSelection(if (stack == "system") 1 else 0)
        }
        full(stackSpin)

        box.addView(label("Уровень логов"))
        val logSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, logNames)
            setSelection(logValues.indexOf(logLevel).coerceAtLeast(0))
        }
        full(logSpin)

        val ru = check("РФ-домены напрямую", ruDirect)
        box.addView(ru)
        val v6 = check("Блокировать IPv6", blockIpv6)
        box.addView(v6)
        val detect = check("Автоопределение интерфейса", autoDetect)
        box.addView(detect)
        val local = check("Локальная сеть напрямую", localDirect)
        box.addView(local)
        val reload = check("Перезапуск ядра при смене сети", reloadOnNet)
        box.addView(reload)
        val fo = check("Автопереключение ключа при обрыве", failover)
        box.addView(fo)
        val sn = check("Определять домен (sniff) для правил маршрутизации", sniff)
        box.addView(sn)
        val auto = check("Включать VPN после перезагрузки", autoStart)
        box.addView(auto)
        val pingStart = check("Пинговать ключи при запуске", pingOnStart)
        box.addView(pingStart)

        box.addView(label("Автообновление подписок"))
        val subSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, subAutoNames)
            setSelection(subAuto.coerceIn(0, subAutoNames.size - 1))
        }
        full(subSpin)
        box.addView(label("Свой интервал, минут (для «Своё время»)"))
        val subMinInput = input(subAutoMin.toString())
        full(subMinInput)

        box.addView(label("Таймаут пинга, мс (500–15000)"))
        val timeoutInput = input(pingTimeout.toString())
        full(timeoutInput)

        box.addView(label("Потоков пинга (1–32)"))
        val threadsInput = input(pingThreads.toString())
        full(threadsInput)

        val scroll = ScrollView(this).apply { addView(box) }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Продвинутые настройки")
            .setView(scroll)
            .setPositiveButton("Сохранить") { _, _ ->
                dnsMode = dnsSpin.selectedItemPosition.coerceIn(0, 2)
                dnsStrategy = strategyValues[strategySpin.selectedItemPosition.coerceIn(0, strategyValues.size - 1)]
                mtu = mtuInput.text.toString().toIntOrNull()?.coerceIn(576, 9000) ?: mtu
                stack = if (stackSpin.selectedItemPosition == 1) "system" else "gvisor"
                logLevel = logValues[logSpin.selectedItemPosition.coerceIn(0, logValues.size - 1)]
                ruDirect = ru.isChecked
                blockIpv6 = v6.isChecked
                autoDetect = detect.isChecked
                localDirect = local.isChecked
                reloadOnNet = reload.isChecked
                failover = fo.isChecked
                sniff = sn.isChecked
                subAuto = subSpin.selectedItemPosition.coerceIn(0, subAutoNames.size - 1)
                subAutoMin = subMinInput.text.toString().toIntOrNull()?.coerceIn(5, 10080) ?: subAutoMin
                val wasAuto = autoStart
                autoStart = auto.isChecked
                pingOnStart = pingStart.isChecked
                pingTimeout = timeoutInput.text.toString().toIntOrNull()?.coerceIn(500, 15000) ?: pingTimeout
                pingThreads = threadsInput.text.toString().toIntOrNull()?.coerceIn(1, 32) ?: pingThreads
                sp.edit()
                    .putInt("dns", dnsMode)
                    .putString("dnsStrategy", dnsStrategy)
                    .putInt("mtu", mtu)
                    .putString("stack", stack)
                    .putString("log", logLevel)
                    .putBoolean("ru", ruDirect)
                    .putBoolean("blockIpv6", blockIpv6)
                    .putBoolean("autoDetect", autoDetect)
                    .putBoolean("localDirect", localDirect)
                    .putBoolean("reloadOnNet", reloadOnNet)
                    .putBoolean("failover", failover)
                    .putBoolean("sniff", sniff)
                    .putInt("subAuto", subAuto)
                    .putInt("subAutoMin", subAutoMin)
                    .putBoolean("autostart", autoStart)
                    .putBoolean("pingOnStart", pingOnStart)
                    .putInt("pingTimeout", pingTimeout)
                    .putInt("pingThreads", pingThreads)
                    .apply()
                if (wasAuto != autoStart) {
                    toast(if (autoStart) "VPN будет включаться после перезагрузки" else "Автозапуск выключен")
                }
                if (Main.state == "on" || Main.state == "connecting") {
                    toast("Переподключите VPN, чтобы применить настройки")
                }
            }
            .setNeutralButton("Сброс", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            resetSettings()
            dialog.dismiss()
        }
    }

    private fun resetPings() {
        var cleared = 0
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                key.put("ping", "")
                key.remove("pingAt")
                cleared++
            }
        }
        save()
        expandedId = ""
        renderList()
        toast("Пинг сброшен у $cleared ключ(ей)")
    }

    private fun resetSettings() {
        dnsMode = 0
        ruDirect = true
        mtu = 1400
        stack = "gvisor"
        autoStart = false
        sortMode = 0
        logLevel = "warn"
        dnsStrategy = "ipv4_only"
        blockIpv6 = false
        autoDetect = true
        localDirect = true
        reloadOnNet = true
        failover = false
        sniff = false
        subAuto = 0
        subAutoMin = 60
        pingTimeout = 3000
        pingThreads = 8
        pingOnStart = false
        sp.edit()
            .putInt("dns", dnsMode)
            .putBoolean("ru", ruDirect)
            .putInt("mtu", mtu)
            .putString("stack", stack)
            .putBoolean("autostart", autoStart)
            .putInt("sort", sortMode)
            .putString("log", logLevel)
            .putString("dnsStrategy", dnsStrategy)
            .putBoolean("blockIpv6", blockIpv6)
            .putBoolean("autoDetect", autoDetect)
            .putBoolean("localDirect", localDirect)
            .putBoolean("reloadOnNet", reloadOnNet)
            .putBoolean("failover", failover)
            .putBoolean("sniff", sniff)
            .putInt("subAuto", subAuto)
            .putInt("subAutoMin", subAutoMin)
            .putInt("pingTimeout", pingTimeout)
            .putInt("pingThreads", pingThreads)
            .putBoolean("pingOnStart", pingOnStart)
            .apply()
        renderList()
        updateStatus()
        toast("Настройки сброшены")
    }

    // ---- выбор приложений ----

    private class AppEntry(val label: String, val pkg: String) {
        @Volatile var icon: Bitmap? = null
    }

    // Сначала только названия и пакеты — это быстро. Иконки подгружаются
    // в фоне и только для тех строк, которые человек реально видит.
    private fun loadApps(): List<AppEntry> {
        val pm = packageManager
        return runCatching {
            val list = mutableListOf<AppEntry>()
            for (info in pm.getInstalledApplications(0)) {
                if (info.packageName == packageName) continue
                if (pm.getLaunchIntentForPackage(info.packageName) == null) continue
                list.add(AppEntry(pm.getApplicationLabel(info).toString(), info.packageName))
            }
            list.sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun drawableToBitmap(drawable: Drawable, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun requestIcon(entry: AppEntry, size: Int, onLoaded: () -> Unit) {
        val cached = iconCache[entry.pkg]
        if (cached != null) {
            entry.icon = cached
            return
        }
        if (!iconPending.add(entry.pkg)) return
        iconPool.execute {
            val bitmap = runCatching {
                drawableToBitmap(packageManager.getApplicationIcon(entry.pkg), size)
            }.getOrNull()
            iconPending.remove(entry.pkg)
            if (bitmap != null) {
                iconCache[entry.pkg] = bitmap
                entry.icon = bitmap
            }
            uiHandler.post { onLoaded() }
        }
    }

    // Обновляем список не чаще раза в 150 мс, иначе иконки «дёргают» разметку.
    private fun refreshIcons(adapter: BaseAdapter) {
        if (iconRefreshScheduled) return
        iconRefreshScheduled = true
        uiHandler.postDelayed({
            iconRefreshScheduled = false
            runCatching { adapter.notifyDataSetChanged() }
        }, 150)
    }

    private inner class AppAdapter(private val checked: MutableSet<String>) : BaseAdapter() {
        private var source: List<AppEntry> = emptyList()
        private var shown = 0
        private var reveal: Runnable? = null

        // Показываем список порциями по RENDER_STEP, начиная с первой сразу.
        fun setSource(items: List<AppEntry>) {
            reveal?.let { uiHandler.removeCallbacks(it) }
            source = items
            shown = 0
            notifyDataSetChanged()
            val step = object : Runnable {
                override fun run() {
                    shown = minOf(shown + RENDER_STEP, source.size)
                    notifyDataSetChanged()
                    if (shown < source.size) uiHandler.postDelayed(this, 12)
                }
            }
            reveal = step
            uiHandler.post(step)
        }

        fun stopReveal() {
            reveal?.let { uiHandler.removeCallbacks(it) }
            reveal = null
        }

        fun entryAt(position: Int): AppEntry? = source.getOrNull(position)

        override fun getCount(): Int = shown

        override fun getItem(position: Int): Any = source[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val entry = source[position]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(8), dp(4), dp(8))
            }
            val icon = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(entry.icon)
            }
            if (entry.icon == null) {
                requestIcon(entry, dp(32)) { refreshIcons(this@AppAdapter) }
            }
            row.addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(12) })
            row.addView(
                TextView(this@MainActivity).apply {
                    text = entry.label
                    textSize = 15f
                    setTextColor(ink)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
            row.addView(
                CheckBox(this@MainActivity).apply {
                    isChecked = entry.pkg in checked
                    buttonTintList = ColorStateList.valueOf(ink)
                    isClickable = false
                    isFocusable = false
                },
            )
            return row
        }
    }

    private fun showAppPicker() {
        val checked = allowedApps.toMutableSet()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        val search = EditText(this).apply {
            hint = "Поиск приложения"
            textSize = 15f
            setSingleLine()
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
        }
        box.addView(
            search,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        val hint = TextView(this).apply {
            text = "Загрузка приложений…"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(10), 0, dp(10))
        }
        box.addView(
            hint,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        val listView = ListView(this).apply {
            divider = null
            dividerHeight = 0
            visibility = View.INVISIBLE
        }
        box.addView(
            listView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(360)).apply { topMargin = dp(8) },
        )

        val adapter = AppAdapter(checked)
        listView.adapter = adapter
        var all: List<AppEntry> = emptyList()

        fun applyFilter(text: String) {
            if (all.isEmpty()) return
            val q = text.trim().lowercase()
            adapter.setSource(
                if (q.isEmpty()) {
                    all
                } else {
                    all.filter { it.label.lowercase().contains(q) || it.pkg.contains(q) }
                },
            )
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                applyFilter(s?.toString().orEmpty())
            }
        })
        listView.setOnItemClickListener { _, _, position, _ ->
            val entry = adapter.entryAt(position) ?: return@setOnItemClickListener
            if (!checked.add(entry.pkg)) checked.remove(entry.pkg)
            adapter.notifyDataSetChanged()
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Приложения через VPN")
            .setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                allowedApps = checked.toSet()
                sp.edit().putStringSet("apps", checked).apply()
                toast(if (checked.isEmpty()) "VPN для всех приложений" else "Приложений в VPN: ${checked.size}")
            }
            .setNeutralButton("Все приложения") { _, _ ->
                checked.clear()
                allowedApps = emptySet()
                sp.edit().putStringSet("apps", emptySet()).apply()
                toast("VPN для всех приложений")
            }
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnDismissListener { adapter.stopReveal() }
        dialog.show()
        styleDialog(dialog)

        // Список тянем в фоне: диалог уже открыт и отзывчив.
        Thread {
            val apps = loadApps()
            uiHandler.post {
                if (!dialog.isShowing) return@post
                all = apps
                if (apps.isEmpty()) {
                    toast("Не удалось получить список приложений")
                    dialog.dismiss()
                    return@post
                }
                hint.visibility = View.GONE
                listView.visibility = View.VISIBLE
                applyFilter(search.text?.toString().orEmpty())
            }
        }.start()
    }

    // ---- QR ----

    private fun makeQrBitmap(text: String, size: Int): Bitmap? = runCatching {
        val matrix: BitMatrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.setPixels(pixels, 0, w, 0, 0, w, h) }
    }.getOrNull()

    private fun decodeQr(bitmap: Bitmap): String? {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        val binary = BinaryBitmap(HybridBinarizer(source))
        return runCatching { MultiFormatReader().decode(binary).text }.getOrNull()
    }

    private fun showProfileNamePrompt(onName: (String) -> Unit) {
        val input = EditText(this).apply {
            hint = "Название профиля"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(
                input,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
            )
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новый профиль")
            .setView(wrap)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) {
                toast("Введите название")
            } else {
                dialog.dismiss()
                onName(name)
            }
        }
    }

    private fun moveCheckedKeys(ids: Set<String>, destId: String) {
        val dest = profiles.firstOrNull { it.optString("id") == destId } ?: return
        val destKeys = dest.optJSONArray("keys") ?: JSONArray().also { dest.put("keys", it) }
        val destLinks = HashSet<String>()
        for (i in 0 until destKeys.length()) destLinks.add(destKeys.getJSONObject(i).optString("link"))
        var moved = 0
        var skipped = 0
        val movedIds = HashSet<String>()
        for (profile in profiles) {
            if (profile == dest) continue
            val keys = profile.optJSONArray("keys") ?: continue
            val fresh = JSONArray()
            for (i in 0 until keys.length()) {
                val k = keys.getJSONObject(i)
                val id = k.optString("id")
                if (id in ids) {
                    if (destLinks.add(k.optString("link"))) {
                        destKeys.put(k)
                        moved++
                    } else {
                        skipped++
                    }
                    movedIds.add(id)
                } else {
                    fresh.put(k)
                }
            }
            profile.put("keys", fresh)
        }
        val empties = profiles.filter { p ->
            p != dest && (p.optJSONArray("keys")?.length() ?: 0) == 0 &&
                p.optString("source").isEmpty() && p.optString("name").startsWith("Профиль")
        }
        profiles.removeAll(empties)
        invalidateIndex()
        lowerCache.clear()
        if (expandedId in movedIds) expandedId = ""
        ensureSelection()
        save()
        renderList(true)
        updateStatus()
        val tail = if (skipped > 0) " · уже есть: $skipped" else ""
        toast("Перенесено: $moved$tail")
    }

    private fun showMoveKeyDialog(key: JSONObject) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        if (!Data.loaded) {
            toast("Загрузка…")
            return
        }
        val keyId = key.optString("id")
        val sourceProfile = findProfileOfKey(keyId)
        val checked = HashSet<String>()
        checked.add(keyId)

        var revealGen = 0
        var revealTask: Runnable? = null

        fun allRowsFor(expandedPid: String, expandedKeys: List<JSONObject>): MutableList<Pair<JSONObject?, JSONObject?>> {
            val out = mutableListOf<Pair<JSONObject?, JSONObject?>>()
            for (profile in profiles) {
                out.add(profile to null)
                if (profile.optString("id") == expandedPid) {
                    for (k in expandedKeys) out.add(null to k)
                }
            }
            return out
        }

        fun expandRows(a: MoveAdapter) {
            revealTask?.let { uiHandler.removeCallbacks(it) }
            revealGen++
            val gen = revealGen
            val pid = a.expandedPid
            if (pid.isEmpty()) {
                val out = mutableListOf<Pair<JSONObject?, JSONObject?>>()
                for (profile in profiles) out.add(profile to null)
                a.rows = out
                a.notifyDataSetChanged()
                return
            }
            val profile = profiles.firstOrNull { it.optString("id") == pid }
            val keysArr = profile?.optJSONArray("keys")
            val keysList = mutableListOf<JSONObject>()
            if (keysArr != null) for (i in 0 until keysArr.length()) keysList.add(keysArr.getJSONObject(i))
            var shown = 0
            val step = object : Runnable {
                override fun run() {
                    if (gen != revealGen) return
                    val end = minOf(shown + 10, keysList.size)
                    shown = end
                    a.rows = allRowsFor(pid, keysList.subList(0, end))
                    a.notifyDataSetChanged()
                    if (shown < keysList.size) uiHandler.postDelayed(this, 10)
                }
            }
            revealTask = step
            step.run()
        }

        val adapter = MoveAdapter()
        adapter.checkedIds = checked
        adapter.onDest = { pid ->
            adapter.destId = pid
            adapter.notifyDataSetChanged()
        }
        adapter.onExpand = { pid ->
            adapter.expandedPid = if (adapter.expandedPid == pid) "" else pid
            expandRows(adapter)
        }
        adapter.onCheck = { id, isChecked ->
            if (isChecked) checked.add(id) else checked.remove(id)
        }

        val listView = ListView(this).apply {
            divider = null
            dividerHeight = 0
            setPadding(dp(8), 0, dp(8), 0)
            clipToPadding = false
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        val addBtn = softButton("+ Добавить профиль")
        addBtn.setOnClickListener {
            showProfileNamePrompt { name ->
                if (profiles.any { it.optString("name").equals(name, ignoreCase = true) }) {
                    toast("Профиль с таким названием уже есть")
                } else {
                    val created = newProfile(name, "", emptyList())
                    profiles.add(created)
                    adapter.destId = created.optString("id")
                    invalidateIndex()
                    save()
                    expandRows(adapter)
                    toast("Профиль добавлен")
                }
            }
        }
        header.addView(
            addBtn,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        header.addView(
            TextView(this).apply {
                text = "Выберите профиль, куда перенести. Раскройте ▾, чтобы отметить несколько ключей."
                textSize = 12f
                setTextColor(muted)
                setPadding(0, dp(8), 0, dp(2))
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        listView.addHeaderView(header, null, false)
        listView.adapter = adapter
        if (sourceProfile != null) {
            adapter.expandedPid = sourceProfile.optString("id")
        }
        expandRows(adapter)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Перенести в другой профиль?")
            .setView(listView)
            .setPositiveButton("Перенести", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.setOnDismissListener {
            revealTask?.let { uiHandler.removeCallbacks(it) }
            revealGen++
        }
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            if (adapter.destId.isEmpty()) {
                toast("Выберите профиль")
            } else if (checked.isEmpty()) {
                toast("Отметьте ключи для переноса")
            } else {
                revealTask?.let { uiHandler.removeCallbacks(it) }
                dialog.dismiss()
                moveCheckedKeys(checked, adapter.destId)
            }
        }
    }

    private fun showKeyQr(key: JSONObject) {
        val link = key.optString("link")
        if (link.isEmpty()) {
            toast("Нет ссылки")
            return
        }
        val size = dp(260)
        val bitmap = makeQrBitmap(link, size) ?: run {
            toast("Не удалось создать QR")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bitmap)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        box.addView(
            image,
            LinearLayout.LayoutParams(size + dp(16), size + dp(16)),
        )
        box.addView(
            TextView(this).apply {
                text = key.optString("name", "Ключ")
                textSize = 13f
                setTextColor(muted)
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, 0)
            },
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("QR-код ключа")
            .setView(box)
            .setPositiveButton("Закрыть", null)
            .setNeutralButton("Сохранить PNG", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            qrToSave = link
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "image/png"
                putExtra(Intent.EXTRA_TITLE, "cazus-qr.png")
            }
            runCatching { startActivityForResult(intent, REQ_QR_SAVE) }
                .onFailure { toast("Нет файлового менеджера") }
        }
    }

    private fun writeQr(uri: Uri) {
        val text = qrToSave
        if (text.isEmpty()) return
        toast("Сохранение QR…")
        Thread {
            val ok = runCatching {
                val bitmap = makeQrBitmap(text, 900) ?: error("qr")
                contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: error("нет доступа")
            }.isSuccess
            runOnUiThread { toast(if (ok) "QR-код сохранён" else "Ошибка сохранения QR") }
        }.start()
    }

    private fun importQrImage() {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        runCatching { startActivityForResult(intent, REQ_QR_IMPORT) }
            .onFailure { toast("Нет файлового менеджера") }
    }

    private fun readQrImport(uri: Uri) {
        toast("Чтение QR…")
        Thread {
            val text = runCatching {
                val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: error("нет доступа")
                decodeQr(bitmap)
            }.getOrNull()
            runOnUiThread {
                if (text.isNullOrBlank()) {
                    toast("QR-код не распознан")
                } else {
                    addInput(text.trim())
                }
            }
        }.start()
    }

    // ---- добавление ключа ----

    private fun showAddProfileDialog() {
        if (!Data.loaded) {
            toast("Загрузка…")
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val nameInput = EditText(this).apply {
            hint = "Название профиля"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
        }
        val keysInput = EditText(this).apply {
            hint = "Ключи или ссылка на профиль (необязательно)"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
        }
        box.addView(
            nameInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        box.addView(
            keysInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
        val dialog = AlertDialog.Builder(this)
            .setTitle("Добавить профиль")
            .setView(box)
            .setPositiveButton("Создать", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val name = nameInput.text.toString().trim()
            val content = keysInput.text.toString().trim()
            if (name.isEmpty()) {
                toast("Введите название профиля")
            } else if (profiles.any { it.optString("name").equals(name, ignoreCase = true) }) {
                toast("Профиль с таким названием уже есть")
            } else if (content.startsWith("http://") || content.startsWith("https://")) {
                dialog.dismiss()
                toast("Загрузка профиля…")
                Thread {
                    val result = runCatching { Parser.links(Parser.fetch(content)) }
                    runOnUiThread {
                        result.onSuccess { links ->
                            handleFetchedProfile(name, content, links)
                        }.onFailure { toast("Ошибка загрузки: ${it.message ?: "сеть"}") }
                    }
                }.start()
            } else {
                val links = if (content.isEmpty()) emptyList() else Parser.links(content)
                if (content.isNotEmpty() && links.isEmpty()) {
                    toast("Не удалось распознать ключи")
                } else {
                    val existingAll = allLinks()
                    val fresh = mutableListOf<String>()
                    var skipped = 0
                    for (link in links) {
                        if (link in existingAll || link in fresh) skipped++ else fresh.add(link)
                    }
                    if (links.isNotEmpty() && fresh.isEmpty()) {
                        toast("Уже есть")
                    } else {
                        val profile = newProfile(name, "", fresh)
                        profiles.add(0, profile)
                        collapsedProfiles.remove(profile.optString("id"))
                        ensureSelection()
                        save()
                        renderList()
                        dialog.dismiss()
                        toast(
                            when {
                                fresh.isEmpty() -> "Профиль создан"
                                skipped > 0 -> "Добавлено: ${fresh.size} · Уже есть: $skipped"
                                else -> "Добавлен профиль: ${fresh.size} ключ(ей)"
                            },
                        )
                    }
                }
            }
        }
    }

    private fun showAddDialog() {
        if (!Data.loaded) {
            toast("Загрузка…")
            return
        }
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
        val asProfile = CheckBox(this).apply {
            text = "Новый профиль с названием"
            textSize = 14f
            setTextColor(ink)
            buttonTintList = ColorStateList.valueOf(ink)
            setPadding(0, dp(8), 0, 0)
        }
        box.addView(asProfile)
        val nameInput = EditText(this).apply {
            hint = "Название профиля"
            textSize = 15f
            setTextColor(ink)
            setHintTextColor(muted)
            setSingleLine()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = roundBg(soft, 12)
            visibility = View.GONE
        }
        box.addView(
            nameInput,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
        asProfile.setOnCheckedChangeListener { _, checked ->
            nameInput.visibility = if (checked) View.VISIBLE else View.GONE
        }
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
                val wantedName = if (asProfile.isChecked) nameInput.text.toString().trim() else null
                when {
                    asProfile.isChecked && wantedName.isNullOrEmpty() -> toast("Введите название профиля")
                    wantedName != null && profiles.any { it.optString("name").equals(wantedName, ignoreCase = true) } ->
                        toast("Профиль с таким названием уже есть")
                    else -> {
                        dialog.dismiss()
                        addInput(text, wantedName)
                    }
                }
            }
        }
        dialog.show()
        styleDialog(dialog)
    }

    private fun allLinks(): Set<String> {
        val set = HashSet<String>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) set.add(keys.getJSONObject(i).optString("link"))
        }
        return set
    }

    // Профиль по ссылке: если такой уже есть — предлагаем заменить.
    private fun handleFetchedProfile(name: String, source: String, links: List<String>) {
        if (links.isEmpty()) {
            toast("В профиле нет подходящих ключей")
            return
        }
        val existing = profiles.firstOrNull { it.optString("source") == source }
        if (existing != null) {
            confirm("Этот профиль уже добавлен. Заменить?", "Заменить") {
                applyRefresh(existing, links)
                collapsedProfiles.remove(existing.optString("id"))
                ensureSelection()
                save()
                renderList()
                toast("Профиль заменён: ${existing.optJSONArray("keys")?.length() ?: 0} ключ(ей)")
            }
            return
        }
        val profile = newProfile(name, source, links)
        profiles.add(profile)
        collapsedProfiles.remove(profile.optString("id"))
        ensureSelection()
        save()
        renderList()
        val count = profile.optJSONArray("keys")?.length() ?: 0
        toast("Добавлен профиль: $count ключ(ей)")
    }

    private fun addInput(text: String, profileName: String? = null) {
        if (text.startsWith("http://") || text.startsWith("https://")) {
            toast("Загрузка профиля…")
            Thread {
                val result = runCatching { Parser.links(Parser.fetch(text)) }
                runOnUiThread {
                    result.onSuccess { links ->
                        handleFetchedProfile(profileName ?: nextProfileName(), text, links)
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
            val existingAll = allLinks()
            val fresh = mutableListOf<String>()
            var skipped = 0
            for (link in links) {
                if (link in existingAll || link in fresh) skipped++ else fresh.add(link)
            }
            if (fresh.isEmpty()) {
                toast("Уже есть")
                return
            }
            if (profileName != null) {
                val profile = newProfile(profileName, "", fresh)
                profiles.add(0, profile)
                collapsedProfiles.remove(profile.optString("id"))
                ensureSelection()
                save()
                renderList()
                val msg = if (skipped > 0) {
                    "Добавлено: ${fresh.size} · Уже есть: $skipped"
                } else {
                    "Добавлен профиль: ${fresh.size} ключ(ей)"
                }
                toast(msg)
                return
            }
            if (links.size == 1) {
                val profile = findOrCreateProfile1()
                addLinks(profile, fresh)
                collapsedProfiles.remove(profile.optString("id"))
                ensureSelection()
                save()
                renderList()
                toast("Ключ добавлен")
            } else {
                // Вставленный текст не храним в профиле: все ссылки уже лежат в ключах.
                val profile = newProfile(nextProfileName(), "", fresh)
                profiles.add(profile)
                collapsedProfiles.remove(profile.optString("id"))
                ensureSelection()
                save()
                renderList()
                if (skipped > 0) {
                    toast("Добавлено: ${fresh.size} · Уже есть: $skipped")
                } else {
                    toast("Добавлен профиль: ${fresh.size} ключ(ей)")
                }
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
        invalidateIndex()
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
        lowerCache.clear()
        invalidateIndex()
    }

    private fun refreshProfileOfKey(keyId: String) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val profile = findProfileOfKey(keyId) ?: return
        refreshProfile(profile)
    }

    private fun refreshProfile(profile: JSONObject) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        val source = profile.optString("source")
        if (source.isBlank()) {
            toast("Нет ссылки для обновления")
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
                        renderList(true)
                        toast("Обновлено: ${profile.optJSONArray("keys")?.length() ?: 0} ключ(ей)")
                    }
                }.onFailure {
                    toast("Ошибка обновления: ${it.message ?: "сеть"}")
                }
            }
        }.start()
    }

    private fun refreshAllProfiles(auto: Boolean = false) {
        if (pinging) {
            if (!auto) toast("Идёт проверка…")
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
                if (auto && fetched.isNotEmpty()) {
                    sp.edit().putLong("subAutoAt", System.currentTimeMillis()).apply()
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

    // Автообновление подписок: при запуске или не чаще выбранного интервала.
    private fun maybeAutoUpdate(fromResume: Boolean) {
        if (subAuto == 0 || pinging || !Data.loaded) return
        if (subAuto == 1 && fromResume) return
        val hasHttp = profiles.any {
            val s = it.optString("source")
            (s.startsWith("http://") || s.startsWith("https://")) && (it.optJSONArray("keys")?.length() ?: 0) > 0
        }
        if (!hasHttp) return
        val interval = when (subAuto) {
            1 -> 0L
            2 -> 60L * 60 * 1000
            3 -> subAutoMin.coerceIn(5, 10080) * 60L * 1000
            4 -> 12L * 60 * 60 * 1000
            else -> 24L * 60 * 60 * 1000
        }
        val last = sp.getLong("subAutoAt", 0L)
        if (interval > 0L && last > 0L && System.currentTimeMillis() - last < interval) return
        refreshAllProfiles(true)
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
        invalidateIndex()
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
        invalidateIndex()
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

    // Оставить только ключи с рабочим пингом (мс). Работает и во время очереди пинга:
    // очередь при этом сразу останавливается.
    private fun confirmDeleteNotWorking() {
        var working = 0
        var other = 0
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                if (keys.getJSONObject(i).optString("ping").endsWith("мс")) working++ else other++
            }
        }
        if (other == 0) {
            toast(if (working == 0) "Нет ключей" else "Все ключи рабочие")
            return
        }
        val note = if (pinging) "Очередь пинга будет остановлена. " else ""
        confirm(
            "${note}Оставить только рабочие ключи? Останется: $working, будет удалено: $other.",
            "Удалить",
        ) { deleteNotWorking() }
    }

    private fun deleteNotWorking() {
        if (pinging) {
            pingCancelled = true
            pingStatus = "Отмена…"
        }
        var removed = 0
        val removedIds = mutableSetOf<String>()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            val fresh = JSONArray()
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                if (key.optString("ping").endsWith("мс")) {
                    fresh.put(key)
                } else {
                    removedIds.add(key.optString("id"))
                    removed++
                }
            }
            profile.put("keys", fresh)
        }
        val emptyProfiles = profiles.filter { (it.optJSONArray("keys")?.length() ?: 0) == 0 }
        profiles.removeAll(emptyProfiles)
        invalidateIndex()
        lowerCache.clear()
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
        updateStatus()
        toast("Удалено ключей: $removed")
    }

    private fun confirmDeleteFailedIn(profile: JSONObject) {
        val keys = profile.optJSONArray("keys") ?: return
        var count = 0
        for (i in 0 until keys.length()) {
            if (keys.getJSONObject(i).optString("ping").startsWith("✕")) count++
        }
        if (count == 0) {
            toast("Нет нерабочих ключей")
            return
        }
        confirm("Удалить $count нерабочих ключ(ей) из этого профиля?", "Удалить") {
            deleteInProfile(profile) { it.optString("ping").startsWith("✕") }
        }
    }

    private fun confirmDeleteExceptWorkingIn(profile: JSONObject) {
        val keys = profile.optJSONArray("keys") ?: return
        var working = 0
        var other = 0
        for (i in 0 until keys.length()) {
            if (keys.getJSONObject(i).optString("ping").endsWith("мс")) working++ else other++
        }
        if (other == 0) {
            toast(if (working == 0) "Нет ключей" else "Все ключи рабочие")
            return
        }
        val note = if (pinging) "Очередь пинга будет остановлена. " else ""
        confirm(
            "${note}Оставить только рабочие ключи? Останется: $working, будет удалено: $other.",
            "Удалить",
        ) {
            if (pinging) {
                pingCancelled = true
                pingStatus = "Отмена…"
            }
            deleteInProfile(profile) { it.optString("ping").endsWith("мс") }
        }
    }

    private fun deleteInProfile(profile: JSONObject, keep: (JSONObject) -> Boolean) {
        val keys = profile.optJSONArray("keys") ?: return
        val fresh = JSONArray()
        val removedIds = mutableSetOf<String>()
        for (i in 0 until keys.length()) {
            val key = keys.getJSONObject(i)
            if (keep(key)) fresh.put(key) else removedIds.add(key.optString("id"))
        }
        profile.put("keys", fresh)
        if (fresh.length() == 0) profiles.remove(profile)
        invalidateIndex()
        lowerCache.clear()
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
        updateStatus()
        toast("Удалено ключей: ${removedIds.size}")
    }

    private fun showDeleteSomeKeys(profile: JSONObject) {
        val keys = profile.optJSONArray("keys") ?: return
        val ids = mutableListOf<String>()
        val names = mutableListOf<String>()
        for (i in 0 until keys.length()) {
            val key = keys.getJSONObject(i)
            ids.add(key.optString("id"))
            names.add(key.optString("name", "Ключ"))
        }
        if (ids.isEmpty()) {
            toast("Нет ключей")
            return
        }
        val checked = BooleanArray(ids.size)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Удалить несколько ключей")
            .setMultiChoiceItems(names.toTypedArray(), checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Удалить", null)
            .setNegativeButton("Отмена", null)
            .create()
        dialog.show()
        styleDialog(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val removeIds = mutableSetOf<String>()
            for (i in ids.indices) if (checked[i]) removeIds.add(ids[i])
            if (removeIds.isEmpty()) {
                toast("Ничего не выбрано")
            } else {
                dialog.dismiss()
                deleteIdsFromProfile(profile, removeIds)
            }
        }
    }

    private fun deleteIdsFromProfile(profile: JSONObject, removeIds: Set<String>) {
        val keys = profile.optJSONArray("keys") ?: return
        val fresh = JSONArray()
        for (i in 0 until keys.length()) {
            val key = keys.getJSONObject(i)
            if (key.optString("id") !in removeIds) fresh.put(key)
        }
        profile.put("keys", fresh)
        if (fresh.length() == 0) profiles.remove(profile)
        invalidateIndex()
        lowerCache.clear()
        if (selectedId in removeIds) {
            selectedId = firstKey()?.optString("id") ?: ""
            if (Main.state == "on" || Main.state == "connecting") {
                runCatching { startService(Intent(this, VpnSvc::class.java).setAction("stop")) }
            }
        }
        if (expandedId in removeIds) expandedId = ""
        ensureSelection()
        save()
        renderList()
        updateStatus()
        toast("Удалено ключей: ${removeIds.size}")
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
        invalidateIndex()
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
        invalidateIndex()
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
        refreshSelectionInPlace()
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
        if (!Data.loaded) {
            toast("Загрузка…")
            return
        }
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
        return runCatching {
            Cfg.build(
                cfg,
                ruDirect = ruDirect,
                dnsMode = dnsMode,
                mtu = mtu,
                stack = stack,
                logLevel = logLevel,
                dnsStrategy = dnsStrategy,
                blockIpv6 = blockIpv6,
                autoDetect = autoDetect,
                localDirect = localDirect,
                directDomains = routeDirect,
                proxyDomains = routeProxy,
                sniff = sniff,
            )
        }.getOrNull() ?: run {
            toast("Ошибка конфигурации")
            null
        }
    }

    // Автопереключение: выбирает рабочий ключ с лучшим пингом и поднимает VPN на нём.
    private fun switchToWorkingKey() {
        if (!Data.loaded || pinging) return
        val currentId = selectedId
        var best: JSONObject? = null
        var bestWeight = Int.MAX_VALUE
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                if (key.optString("id") == currentId) continue
                val ping = key.optString("ping")
                if (!ping.endsWith("мс")) continue
                val weight = pingWeight(ping)
                if (weight < bestWeight) {
                    bestWeight = weight
                    best = key
                }
            }
        }
        val next = best
        if (next == null) {
            toast("Связь пропала: рабочих ключей для переключения нет")
            return
        }
        val cfg = buildCfg(next) ?: return
        selectedId = next.optString("id")
        expandedId = ""
        save()
        renderList()
        updateStatus()
        toast("Связь пропала — переключаюсь на «${next.optString("name", "Ключ")}»")
        Thread {
            stopVpnBlocking()
            startVpn(cfg)
        }.start()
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

    // Уходя с экрана, дописываем отложенное сохранение и ждём фоновую запись.
    override fun onPause() {
        Main.listener = null
        uiHandler.removeCallbacks(failoverRunnable)
        if (saveScheduled) flushSaveNow()
        super.onPause()
        flushSave(800)
    }

    private fun flushSave(timeoutMs: Long) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val working = synchronized(saveLock) { saveRunning || pendingSave != null }
            if (!working) return
            runCatching { Thread.sleep(15) }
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
            REQ_QR_SAVE -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) writeQr(uri)
            }
            REQ_QR_IMPORT -> {
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) readQrImport(uri)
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

    // Хост резолвится один раз и кэшируется: в замер пинга попадает только TCP-хендшейк.
    private fun resolveHost(host: String): InetAddress? {
        val now = SystemClock.elapsedRealtime()
        val cached = dnsCache[host]
        if (cached != null && now - cached.at < 5 * 60 * 1000L) return cached.address
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return null
        dnsCache[host] = Resolved(address, now)
        return address
    }

    // Пинг — обычное TCP-соединение с хостом: не требует запуска ядра,
    // поэтому не выключает VPN и не зависит от Clash API.
    private fun tcpPingHost(host: String, port: Int, timeout: Int): String {
        if (host.isEmpty() || port <= 0) return "✕"
        val address = resolveHost(host) ?: return "✕"
        val start = SystemClock.elapsedRealtime()
        return try {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(address, port), timeout)
            }
            val ms = (SystemClock.elapsedRealtime() - start).toInt()
            if (ms < 1) "1 мс" else "$ms мс"
        } catch (e: Throwable) {
            "✕"
        }
    }

    private fun tcpPing(link: String, timeout: Int): String {
        val parsed = runCatching { Parser.link(link) }.getOrNull() ?: return "✕"
        val host = parsed.optString("server")
        val port = parsed.optInt("server_port", 0)
        return tcpPingHost(host, port, timeout)
    }

    // ---- двойной пинг (проверка обхода белых списков) ----

    private data class DualItem(val target: PingTarget, val cfg: String?)

    private fun dualPingSingle(keyId: String) {
        val key = findKey(keyId) ?: return
        val target = PingTarget(key.optString("id"), key.optString("name", "Ключ"), key.optString("link"))
        dualPing(listOf(target))
    }

    private fun dualPingAll() {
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
        dualPing(targets)
    }

    private fun dualPing(targets: List<PingTarget>) {
        if (pinging) {
            toast("Идёт проверка…")
            return
        }
        if (!Data.loaded) {
            toast("Загрузка…")
            return
        }
        if (!dualReady()) {
            toast("Сначала задайте 2 сайта в настройках")
            return
        }
        if (targets.isEmpty()) {
            toast("Нет ключей")
            return
        }
        if (Main.state == "on" || Main.state == "connecting") {
            confirm("Для двойного пинга нужно выключить VPN. Выключить?", "Выключить") {
                prepareDual(targets)
            }
        } else {
            prepareDual(targets)
        }
    }

    private fun prepareDual(targets: List<PingTarget>) {
        val internet = parseTarget(dualInternet)
        val white = parseTarget(dualWhite)
        if (internet == null || white == null) {
            toast("Проверьте ссылки в точной настройке")
            return
        }
        // Конфигурации собираем на главном потоке: buildCfg умеет показывать toast.
        val items = targets.map { t ->
            DualItem(t, findKey(t.id)?.let { buildCfg(it) })
        }
        withVpnPermission { runDualPing(items, internet, white) }
    }

    private fun waitVpnState(timeoutMs: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (pingCancelled) return false
            val st = Main.state
            if (st == "on") return true
            if (st.startsWith("Ошибка")) return false
            runCatching { Thread.sleep(100) }
        }
        return Main.state == "on"
    }

    private fun runDualPing(items: List<DualItem>, internet: Pair<String, Int>, white: Pair<String, Int>) {
        pinging = true
        pingCancelled = false
        pingStatus = "Двойной пинг: проверка без VPN…"
        updateStatus()
        val timeout = pingTimeout
        Thread {
            var report: String? = null
            try {
                // 1. VPN должен быть выключен — проверяем, есть ли интернет напрямую.
                stopVpnBlocking()
                dnsCache.clear()
                val directInternet = httpCheck(dualInternet, timeout)
                pingStatus = "Двойной пинг: сайт из белых списков…"
                runOnUiThread { updateStatus() }
                val directWhite = httpCheck(dualWhite, timeout)
                if (pingCancelled) {
                    report = "Двойной пинг отменён."
                } else if (directInternet != "✕") {
                    // Интернет есть без VPN → белые списки сейчас не действуют.
                    report = "Белый Списки сейчас не включены. В данный момент связь ими не глушат."
                } else if (directWhite == "✕") {
                    report = "Нет связи: не отвечают ни сайт проверки интернета, ни сайт из Белых Списков.\n\n" +
                        "Интернет напрямую: ✕\nСайт из Белых Списков: ✕"
                } else if (neutralInternetWorks(timeout)) {
                    // Интернет без VPN в целом работает → дело в блокировке первого сайта,
                    // а не в белых списках.
                    report = "Белые Списки не включены: интернет без VPN работает, просто указанный сайт не отвечает.\n\n" +
                        "Похоже, он заблокирован (чёрные списки). Проверьте первый адрес:\n$dualInternet"
                } else {
                    // 2. Белые списки включены: гоняем интернет-сайт через VPN по каждому ключу.
                    val lines = mutableListOf<String>()
                    var working = 0
                    var index = 0
                    for (item in items) {
                        if (pingCancelled) break
                        index++
                        pingStatus = "Двойной пинг: $index из ${items.size}…"
                        runOnUiThread { updateStatus() }
                        var value = "✕"
                        val cfg = item.cfg
                        if (cfg != null) {
                            runOnUiThread { runCatching { startVpn(cfg) } }
                            if (waitVpnState(20000)) {
                                runCatching { Thread.sleep(350) }
                                dnsCache.clear()
                                value = httpCheck(dualInternet, timeout)
                            }
                            stopVpnBlocking()
                            if (pingCancelled) break
                        }
                        if (value != "✕") working++
                        lines.add("• ${item.target.name} — $value")
                        val id = item.target.id
                        val now = System.currentTimeMillis()
                        runOnUiThread {
                            val key = findKey(id)
                            key?.put("ping", value)
                            key?.put("pingAt", now)
                            showPing(id, value)
                        }
                    }
                    val summary = when {
                        working == items.size -> "Обход Белых Списков работает на всех ключах: $working из ${items.size}."
                        working > 0 -> "Обход Белых Списков работает на части ключей: $working из ${items.size}."
                        else -> "Обход Белых Списков не работает ни на одном ключе (0 из ${items.size})."
                    }
                    report = "Белые Списки включены.\n" +
                        "Интернет напрямую: ✕\n" +
                        "Сайт из Белых Списков: $directWhite\n\n" +
                        "Через VPN (пинг до интернета):\n" +
                        lines.joinToString("\n") +
                        "\n\n" + summary
                }
            } catch (e: Throwable) {
                report = "Ошибка проверки: ${e.message ?: "неизвестно"}"
            } finally {
                val cancelled = pingCancelled
                runCatching { stopVpnBlocking() }
                pinging = false
                pingCancelled = false
                pingStatus = ""
                val finalReport = if (cancelled) "Двойной пинг отменён." else report
                runOnUiThread {
                    save()
                    if (!isFinishing) {
                        renderList()
                        updateStatus()
                        if (finalReport != null) showDualReport(finalReport)
                    }
                }
            }
        }.start()
    }

    private fun showDualReport(message: String) {
        val dialog = AlertDialog.Builder(this)
            .setTitle("Двойной пинг")
            .setMessage(message)
            .setPositiveButton("Ок", null)
            .create()
        dialog.show()
        styleDialog(dialog)
    }

    private fun startPing(targets: List<PingTarget>) {
        if (targets.isEmpty() || pinging) return
        pinging = true
        pingCancelled = false
        val total = targets.size
        pingStatus = if (total == 1) "Пинг: ${targets[0].name}…" else "Пинг: 0 из $total…"
        for (target in targets) {
            findKey(target.id)?.put("ping", "…")
            showPing(target.id, "…")
        }
        updateStatus()
        val timeout = pingTimeout
        val threads = minOf(PING_BATCH, pingThreads, total).coerceAtLeast(1)
        Thread {
            val results = ConcurrentHashMap<String, String>()
            val done = AtomicInteger(0)
            val pool = Executors.newFixedThreadPool(threads)
            try {
                // Очередь по PING_BATCH ключей: меньше параллельных задач и отзывчивый UI.
                var i = 0
                while (i < total && !pingCancelled) {
                    val end = minOf(i + PING_BATCH, total)
                    val latch = CountDownLatch(end - i)
                    for (j in i until end) {
                        val target = targets[j]
                        pool.execute {
                            if (!pingCancelled) {
                                val value = tcpPing(target.link, timeout)
                                if (!pingCancelled) {
                                    results[target.id] = value
                                    runOnUiThread { if (!pingCancelled) showPing(target.id, value) }
                                    val finished = done.incrementAndGet()
                                    if (total > 1) pingStatus = "Пинг: $finished из $total…"
                                }
                            }
                            latch.countDown()
                        }
                    }
                    while (!latch.await(100, TimeUnit.MILLISECONDS)) {
                        if (pingCancelled) break
                    }
                    i = end
                }
            } catch (e: Throwable) {
                // Отмена или сбой — не страшно.
            } finally {
                pool.shutdownNow()
                val cancelled = pingCancelled
                pinging = false
                pingCancelled = false
                pingStatus = ""
                val now = System.currentTimeMillis()
                runOnUiThread {
                    for (target in targets) {
                        val value = results[target.id]
                        when {
                            value != null -> {
                                findKey(target.id)?.let { key ->
                                    key.put("ping", value)
                                    key.put("pingAt", now)
                                }
                                showPing(target.id, value)
                            }
                            cancelled -> {
                                // Не успели проверить — пусто, такие ключи уходят в конец.
                                findKey(target.id)?.let { key ->
                                    key.put("ping", "")
                                    key.remove("pingAt")
                                }
                                showPing(target.id, "")
                            }
                            else -> {
                                findKey(target.id)?.let { key ->
                                    key.put("ping", "✕")
                                    key.put("pingAt", now)
                                }
                                showPing(target.id, "✕")
                            }
                        }
                    }
                    save()
                    renderList()
                    updateStatus()
                }
            }
        }.start()
    }

    private fun cancelPing() {
        if (!pinging) return
        pingCancelled = true
        pingStatus = "Отмена…"
        updateStatus()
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

    // Индекс id → ключ/профиль. Строится один раз после изменений, поэтому поиск
    // ключа при пинге и выборе — за O(1), а не перебор всех ключей.
    private fun invalidateIndex() {
        indexValid = false
    }

    private fun ensureIndex() {
        if (indexValid) return
        keyById.clear()
        profileByKeyId.clear()
        for (profile in profiles) {
            val keys = profile.optJSONArray("keys") ?: continue
            for (i in 0 until keys.length()) {
                val key = keys.getJSONObject(i)
                val id = key.optString("id")
                keyById[id] = key
                profileByKeyId[id] = profile
            }
        }
        indexValid = true
    }

    private fun findKey(id: String): JSONObject? {
        if (id.isEmpty()) return null
        ensureIndex()
        return keyById[id]
    }

    private fun findProfileOfKey(keyId: String): JSONObject? {
        ensureIndex()
        return profileByKeyId[keyId]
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
        private const val REQ_QR_SAVE = 12
        private const val REQ_QR_IMPORT = 13
        private const val PAGE_SIZE = 25
        private const val RENDER_STEP = 5
        private const val PING_BATCH = 10
        private const val SEARCH_LIMIT = 100
        private const val DEFAULT_DUAL_INTERNET = "https://www.reddit.com/r/"
        private const val DEFAULT_DUAL_WHITE = "https://web.max.ru/"
    }
}
