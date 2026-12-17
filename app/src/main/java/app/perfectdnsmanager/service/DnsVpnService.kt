package app.perfectdnsmanager.service

import androidx.core.content.edit
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.StructPollfd
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.core.app.NotificationCompat
import app.perfectdnsmanager.MainActivity
import app.perfectdnsmanager.R
import app.perfectdnsmanager.data.DnsProfile
import app.perfectdnsmanager.data.DnsType
import app.perfectdnsmanager.util.ClassicDns
import app.perfectdnsmanager.data.DnsRewriteRepository
import app.perfectdnsmanager.data.DnsRewriteIndex
import app.perfectdnsmanager.util.DnsMessages
import app.perfectdnsmanager.util.PrivateDnsGuard
import app.perfectdnsmanager.data.DnsPrefilterRepository
import app.perfectdnsmanager.util.ProfileValidation
import app.perfectdnsmanager.util.DnsWire
import app.perfectdnsmanager.util.redactDnsUrl
import okhttp3.Dns
import app.perfectdnsmanager.util.DohTransport
import okhttp3.OkHttpClient
import java.io.FileOutputStream
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

/**
 * VPN DNS Proxy v34
 *
 * v34 : DoH via OkHttp (HTTP/2), sockets protégés via protect()
 */
class DnsVpnService : VpnService() {

    private var activeStartId = 0
    private var vpnInterface: ParcelFileDescriptor? = null
    private var dnsServer: String = "1.1.1.1"
    private var dnsServerSecondary: String? = null
    private var primaryV6: String? = null
    private var secondaryV6: String? = null
    @Volatile private var isRunning = false
    private var tunReaderThread: Thread? = null
    private var tunOut: FileOutputStream? = null
    private val tunOutLock = Any()

    private var doqClient: DoQClient? = null
    private var doh3Client: DoH3Client? = null
    private class Upstream(val endpoint: String, ipv6: String?) {
        val classic = if (ProfileValidation.isIpv4(endpoint)) ClassicDns(endpoint, ipv6) else null
    }
    private val upstreamMap = ConcurrentHashMap<String, Upstream>()

    /**
     * Pool BORNÉ pour les requêtes DoH/DoQ. Avant, chaque requête DNS créait
     * un `Thread` brut : sous charge (apps bavardes, retries), le nombre de
     * threads + connexions TLS explosait → épuisement mémoire/FD → plus aucune
     * réponse DNS écrite → « plus d'internet ». Un pool fixe borne la
     * concurrence et recycle les threads.
     */
    private var queryExecutor: java.util.concurrent.ThreadPoolExecutor? = null

    private val control = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val generation = java.util.concurrent.atomic.AtomicLong()
    @Volatile private var sessionGeneration = 0L
    @Volatile private var destroyed = false

    /**
     * Split-horizon DNS : hostname (lowercase) → IPv4 (4 octets) du/des serveur(s)
     * DoQ, pré-résolus via bootstrap protégé. Quand kwik résout le hostname du
     * serveur DoQ, la requête tombe ici (onTunPacket) et on répond DIRECTEMENT
     * depuis cette map au lieu de la forwarder → pas de récursion → kwik peut
     * valider le certificat contre le hostname (SNI correct). Cf. DoQClient.
     */
    private val localDnsMap = ConcurrentHashMap<String, LocalDns>()

    /** Entrée split-horizon : IP pré-résolue + date, pour ne pas l'épingler à vie. */
    private data class LocalDns(val ipv4: ByteArray, val at: Long)

    /**
     * Durée de vie d'une entrée split-horizon. Sans elle, l'IP d'un serveur DoQ
     * restait épinglée pour TOUTE la session VPN : un basculement anycast
     * coinçait DoQ jusqu'au redémarrage du tunnel. Alignée sur le TTL de 60 s
     * annoncé dans la réponse synthétisée.
     */
    private val localDnsTtlMs = 60_000L

    /** Enregistre une résolution locale (appelé par DoQClient avant de connecter). */
    fun registerLocalDns(hostname: String, ipv4: ByteArray) {
        if (ipv4.size == 4) localDnsMap[hostname.lowercase()] = LocalDns(ipv4, System.currentTimeMillis())
    }

    /** OkHttpClient with protected sockets (bypass VPN) and custom DNS resolver */
    private val dohClient = lazy {
        OkHttpClient.Builder()
            .sslSocketFactory(app.perfectdnsmanager.util.DnsTls.socketFactory, app.perfectdnsmanager.util.DnsTls.trustManager)
            .socketFactory(object : SocketFactory() {
                override fun createSocket(): Socket = protectedSocket()

                private fun protectedSocket(local: InetAddress? = null, port: Int = 0): Socket {
                    val socket = Socket()
                    try {
                        // Android creates the native fd lazily. Bind before protect(),
                        // otherwise a fresh Socket has no valid fd and protect returns false.
                        // Binding sends no traffic; protection still precedes connect().
                        socket.bind(java.net.InetSocketAddress(local, port))
                        if (!protect(socket)) throw java.io.IOException("Cannot protect DNS socket")
                        return socket
                    } catch (e: Exception) { socket.close(); throw e }
                }

                private fun connected(host: InetAddress, port: Int, local: InetAddress? = null, localPort: Int = 0): Socket {
                    val socket = protectedSocket(local, localPort)
                    try {
                        socket.connect(java.net.InetSocketAddress(host, port), 5000)
                        return socket
                    } catch (e: Exception) { socket.close(); throw e }
                }
                override fun createSocket(host: String, port: Int): Socket = connected(resolveHostBypass(host).firstOrNull() ?: throw java.net.UnknownHostException(), port)
                override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = connected(resolveHostBypass(host).firstOrNull() ?: throw java.net.UnknownHostException(), port, localHost, localPort)
                override fun createSocket(host: InetAddress, port: Int): Socket = connected(host, port)
                override fun createSocket(host: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = connected(host, port, localAddress, localPort)
            })
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return resolveHostBypass(hostname).ifEmpty {
                        throw java.net.UnknownHostException("Cannot resolve DNS provider")
                    }
                }
            })
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }

    // Local prefilter: immutable snapshots swapped by the control executor.
    private data class TunnelSettings(val blockIpv6: Boolean, val antiDpi: Boolean, val excluded: String?)
    private fun tunnelSettings() = getSharedPreferences("prefs", MODE_PRIVATE).run {
        TunnelSettings(getBoolean("disable_ipv6", false), getBoolean("antidpi_enabled", false),
            getString("excluded_apps_json", null))
    }
    private lateinit var appliedTunnel: TunnelSettings
    private lateinit var appliedFilter: DnsPrefilterRepository.Settings
    private val refreshQueued = java.util.concurrent.atomic.AtomicBoolean()
    private val filters by lazy { DnsPrefilterRepository(this) }
    @Volatile private var antiDpiSession: AntiDpiSession? = null
    private val unboundBackends = ConcurrentHashMap<String, UnboundBackend>()
    @Volatile private var prefilter = app.perfectdnsmanager.data.DnsPrefilter()
    // A preference batch can emit a callback for every key. Reconcile snapshots on
    // the same executor as START/STOP, even when the change arrives during startup.
    private val settingsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val relevant = key == null || key == "disable_ipv6" || key == "antidpi_enabled" ||
            key == "excluded_apps_json" || key.startsWith(DnsPrefilterRepository.PREFIX)
        if (relevant && !destroyed && refreshQueued.compareAndSet(false, true)) {
            control.execute {
                refreshQueued.set(false)
                if (destroyed || !isRunning || sessionGeneration != generation.get()) return@execute
                if (appliedTunnel != tunnelSettings()) {
                    // A more recent user command wins. Reuse the live resolver, not the selection in storage.
                    val expected = sessionGeneration
                    if (!generation.compareAndSet(expected, expected + 1)) return@execute
                    sessionGeneration = expected + 1
                    stopVpn()
                    startVpn(activeStartId)
                } else {
                    val snapshot = filters.settings()
                    if (snapshot != appliedFilter) {
                        try {
                            prefilter = filters.load(snapshot)
                            appliedFilter = snapshot
                        } catch (_: Exception) {
                            Log.e(T, "Cannot reload local DNS prefilter")
                        }
                    }
                }
            }
        }
    }

    // Observe the rules store only while this service exists. Editing a rule must
    // never start a foreground service or overwrite the active DNS notification.
    private val rulesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (!destroyed) control.execute {
            if (isRunning && !destroyed) rewriteRules = DnsRewriteIndex.from(DnsRewriteRepository(this).getAllRules())
        }
    }

    override fun onCreate() {
        super.onCreate()
        getSharedPreferences(DnsRewriteRepository.STORE, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(rulesListener)
        getSharedPreferences("prefs", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(settingsListener)
    }

    @Volatile private var rewriteRules = DnsRewriteIndex.empty()

    // Pending: on stocke aussi le qname original encodé pour restaurer la réponse si rewrite.
    data class Pending(
        val srcIp: ByteArray, val dstIp: ByteArray, val srcPort: Int,
        val wasRewritten: Boolean, val originalQnameEncoded: ByteArray?,
        val generation: Long = 0, val query: ByteArray = byteArrayOf()
    )
    companion object {
        const val ACTION_START = "app.perfectdnsmanager.START_VPN"
        const val ACTION_STOP = "app.perfectdnsmanager.STOP_VPN"
        const val ACTION_RESTART = "app.perfectdnsmanager.RESTART_VPN"
        private const val PRIMARY_V6 = "dns_primary_v6"
        private const val SECONDARY_V6 = "dns_secondary_v6"

        fun putEndpoints(intent: Intent, profile: DnsProfile) {
            intent.putExtra(EXTRA_DNS_PRIMARY, profile.primary)
            intent.putExtra(EXTRA_DNS_SECONDARY, profile.secondary)
            if (profile.type == DnsType.DEFAULT) {
                intent.putExtra(PRIMARY_V6, profile.primaryV6)
                intent.putExtra(SECONDARY_V6, profile.secondaryV6)
            }
        }

        const val EXTRA_DNS_PRIMARY = "dns_primary"
        const val EXTRA_DNS_SECONDARY = "dns_secondary"
        private const val CH_ID = "dns_vpn_channel"
        private const val NOTIF_ID = 1001
        private const val T = "DnsVPN"
        @Volatile var isVpnRunning = false; private set

        /** Instance statique pour accéder à protect() depuis l'extérieur */
        @Volatile var instance: DnsVpnService? = null; private set

        /** Protège un DatagramSocket pour qu'il bypass le VPN tunnel */
        fun protectSocket(socket: java.net.DatagramSocket): Boolean {
            return instance?.protect(socket) ?: false
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, mkNotif(getString(R.string.notif_starting)))
        val requestGeneration = generation.incrementAndGet()
        control.execute {
            if (destroyed || requestGeneration != generation.get()) return@execute
            if (intent?.action == ACTION_STOP) {
                stopVpn(); stopSelfResult(startId); return@execute
            }
            // All launches (including START_STICKY and the system) use this guard.
            stopVpn()
            try {
                val primary: String
                val secondary: String?
                val v6: String?
                val altV6: String?
                if (intent?.action == ACTION_START || intent?.action == ACTION_RESTART) {
                    primary = intent.getStringExtra(EXTRA_DNS_PRIMARY) ?: error("Missing DNS")
                    secondary = intent.getStringExtra(EXTRA_DNS_SECONDARY)
                    v6 = intent.getStringExtra(PRIMARY_V6)
                    altV6 = intent.getStringExtra(SECONDARY_V6)
                } else {
                    val json = getSharedPreferences("prefs", MODE_PRIVATE).getString("selected_profile_json", null)
                        ?: error("Missing saved profile")
                    val profile = com.google.gson.Gson().fromJson(json, app.perfectdnsmanager.data.DnsProfile::class.java)
                    require(ProfileValidation.isUsable(profile) && profile.type != app.perfectdnsmanager.data.DnsType.DOT)
                    primary = profile.primary; secondary = profile.secondary
                    v6 = profile.primaryV6
                    altV6 = profile.secondaryV6
                }
                fun usable(v: String) = ProfileValidation.isIpv4(v) ||
                    ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.DOH, v) ||
                    ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.DOQ, v) ||
                    ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.DOH3, v) ||
                    ProfileValidation.isValidPrimary(app.perfectdnsmanager.data.DnsType.UNBOUND, v)
                require(usable(primary) && (secondary.isNullOrBlank() || usable(secondary)))
                require(!app.perfectdnsmanager.data.UnboundMode.isRecursive(secondary.orEmpty()))
                require(!app.perfectdnsmanager.data.UnboundMode.isRecursive(primary) || secondary.isNullOrBlank())
                val classic = ProfileValidation.isIpv4(primary)
                if (classic) require(listOfNotNull(v6, altV6).all { it.isBlank() || ProfileValidation.isIpv6(it) })
                if (!PrivateDnsGuard.tryDisable(this)) {
                    postPrivateDnsLockedNotification()
                    stopSelfResult(startId); return@execute
                }
                if (destroyed || requestGeneration != generation.get()) return@execute
                primaryV6 = v6?.takeIf { classic && it.isNotBlank() }
                secondaryV6 = altV6?.takeIf { classic && it.isNotBlank() }
                dnsServer = ProfileValidation.normalizeEndpoint(primary)
                dnsServerSecondary = secondary?.takeIf { it.isNotBlank() }?.let(ProfileValidation::normalizeEndpoint)
                sessionGeneration = requestGeneration
                startVpn(startId)
            } catch (e: Exception) {
                Log.w(T, "VPN start refused: ${e.javaClass.simpleName}")
                stopVpn(); stopSelfResult(startId)
            }
        }
        return if (intent?.action == ACTION_STOP) START_NOT_STICKY else START_STICKY
    }

    private fun postPrivateDnsLockedNotification() {
        val pi = PendingIntent.getActivity(this, 2,
            Intent(this, app.perfectdnsmanager.NotificationActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_PRIVATE_DNS_SETTINGS, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(2002, NotificationCompat.Builder(this, CH_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.private_dns_locked_boot)).setContentIntent(pi).setAutoCancel(true).build())
    }

    private fun isDoH(s: String) = s.startsWith("https://", true)
    private fun isDoQ(s: String) = s.startsWith("quic://", true)

    private fun startVpn(startId: Int) {
        activeStartId = startId
        appliedTunnel = tunnelSettings()
        // Garde anti double-start : si une pile VPN tourne déjà (ex. deux ACTION_RESTART
        // rapprochés, ou restart différé + start), on la ferme d'abord — sinon on écrase
        // vpnInterface/tunOut/sockets/executor/doqClient sans les libérer (grosse fuite).
        if (isRunning) stopVpn()
        try {
            Log.i(T, "=== START VPN ===  primary=${redactDnsUrl(dnsServer)}  secondary=${redactDnsUrl(dnsServerSecondary)}")

            // Load local policy before accepting any DNS packets.
            appliedFilter = filters.settings()
            prefilter = filters.load(appliedFilter)
            rewriteRules = DnsRewriteIndex.from(DnsRewriteRepository(this).getAllRules())
            Log.i(T, "Loaded ${rewriteRules.size} DNS rewrite rules.")

            val endpoints = listOfNotNull(dnsServer, dnsServerSecondary).distinct()
            for (endpoint in endpoints) {
                if (endpoint.startsWith("unbound://")) unboundBackends[endpoint] = UnboundBackend.open(this, endpoint)
            }
            // Initialise TLS on the control thread only for profiles using HTTPS.
            if (endpoints.any(::isDoH)) dohClient.value
            if (sessionGeneration != generation.get()) { stopVpn(); return }
            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .setMtu(1500)
                .addAddress("192.0.2.1", 32)
                .setBlocking(false)

            val disableIpv6 = appliedTunnel.blockIpv6

            builder.allowBypass()
            try { builder.allowFamily(OsConstants.AF_INET) } catch (_: Exception) {}
            // Without an IPv6 address/route Android blocks this family by default.
            // Permit bypass when IPv6 blocking is OFF; the ::/0 route below captures it when ON.
            if (!disableIpv6) builder.allowFamily(OsConstants.AF_INET6)

            // Split tunneling : exclure certaines apps du VPN
            val excludedAppsJson = appliedTunnel.excluded
            if (!excludedAppsJson.isNullOrEmpty()) {
                try {
                    val arr = org.json.JSONArray(excludedAppsJson)
                    for (i in 0 until arr.length()) {
                        val pkg = arr.getString(i)
                        try {
                            builder.addDisallowedApplication(pkg)
                            Log.i(T, "Split tunnel: excluded $pkg")
                        } catch (e: Exception) {
                            Log.w(T, "Split tunnel: cannot exclude $pkg: ${e.message}")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(T, "Split tunnel parse error: ${e.message}")
                }
            }

            // IPv6 disable : capturer tout le trafic IPv6 dans le VPN (qui ne le transmet pas)
            if (disableIpv6) {
                try {
                    builder.addAddress("fdfe:dcba:9876::1", 126)
                    builder.addRoute("::", 0)
                    Log.i(T, "IPv6 DISABLED (route ::/0 + AF_INET6)")
                } catch (e: Exception) { Log.w(T, "IPv6 block err: ${e.message}") }
            }

            if (appliedTunnel.antiDpi) {
                // The engine and DNS upstreams share PDM's UID. Excluding our own UID
                // avoids recursion for native Unbound/ByeDPI sockets without root.
                builder.addDisallowedApplication(packageName)
                builder.addRoute("0.0.0.0", 0)
                if (!disableIpv6) {
                    builder.addAddress("fdfe:dcba:9876::1", 126)
                    builder.addRoute("::", 0)
                }
                val engineGeneration = sessionGeneration
                val session = AntiDpiSession(this, { packet ->
                    synchronized(tunOutLock) {
                        if (isRunning && engineGeneration == generation.get()) {
                            try { tunOut?.let { Os.write(it.fd, packet, 0, packet.size) } }
                            catch (e: ErrnoException) { if (e.errno != OsConstants.EAGAIN) throw e }
                        }
                    }
                }, {
                    if (!destroyed) runCatching { control.execute {
                        if (engineGeneration == generation.get() && antiDpiSession != null) {
                            stopVpn(); postAntiDpiFailure(); stopSelfResult(startId)
                        }
                    } }
                })
                antiDpiSession = session
                session.start(!disableIpv6)
            }

            upstreamMap.clear()
            val a1 = "192.0.2.2"
            upstreamMap[a1] = Upstream(dnsServer, primaryV6.takeUnless { disableIpv6 })
            builder.addDnsServer(a1)
            builder.addRoute(a1, 32)
            val secondaryAddress = secondaryV6.takeUnless { disableIpv6 }
            if (dnsServerSecondary != null || secondaryAddress != null) {
                val a2 = "192.0.2.3"
                upstreamMap[a2] = Upstream(dnsServerSecondary ?: dnsServer, secondaryAddress)
                builder.addDnsServer(a2)
                builder.addRoute(a2, 32)
            }

            vpnInterface = builder.establish()
            if (vpnInterface == null) {
                Log.e(T, "establish() still null - VPN consent not granted")
                sendVpnPermissionNeededNotification()
                stopSelfResult(startId)
                return
            }
            doqClient = if (endpoints.any(::isDoQ)) DoQClient(this) else null
            doh3Client = if (endpoints.any { it.startsWith("h3://", true) }) DoH3Client(this) else null
            tunOut = FileOutputStream(vpnInterface!!.fileDescriptor)
            // Pool borné : 16 requêtes upstream simultanées max, file de 512. Si
            // saturée (flood DNS extrême), DiscardOldestPolicy jette la requête la
            // plus ANCIENNE en attente (le stub client re-tentera après timeout) —
            // préférable à CallerRuns qui bloquerait le TunReader.
            queryExecutor = java.util.concurrent.ThreadPoolExecutor(
                // Keep serial transports and low-memory boxes at four workers.
                if (doh3Client != null || dnsServer.startsWith("unbound://", true) ||
                    (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice) 4 else 8,
                16, 30, TimeUnit.SECONDS,
                java.util.concurrent.LinkedBlockingQueue(512),
                java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy()
            ).apply { allowCoreThreadTimeOut(true) }
            val localGeneration = sessionGeneration
            val localFd = vpnInterface!!.fileDescriptor
            isRunning = true; isVpnRunning = true; instance = this

            tunReaderThread = Thread({
                val poll = StructPollfd().apply { fd = localFd; events = OsConstants.POLLIN.toShort() }
                val buf = ByteArray(32767)
                while (isRunning && localGeneration == generation.get()) {
                    try {
                        // A blocking read can keep the TUN alive after close on old kernels.
                        // Poll a nonblocking descriptor so stop always retires this reader.
                        if (Os.poll(arrayOf(poll), 250) == 0) continue
                        if (!isRunning || localGeneration != generation.get()) break
                        if (poll.revents.toInt() and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL) != 0) break
                        val n = Os.read(localFd, buf, 0, buf.size)
                        if (n > 0) {
                            val packet = buf.copyOf(n)
                            val engine = antiDpiSession
                            if (engine == null || app.perfectdnsmanager.util.AntiDpiPackets.isVirtualDns(packet)) {
                                onTunPacket(packet, localGeneration)
                            } else if (app.perfectdnsmanager.util.AntiDpiPackets.canForward(packet, !disableIpv6)) {
                                engine.send(packet)
                            }
                        }
                        else if (n < 0) break
                    } catch (e: Exception) {
                        if (e is ErrnoException && e.errno == OsConstants.EAGAIN) continue
                        if (isRunning) Log.e(T, "TunReader err", e)
                        break
                    }
                }
                if (isRunning && localGeneration == generation.get() && !destroyed) {
                    runCatching { control.execute {
                        if (localGeneration == generation.get()) { stopVpn(); stopSelfResult(startId) }
                    } }
                }
            }, "TunReader")

            tunReaderThread!!.start()
            // Mettre à jour la notification avec le vrai DNS (startForeground déjà appelé dans onStartCommand)
            startForeground(NOTIF_ID, mkNotif("DNS: " + (if (app.perfectdnsmanager.data.UnboundMode.isRecursive(dnsServer))
                "Unbound · ${getString(R.string.unbound_recursive_name)}" else redactDnsUrl(dnsServer)) + if (antiDpiSession != null) " · ByeDPI" else ""))
            getSharedPreferences("prefs", MODE_PRIVATE).edit { putBoolean("vpn_active", true) }
        } catch (e: Exception) {
            val antiDpiFailed = antiDpiSession != null
            Log.e(T, "Start err: ${e.javaClass.simpleName}"); stopVpn()
            if (antiDpiFailed) postAntiDpiFailure()
            stopSelfResult(startId)
        }
    }

    // ── Traitement paquet TUN → forward DNS ───────────────────────────────

    private fun onTunPacket(buf: ByteArray, localGeneration: Long) {
        try {
            if (localGeneration != generation.get()) return
            val off = app.perfectdnsmanager.util.DnsDatagram.payloadOffset(buf) ?: return
            val ihl = off - 8

            val srcIp = buf.copyOfRange(12, 16)
            val dstIp = buf.copyOfRange(16, 20)
            val srcPort = (buf[ihl].toInt() and 0xFF) shl 8 or (buf[ihl + 1].toInt() and 0xFF)
            val upstream = upstreamMap[ipStr(dstIp)] ?: return
            val real = upstream.endpoint

            var query = buf.copyOfRange(off, buf.size)

            // Early-exit chemin chaud : ne parser le qname (ByteBuffer + String par
            // label) que si une règle de rewrite OU un split-horizon DoQ est actif —
            // sinon (config majoritaire) on forwarde directement sans parser.
            var wasRewritten = false
            var originalQnameEncoded: ByteArray? = null
            var modifiedQuery: ByteArray? = null
            if (rewriteRules.isNotEmpty() || localDnsMap.isNotEmpty()) {
                val (qname, modQ) = getQNameAndApplyRewrite(query)
                modifiedQuery = modQ

                // Split-horizon : requête vers le hostname d'un serveur DoQ pré-résolu
                // → on répond localement (kwik obtient l'IP sans récursion + valide le cert).
                if (localDnsMap.isNotEmpty()) {
                    val key = qname.lowercase()
                    val entry = localDnsMap[key]
                    // Entrée périmée : on la retire et on laisse la requête suivre
                    // le chemin normal (DoQClient re-résoudra et ré-enregistrera).
                    val ip = if (entry != null &&
                        System.currentTimeMillis() - entry.at <= localDnsTtlMs) {
                        entry.ipv4
                    } else {
                        if (entry != null) localDnsMap.remove(key, entry)
                        null
                    }
                    if (ip != null) {
                        val resp = synthesizeDnsResponse(query, ip)
                        writeTun(Pending(srcIp, dstIp, srcPort, false, null, localGeneration, query), resp)
                        return
                    }
                }
                if (modifiedQuery != null) originalQnameEncoded =
                    query.copyOf()
            }

            // The upstream selection is untouched. Rejected names never enter its query pool.
            prefilter.response(query, modifiedQuery)?.let { response ->
                writeTun(Pending(srcIp, dstIp, srcPort, false, null, localGeneration, query), response)
                return
            }

            modifiedQuery?.let {
                // (sécurité) ne PAS logger le domaine interrogé. originalQnameEncoded
                // a déjà été calculé plus haut (qname est local au bloc de parsing).
                Log.i(T, "DNS Rewrite rule matched")
                query = it
                wasRewritten = true
            }

            val p = Pending(srcIp, dstIp, srcPort, wasRewritten, originalQnameEncoded, localGeneration, query)

            when {
                // DoH/DoQ : la réponse est traitée dans la tâche même (closure sur `p`),
                // plus besoin de la map `pending` → pas de collision d'ID possible.
                real.startsWith("unbound://") -> {
                    val backend = unboundBackends[real]
                    val q = query
                    submitQuery { writeUpstreamResult(p, backend?.query(q)) }
                }
                real.startsWith("h3://", true) -> {
                    val q = query; val client = doh3Client
                    submitQuery { writeUpstreamResult(p, client?.query(q, real)) }
                }
                isDoH(real) -> {
                    val q = query
                    submitQuery { val resp = doH(q, real); writeUpstreamResult(p, resp) }
                }
                isDoQ(real) -> {
                    val q = query
                    val client = doqClient
                    submitQuery { val resp = client?.query(q, real); writeUpstreamResult(p, resp) }
                }
                else -> {
                    val q = query
                    submitQuery {
                        if (localGeneration == generation.get()) {
                            val resp = upstream.classic?.exchange { address, timeout ->
                                DnsWire.exchange(address, q, timeout) { sock ->
                                    localGeneration == generation.get() && !destroyed && protect(sock)
                                }
                            }
                            writeUpstreamResult(p, resp)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (isRunning) Log.w(T, "onTunPacket err: ${e.message}")
        }
    }

    /** Soumet une requête upstream au pool borné (jamais un Thread brut). */
    private fun submitQuery(task: () -> Unit) {
        try {
            queryExecutor?.execute {
                try { task() } catch (e: Exception) { Log.w(T, "query task err: ${e.message}") }
            }
        } catch (e: Exception) { Log.w(T, "submitQuery rejected: ${e.message}") }
    }

    // ── Rewrite : restaurer le qname original dans la réponse ─────────────

    /** Dernier log de réponse rejetée (limitation de fréquence). */
    private val lastDropLog = java.util.concurrent.atomic.AtomicLong(0)

    private fun writeUpstreamResult(p: Pending, response: ByteArray?) {
        // Keep failures distinct from NODATA: an unavailable DNS transport does
        // not mean that the domain has no IPv6 address. Never change providers.
        val payload = response ?: DnsMessages.serverFailure(p.query) ?: return
        writeTun(p, payload)
    }

    private fun writeTun(p: Pending, payload: ByteArray) {
        if (p.generation != generation.get()) return
        if (!DnsMessages.matches(p.query, payload)) {
            // Réponse qui ne correspond pas à la question (serveur mal configuré,
            // endpoint erroné, réponse non-DNS…) : on la jette, mais plus en
            // silence — sinon une panne « plus d'internet » est indiagnosticable.
            val now = System.currentTimeMillis(); val last = lastDropLog.get()
            if (now - last > 5000 && lastDropLog.compareAndSet(last, now))
                Log.w(T, "Réponse DNS rejetée : ne correspond pas à la requête (${payload.size} o)")
            return
        }
        val finalPayload = if (p.wasRewritten && p.originalQnameEncoded != null) {
            DnsMessages.restoreResponse(payload, p.originalQnameEncoded) ?: return
        } else {
            payload
        }
        try {
            val pkt = buildPkt(p.dstIp, p.srcIp, 53, p.srcPort, finalPayload)
            synchronized(tunOutLock) { if (isRunning && p.generation == generation.get()) tunOut?.write(pkt) }
        } catch (e: Exception) { Log.w(T, "TUN write: ${e.message}") }
    }

    // ── DNS Rewrite helpers ───────────────────────────────────────────────

    private fun getQNameAndApplyRewrite(query: ByteArray): Pair<String, ByteArray?> {
        val qname = DnsWire.decodeQName(query, 12, query.size) ?: return Pair("", null)
        rewriteRules.target(qname)?.let {
            return Pair(qname, buildNewQuery(query, it))
        }
        return Pair(qname, null)
    }

    /**
     * Réécrit la question avec `newDomain`. Renvoie null si le domaine cible est
     * invalide (label > 63 octets…) : mieux vaut laisser passer la requête
     * d'origine que d'émettre un paquet DNS malformé.
     */
    private fun buildNewQuery(originalQuery: ByteArray, newDomain: String): ByteArray? =
        DnsMessages.rewriteQuery(originalQuery, newDomain)

    /** Construit une réponse DNS locale : A→IP pour un type A, NODATA sinon. */
    private fun synthesizeDnsResponse(query: ByteArray, ipv4: ByteArray): ByteArray {
        val qnameLen = DnsWire.qNameLength(query, 12)
        val qEnd = 12 + qnameLen + 4 // fin de la section question
        val qtype = if (qEnd <= query.size)
            ((query[12 + qnameLen].toInt() and 0xFF) shl 8) or (query[12 + qnameLen + 1].toInt() and 0xFF)
        else 0
        val isA = qtype == 1 && ipv4.size == 4
        val out = java.io.ByteArrayOutputStream()
        // Header
        out.write(query[0].toInt() and 0xFF); out.write(query[1].toInt() and 0xFF) // ID
        out.write(0x81); out.write(0x80)                        // QR=1, RD=1, RA=1
        out.write(0x00); out.write(0x01)                        // QDCOUNT=1
        out.write(0x00); out.write(if (isA) 0x01 else 0x00)    // ANCOUNT
        out.write(0x00); out.write(0x00)                        // NSCOUNT
        out.write(0x00); out.write(0x00)                        // ARCOUNT
        // Question recopiée
        val qLen = (qEnd - 12).coerceAtMost(query.size - 12)
        if (qLen > 0) out.write(query, 12, qLen)
        // Réponse (type A uniquement ; sinon NODATA = pas de section answer)
        if (isA) {
            out.write(0xC0); out.write(0x0C)                    // pointeur vers qname (offset 12)
            out.write(0x00); out.write(0x01)                    // TYPE A
            out.write(0x00); out.write(0x01)                    // CLASS IN
            out.write(0x00); out.write(0x00); out.write(0x00); out.write(0x3C) // TTL 60s
            out.write(0x00); out.write(0x04)                    // RDLENGTH 4
            out.write(ipv4, 0, 4)                               // RDATA
        }
        return out.toByteArray()
    }

    // ── DoH via OkHttp (HTTP/2) ─────────────────────────────────────────

    private fun doH(q: ByteArray, url: String): ByteArray? = try {
        DohTransport.exchange(dohClient.value, url, q)
    } catch (e: Exception) { Log.w(T, "DoH err: ${e.javaClass.simpleName}"); null }

    /** Resolve only the provider hostname outside the VPN, never application queries.
     * Network.getAllByName preserves all A/AAAA candidates and uses the physical
     * network's resolver (also works where public UDP/53 is blocked).
     * Protected public bootstrap remains a last resort for broken router DNS.
     */
    internal fun resolveForEncryptedDns(host: String): List<InetAddress> = resolveHostBypass(host)

    private fun resolveHostBypass(host: String): List<InetAddress> {
        if (ProfileValidation.isIpv4(host)) return listOf(InetAddress.getByName(host))
        return app.perfectdnsmanager.util.BootstrapAddresses.resolve(
            listOf({ app.perfectdnsmanager.util.PhysicalDnsBootstrap.lookup(this, host) }),
            listOf(
                { listOfNotNull(bootstrapResolve(host, byteArrayOf(1, 1, 1, 1))) },
                { listOfNotNull(bootstrapResolve(host, byteArrayOf(185.toByte(), 222.toByte(), 222.toByte(), 222.toByte()))) }
            )
        )
    }

    private fun bootstrapResolve(host: String, serverIp: ByteArray): InetAddress? =
        DnsWire.resolveA(InetAddress.getByAddress(serverIp), host) { sock -> protect(sock) }

    // ── Utilitaires réseau ────────────────────────────────────────────────

    private fun ipStr(b: ByteArray) =
        "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}.${b[3].toInt() and 0xFF}"

    private fun buildPkt(src: ByteArray, dst: ByteArray, sp: Int, dp: Int, data: ByteArray): ByteArray {
        // Le champ Total Length d'un en-tête IPv4 tient sur 16 bits : au-delà, la
        // valeur écrite serait tronquée et le paquet injecté dans le TUN malformé.
        require(data.size <= DnsMessages.MAX_BYTES) { "payload DNS trop grand (${data.size} o)" }
        val totalLen = 20 + 8 + data.size
        val p = ByteArray(totalLen)
        // IPv4 header
        p[0] = 0x45.toByte()
        p[2] = (totalLen shr 8).toByte(); p[3] = totalLen.toByte()
        p[6] = 0x40.toByte() // Don't fragment
        p[8] = 64 // TTL
        p[9] = 17 // UDP
        System.arraycopy(src, 0, p, 12, 4)
        System.arraycopy(dst, 0, p, 16, 4)
        // IP checksum
        var s = 0L
        for (i in 0 until 20 step 2) s += ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
        while (s shr 16 != 0L) s = (s and 0xFFFF) + (s shr 16)
        val chk = s.toInt().inv() and 0xFFFF
        p[10] = (chk shr 8).toByte(); p[11] = chk.toByte()
        // UDP header
        p[20] = (sp shr 8).toByte(); p[21] = sp.toByte()
        p[22] = (dp shr 8).toByte(); p[23] = dp.toByte()
        val udpLen = 8 + data.size
        p[24] = (udpLen shr 8).toByte(); p[25] = udpLen.toByte()
        // payload
        System.arraycopy(data, 0, p, 28, data.size)
        return p
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    /** Notification si le VPN ne peut pas démarrer au boot (permission non accordée) */
    private fun sendVpnPermissionNeededNotification() {
        val channelId = "vpn_permission_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(
                    NotificationChannel(channelId, "VPN Permission", NotificationManager.IMPORTANCE_HIGH)
                )
        }
        val notif = NotificationCompat.Builder(this, channelId)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_open_app_vpn))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(PendingIntent.getActivity(this, 1,
                Intent(this, app.perfectdnsmanager.NotificationActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra("AUTO_RECONNECT", true)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(2001, notif)
    }

    /** Called only by the serial control executor. Close first to wake blocked reads. */
    private fun stopVpn() {
        isRunning = false; isVpnRunning = false
        antiDpiSession?.close(); antiDpiSession = null
        if (instance === this) instance = null
        // stopVpn also runs before the first start. Never load OkHttp and the
        // Android trust store just to cancel a client that has never been used.
        if (dohClient.isInitialized()) {
            try { dohClient.value.dispatcher.cancelAll(); dohClient.value.connectionPool.evictAll() } catch (_: Exception) {}
        }
        try { queryExecutor?.shutdownNow() } catch (_: Exception) {}; queryExecutor = null
        try { doh3Client?.close() } catch (_: Exception) {}; doh3Client = null
        try { doqClient?.closeAll() } catch (_: Exception) {}; doqClient = null
        synchronized(tunOutLock) { try { tunOut?.close() } catch (_: Exception) {}; tunOut = null }
        try { vpnInterface?.close() } catch (_: Exception) {}; vpnInterface = null
        tunReaderThread?.interrupt()
        try { tunReaderThread?.join(1000) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
        tunReaderThread = null
        unboundBackends.values.forEach { it.close() }; unboundBackends.clear()
        localDnsMap.clear(); rewriteRules = DnsRewriteIndex.empty(); prefilter = app.perfectdnsmanager.data.DnsPrefilter()
        getSharedPreferences("prefs", MODE_PRIVATE).edit { putBoolean("vpn_active", false).putString("vpn_label", "") }
        // Keep foreground status during a profile change. Android removes it when the service stops.
    }

    private fun postAntiDpiFailure() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(2003, mkNotif(getString(R.string.antidpi_failed)))
    }

    private fun mkNotif(msg: String): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CH_ID, "DNS VPN", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, CH_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(msg)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, app.perfectdnsmanager.NotificationActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOngoing(true).build()
    }

    override fun onDestroy() {
        getSharedPreferences(DnsRewriteRepository.STORE, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(rulesListener)
        getSharedPreferences("prefs", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(settingsListener)
        destroyed = true; generation.incrementAndGet()
        control.execute { stopVpn() }
        control.shutdown()
        super.onDestroy()
    }
    override fun onRevoke() {
        generation.incrementAndGet()
        control.execute { stopVpn(); stopSelf() }
        super.onRevoke()
    }
}
