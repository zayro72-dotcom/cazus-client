package app.lite
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.DnsResolver
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.system.OsConstants
import android.util.Log
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification as BoxNotification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import io.nekohasekai.libbox.NetworkInterface as BoxNetworkInterface
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface as JavaNetworkInterface
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class VpnSvc : VpnService(), PlatformInterface, CommandServerHandler {
    @Volatile private var server: CommandServer? = null
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var starting = false
    @Volatile private var stopping = false
    private val lock = Any()
    private var protocolReady = false

    // Physical (non-VPN) default network monitor
    @Volatile private var defaultNetwork: Network? = null
    private var netCallback: ConnectivityManager.NetworkCallback? = null
    private var netThread: HandlerThread? = null
    private var listener: InterfaceUpdateListener? = null
    private var lastInterfaceKey: String? = null
    private var lastIfName: String? = null
    @Volatile private var currentCfg: String? = null
    private var lastReloadAt = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            stopVpn(true)
            return START_NOT_STICKY
        }
        val cfg = intent?.getStringExtra("cfg")
        if (cfg.isNullOrEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat(buildNotification("VPN запускается…"))
        if (starting || server != null) return START_NOT_STICKY
        currentCfg = cfg
        starting = true
        stopping = false
        Main.state = "connecting"
        Thread {
            try {
                setupLibbox()
                val s = CommandServer(this, this)
                s.start()
                synchronized(lock) { server = s }
                s.startOrReloadService(cfg, OverrideOptions().apply { setAutoRedirect(false) })
                if (stopping) {
                    closeBox()
                    return@Thread
                }
                starting = false
                Main.state = "on"
                updateNotification("VPN активен")
            } catch (e: Throwable) {
                starting = false
                closeBox()
                Main.state = "Ошибка: ${e.message ?: e.javaClass.simpleName}"
                Handler(Looper.getMainLooper()).post {
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    stopSelf()
                }
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun setupLibbox() {
        if (protocolReady) return
        val d = filesDir.absolutePath
        val o = SetupOptions()
        o.setBasePath(d)
        o.setWorkingPath(d)
        o.setTempPath(cacheDir.absolutePath)
        o.setFixAndroidStack(true)
        Libbox.setup(o)
        protocolReady = true
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel("v") == null) {
                nm.createNotificationChannel(NotificationChannel("v", "VPN", NotificationManager.IMPORTANCE_LOW))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun buildNotification(text: String): Notification {
        ensureChannel()
        val b: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            b = Notification.Builder(this, "v")
        } else {
            @Suppress("DEPRECATION")
            b = Notification.Builder(this)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, VpnSvc::class.java).setAction("stop"),
            flags,
        )
        return b.setContentTitle("Казус").setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Отключить", stop)
            .build()
    }

    private fun startForegroundCompat(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun updateNotification(text: String) {
        runCatching { getSystemService(NotificationManager::class.java).notify(1, buildNotification(text)) }
    }

    private fun stopVpn(userStop: Boolean) {
        stopping = true
        starting = false
        Thread {
            closeBox()
            Handler(Looper.getMainLooper()).post {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                if (userStop) Main.state = "off"
            }
        }.start()
    }

    private fun closeBox() {
        closeNetMonitor()
        val s: CommandServer?
        val pfd: ParcelFileDescriptor?
        synchronized(lock) {
            s = server
            server = null
            pfd = tun
            tun = null
        }
        if (s != null) runCatching { s.closeService() }
        if (pfd != null) runCatching { pfd.close() }
        if (s != null) runCatching { s.close() }
        Main.tunOpen = false
    }

    override fun onRevoke() {
        stopVpn(true)
        super.onRevoke()
    }

    override fun onDestroy() {
        stopping = true
        closeBox()
        currentCfg = null
        if (Main.state == "on" || Main.state == "connecting") Main.state = "off"
        super.onDestroy()
    }

    // ---- CommandServerHandler ----

    override fun serviceStop() {
        stopVpn(true)
    }

    override fun serviceReload() {}

    override fun getSystemProxyStatus(): SystemProxyStatus =
        SystemProxyStatus().apply { setAvailable(false); setEnabled(false) }

    override fun setSystemProxyEnabled(enabled: Boolean) {}

    override fun triggerNativeCrash() {}

    override fun writeDebugMessage(message: String?) {}

    override fun connectSSHAgent(): Int = -1

    // ---- PlatformInterface ----

    private val localResolver = LocalResolverImpl()

    override fun localDNSTransport(): LocalDNSTransport? = localResolver

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        if (!protect(fd)) throw IllegalStateException("protect fd $fd failed")
    }

    override fun openTun(options: TunOptions): Int {
        val b = Builder().setSession("Cazus").setMtu(options.getMTU())
        // «Только выбранные приложения»: пустой список = весь трафик в VPN.
        val allowed = getSharedPreferences("lite", MODE_PRIVATE).getStringSet("apps", emptySet()) ?: emptySet()
        for (pkg in allowed) runCatching { b.addAllowedApplication(pkg) }
        // Себя тоже пропускаем в туннель, иначе двойной пинг из приложения пойдёт мимо VPN.
        if (allowed.isNotEmpty() && packageName !in allowed) {
            runCatching { b.addAllowedApplication(packageName) }
        }
        val a4 = options.getInet4Address()
        while (a4.hasNext()) {
            val p = a4.next()
            b.addAddress(p.address(), p.prefix())
        }
        val a6 = options.getInet6Address()
        while (a6.hasNext()) {
            val p = a6.next()
            b.addAddress(p.address(), p.prefix())
        }
        var hasV4Route = false
        val r4 = options.getInet4RouteAddress()
        while (r4.hasNext()) {
            val p = r4.next()
            b.addRoute(p.address(), p.prefix())
            hasV4Route = true
        }
        if (!hasV4Route) b.addRoute("0.0.0.0", 0)
        var hasV6Route = false
        val r6 = options.getInet6RouteAddress()
        while (r6.hasNext()) {
            val p = r6.next()
            b.addRoute(p.address(), p.prefix())
            hasV6Route = true
        }
        if (!hasV6Route) b.addRoute("::", 0)
        var hasDns = false
        runCatching {
            val dns = options.getDNSServerAddress()
            while (dns.hasNext()) {
                b.addDnsServer(dns.next())
                hasDns = true
            }
        }
        if (!hasDns) b.addDnsServer("172.19.0.2")
        if (Build.VERSION.SDK_INT >= 29) runCatching { b.setMetered(false) }
        synchronized(lock) {
            runCatching { tun?.close() }
            val pfd = b.establish() ?: error("VPN permission denied")
            tun = pfd
            Main.tunOpen = true
            val physical = defaultNetwork
            runCatching { if (physical != null) setUnderlyingNetworks(arrayOf(physical)) else setUnderlyingNetworks(null) }
            return pfd.fd
        }
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        if (Build.VERSION.SDK_INT >= 29) {
            val cm = getSystemService(ConnectivityManager::class.java)
            val uid = cm.getConnectionOwnerUid(
                ipProtocol,
                InetSocketAddress(sourceAddress, sourcePort),
                InetSocketAddress(destinationAddress, destinationPort),
            )
            if (uid == Process.INVALID_UID) throw IllegalStateException("connection owner not found")
            val owner = ConnectionOwner()
            owner.setUserId(uid)
            return owner
        }
        return Libbox.findConnectionOwner(ipProtocol, sourceAddress, sourcePort, destinationAddress, destinationPort)
    }

    override fun startDefaultInterfaceMonitor(l: InterfaceUpdateListener) {
        synchronized(lock) {
            closeNetMonitorLocked()
            listener = l
            lastInterfaceKey = null
            val cm = getSystemService(ConnectivityManager::class.java)
            val thread = HandlerThread("lite-net").also { it.start() }
            netThread = thread
            val handler = Handler(thread.looper)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { updateDefaultInterface() }
                override fun onLost(network: Network) { updateDefaultInterface() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { updateDefaultInterface() }
            }
            netCallback = cb
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            try {
                cm.registerNetworkCallback(request, cb, handler)
            } catch (e: Throwable) {
                Log.w("Cazus", "register network callback failed", e)
            }
        }
        updateDefaultInterface()
    }

    override fun closeDefaultInterfaceMonitor(l: InterfaceUpdateListener) {
        synchronized(lock) {
            if (listener === l) closeNetMonitorLocked()
        }
    }

    private fun closeNetMonitor() {
        synchronized(lock) { closeNetMonitorLocked() }
    }

    private fun closeNetMonitorLocked() {
        val cb = netCallback
        netCallback = null
        if (cb != null) {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) }
        }
        val t = netThread
        netThread = null
        if (t != null) runCatching { t.quitSafely() }
        listener = null
        defaultNetwork = null
        lastInterfaceKey = null
        lastIfName = null
    }

    private fun updateDefaultInterface() {
        val l = synchronized(lock) { listener } ?: return
        val cm = getSystemService(ConnectivityManager::class.java)
        val chosen = pickPhysicalNetwork(cm)
        if (chosen == null) {
            defaultNetwork = null
            lastIfName = null
            runCatching { setUnderlyingNetworks(null) }
            val key = ""
            if (lastInterfaceKey != key) {
                lastInterfaceKey = key
                runCatching { l.updateDefaultInterface("", -1, false, false) }
            }
            return
        }
        val lp = cm.getLinkProperties(chosen)
        val caps = cm.getNetworkCapabilities(chosen)
        val name = lp?.interfaceName
        if (name.isNullOrEmpty()) {
            defaultNetwork = null
            return
        }
        var idx = -1
        for (i in 0 until 10) {
            idx = runCatching { JavaNetworkInterface.getByName(name).index }.getOrDefault(-1)
            if (idx >= 0) break
            try { Thread.sleep(100) } catch (_: InterruptedException) { break }
        }
        if (idx < 0) return
        defaultNetwork = chosen
        runCatching { setUnderlyingNetworks(arrayOf(chosen)) }
        val expensive = caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val key = "$name/$idx/$expensive"
        if (lastInterfaceKey != key) {
            lastInterfaceKey = key
            val previous = lastIfName
            lastIfName = name
            runCatching { l.updateDefaultInterface(name, idx, expensive, false) }
            if (previous != null && previous != name) reloadOnNetworkChange()
        }
    }

    // При переключении Wi-Fi ↔ мобильная сеть перезапускаем ядро, иначе туннель «залипает».
    private fun reloadOnNetworkChange() {
        val cfg = currentCfg ?: return
        if (Main.state != "on") return
        if (!getSharedPreferences("lite", MODE_PRIVATE).getBoolean("reloadOnNet", true)) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastReloadAt < 5000L) return
        lastReloadAt = now
        Thread {
            runCatching {
                server?.startOrReloadService(cfg, OverrideOptions().apply { setAutoRedirect(false) })
            }
        }.start()
    }

    private fun pickPhysicalNetwork(cm: ConnectivityManager): Network? {
        var best: Network? = null
        var bestScore = -1
        for (n in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(n) ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            val lp = cm.getLinkProperties(n) ?: continue
            if (lp.interfaceName.isNullOrEmpty()) continue
            var score = 0
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) score += 4
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) score += 2
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) score += 1
            if (score > bestScore) {
                bestScore = score
                best = n
            }
        }
        return best
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val cm = getSystemService(ConnectivityManager::class.java)
        val javaIfs = runCatching {
            Collections.list(JavaNetworkInterface.getNetworkInterfaces())
        }.getOrDefault(emptyList())
        val result = mutableListOf<BoxNetworkInterface>()
        for (network in cm.allNetworks) {
            val lp = cm.getLinkProperties(network) ?: continue
            val caps = cm.getNetworkCapabilities(network) ?: continue
            val name = lp.interfaceName ?: continue
            val jif = javaIfs.firstOrNull { it.name == name } ?: continue
            val bi = BoxNetworkInterface()
            bi.setName(name)
            bi.setIndex(jif.index)
            runCatching { bi.setMTU(jif.mtu) }
            bi.setType(
                when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Libbox.InterfaceTypeWIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> Libbox.InterfaceTypeCellular
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> Libbox.InterfaceTypeEthernet
                    else -> Libbox.InterfaceTypeOther
                },
            )
            bi.setAddresses(StringArray(jif.interfaceAddresses.map { it.toPrefix() }))
            bi.setDNSServer(StringArray(lp.dnsServers.mapNotNull { it.hostAddress }))
            bi.setGateway(StringArray(
                lp.routes
                    .filter { it.destination.prefixLength == 0 }
                    .mapNotNull { it.gateway }
                    .filterNot { it.isAnyLocalAddress }
                    .mapNotNull { it.hostAddress },
            ))
            var flags = 0
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                flags = flags or OsConstants.IFF_UP or OsConstants.IFF_RUNNING
            }
            if (jif.isLoopback) flags = flags or OsConstants.IFF_LOOPBACK
            if (jif.isPointToPoint) flags = flags or OsConstants.IFF_POINTOPOINT
            if (runCatching { jif.supportsMulticast() }.getOrDefault(false)) flags = flags or OsConstants.IFF_MULTICAST
            bi.setFlags(flags)
            bi.setMetered(!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            result.add(bi)
        }
        return InterfaceIterator(result.iterator())
    }

    override fun underNetworkExtension(): Boolean = false

    override fun underAppStore(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun readWIFIState(): WIFIState? = null

    override fun clearDNSCache() {}

    override fun sendNotification(notification: BoxNotification) {}

    override fun cancelNotification(identifier: String, typeID: Int) {}

    override fun startNeighborMonitor(l: NeighborUpdateListener) {}

    override fun closeNeighborMonitor(l: NeighborUpdateListener) {}

    override fun registerMyInterface(name: String) {}

    override fun usePlatformShell(): Boolean = false

    override fun checkPlatformShell() {}

    override fun openShellSession(
        user: PlatformUser,
        command: String,
        environ: StringIterator,
        term: String,
        rows: Int,
        cols: Int,
    ): ShellSession {
        throw UnsupportedOperationException("unsupported")
    }

    override fun lookupUser(username: String): PlatformUser {
        throw UnsupportedOperationException("unsupported")
    }

    override fun lookupSFTPServer(): String {
        throw UnsupportedOperationException("unsupported")
    }

    override fun readSystemSSHHostKey(): String {
        throw UnsupportedOperationException("unsupported")
    }

    override fun tailscaleHostname(): String = ""

    override fun usePlatformBridge(): Boolean = false

    override fun createBridge(options: BridgeOptions): BridgeSession {
        throw UnsupportedOperationException("unsupported")
    }

    // ---- helpers / iterators ----

    private fun java.net.InterfaceAddress.toPrefix(): String = if (address is Inet6Address) {
        "${Inet6Address.getByAddress(address.address).hostAddress}/$networkPrefixLength"
    } else {
        "${address.hostAddress}/$networkPrefixLength"
    }

    class StringArray(private val values: List<String>) : StringIterator {
        private var i = 0
        override fun len(): Int = values.size
        override fun hasNext(): Boolean = i < values.size
        override fun next(): String = values[i++]
    }

    private class InterfaceIterator(private val it: Iterator<BoxNetworkInterface>) : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = it.hasNext()
        override fun next(): BoxNetworkInterface = it.next()
    }

    private inner class LocalResolverImpl : LocalDNSTransport {
        private val executor = Executors.newCachedThreadPool()

        override fun raw(): Boolean = false

        override fun lookup(ctx: ExchangeContext, network: String, domain: String) {
            val name = domain.trimEnd('.')
            if (name.isEmpty()) {
                ctx.errorCode(3)
                return
            }
            val net = defaultNetwork ?: runCatching {
                pickPhysicalNetwork(getSystemService(ConnectivityManager::class.java))
            }.getOrNull()?.also { defaultNetwork = it }
            if (Build.VERSION.SDK_INT >= 29 && net != null) {
                val latch = CountDownLatch(1)
                val done = AtomicBoolean(false)
                val complete = { rcode: Int, addrs: List<String> ->
                    if (done.compareAndSet(false, true)) {
                        if (rcode == 0) ctx.success(addrs.joinToString("\n")) else ctx.errorCode(rcode)
                        latch.countDown()
                    }
                }
                val type = if (network.endsWith("6")) DnsResolver.TYPE_AAAA else DnsResolver.TYPE_A
                val signal = CancellationSignal()
                val callback = object : DnsResolver.Callback<Collection<InetAddress>> {
                    override fun onAnswer(answer: Collection<InetAddress>, rcode: Int) {
                        @Suppress("UNCHECKED_CAST")
                        val addrs = (answer as Collection<InetAddress?>).mapNotNull { it?.hostAddress }
                        complete(rcode, addrs)
                    }

                    override fun onError(error: DnsResolver.DnsException) {
                        complete(if (error.cause is UnknownHostException) 3 else 2, emptyList())
                    }
                }
                try {
                    DnsResolver.getInstance().query(
                        net,
                        name,
                        type,
                        DnsResolver.FLAG_NO_RETRY,
                        executor,
                        signal,
                        callback,
                    )
                } catch (e: Throwable) {
                    complete(2, emptyList())
                }
                if (!latch.await(12, TimeUnit.SECONDS)) complete(2, emptyList())
            } else {
                try {
                    val all = if (net != null) net.getAllByName(name) else InetAddress.getAllByName(name)
                    val addrs = all.mapNotNull { it.hostAddress }.filter {
                        if (network.endsWith("6")) it.contains(":") else !it.contains(":")
                    }
                    ctx.success(addrs.joinToString("\n"))
                } catch (e: UnknownHostException) {
                    ctx.errorCode(3)
                } catch (e: Throwable) {
                    ctx.errorCode(2)
                }
            }
        }

        override fun exchange(ctx: ExchangeContext, message: ByteArray) {
            throw UnsupportedOperationException("unsupported")
        }
    }
}

object Main {
    @Volatile private var current = "off"
    @Volatile var tunOpen = false

    // Activity подписывается на смену состояния, чтобы не опрашивать сервис таймером.
    @Volatile var listener: (() -> Unit)? = null

    var state: String
        get() = current
        set(value) {
            if (current == value) return
            current = value
            val l = listener ?: return
            Handler(Looper.getMainLooper()).post { l() }
        }
}
