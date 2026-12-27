package com.nxextras.speed

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import org.json.JSONArray
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/*
 * The Speed pak's engine (MIT, evolver79: github.com/evolver79/nextui-speed-pak v1.2.0), ported from net.c, wifi.c,
 * meter.c and history.c. Same phases, stream counts, durations, LibreSpeed server choice, sampling, history format and
 * walk mode. Android differences: TLS is the system's (not mbedTLS); the router ping uses Android's ping tool (apps
 * can't open raw ICMP sockets); the Wi-Fi link comes from WifiManager instead of `iw`.
 */

fun nowMs(): Double = System.nanoTime() / 1e6

// ---------------------------------------------------------------- net.c

object SpeedNet {
    const val USER_AGENT = "Speed/1.0 (NX Extras; Android)"

    class Url(val tls: Boolean, val host: String, val port: Int, val path: String)

    fun parse(url: String): Url? {
        val tls = url.startsWith("https://")
        if (!tls && !url.startsWith("http://")) return null
        val rest = url.substring(if (tls) 8 else 7)
        val slash = rest.indexOf('/').let { if (it < 0) rest.length else it }
        val hostPort = rest.substring(0, slash)
        val path = if (slash < rest.length) rest.substring(slash) else "/"
        val colon = hostPort.lastIndexOf(':')
        val host = if (colon > 0) hostPort.substring(0, colon) else hostPort
        val port = if (colon > 0) hostPort.substring(colon + 1).toIntOrNull() ?: return null else if (tls) 443 else 80
        return Url(tls, host, port, path)
    }

    private fun ipv4(host: String): InetAddress? =
        try { InetAddress.getAllByName(host).firstOrNull { it is Inet4Address } } catch (e: Exception) { null }

    /** One HTTP/1.1 exchange on its own connection (Connection: close), as conn_request / conn_head / conn_read. */
    class Conn(private val sock: Socket, private val inp: InputStream, private val out: OutputStream) {
        private var left = -1L
        private val pending = ByteArray(8192); private var have = 0; private var at = 0
        var chunked = false; private set

        fun write(b: ByteArray, n: Int): Int = try { out.write(b, 0, n); n } catch (e: Exception) { -1 }

        fun head(): Int {
            have = 0; at = 0
            var end = -1
            try {
                while (end < 0) {
                    if (have >= pending.size - 1) return -1
                    val r = inp.read(pending, have, pending.size - 1 - have)
                    if (r <= 0) return -1
                    have += r
                    end = indexOf(pending, have, "\r\n\r\n".toByteArray())
                }
            } catch (e: Exception) { return -1 }
            val headText = String(pending, 0, end, Charsets.ISO_8859_1)
            val lines = headText.split("\r\n")
            val status = lines.firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: return -1
            for (l in lines.drop(1)) {
                val k = l.substringBefore(':').trim().lowercase(); val v = l.substringAfter(':', "").trim()
                if (k == "content-length") left = v.toLongOrNull() ?: -1
                if (k == "transfer-encoding" && v.contains("chunked")) chunked = true
            }
            at = end + 4
            return status
        }

        /** Body bytes: 0 at the end, < 0 on error. */
        fun read(b: ByteArray, n0: Int): Int {
            if (left == 0L) return 0
            var n = n0
            if (left > 0 && n > left) n = left.toInt()
            val r: Int
            if (at < have) {
                r = minOf(have - at, n); System.arraycopy(pending, at, b, 0, r); at += r
            } else {
                r = try { inp.read(b, 0, n) } catch (e: Exception) { return -1 }
                if (r < 0) return 0
            }
            if (left > 0) left -= r
            return r
        }

        fun close() { try { sock.close() } catch (e: Exception) {} }
        /** From another thread: its blocked read or write returns now. */
        fun abort() { try { sock.shutdownInput() } catch (e: Exception) {}; try { sock.shutdownOutput() } catch (e: Exception) {}; close() }

        private fun indexOf(h: ByteArray, len: Int, n: ByteArray): Int {
            outer@ for (i in 0..len - n.size) { for (j in n.indices) if (h[i + j] != n[j]) continue@outer; return i }
            return -1
        }
    }

    fun request(method: String, url: String, headers: String?, bodyLen: Long): Conn? {
        val u = parse(url) ?: return null
        val addr = ipv4(u.host) ?: return null
        return try {
            val s = Socket()
            s.soTimeout = 10_000
            if (bodyLen > 0) s.sendBufferSize = 64 * 1024   // so bytes counted as sent are close to bytes on the air
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(addr, u.port), 10_000)
            val sock: Socket = if (u.tls) {
                (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(s, u.host, u.port, true).also { (it as SSLSocket).startHandshake() }
            } else s
            val c = Conn(sock, sock.getInputStream(), sock.getOutputStream())
            val sb = StringBuilder()
            sb.append("$method ${u.path} HTTP/1.1\r\nHost: ${u.host}\r\nUser-Agent: $USER_AGENT\r\n")
            sb.append("Accept-Encoding: identity\r\nConnection: close\r\n")
            if (headers != null) sb.append(headers)
            if (bodyLen > 0) sb.append("Content-Type: application/octet-stream\r\nContent-Length: $bodyLen\r\n")
            sb.append("\r\n")
            val req = sb.toString().toByteArray(Charsets.ISO_8859_1)
            if (c.write(req, req.size) != req.size) { c.close(); null } else c
        } catch (e: Exception) { null }
    }

    /** GET into a string (small answers: JSON); null on failure. */
    fun get(url: String, headers: String?): String? {
        val c = request("GET", url, headers, 0) ?: return null
        try {
            if (c.head() != 200) return null
            val out = java.io.ByteArrayOutputStream(); val b = ByteArray(16384)
            while (out.size() < 4 shl 20) { val r = c.read(b, b.size); if (r <= 0) break; out.write(b, 0, r) }
            var body = out.toByteArray()
            if (c.chunked) body = unchunk(body)
            return String(body, Charsets.UTF_8)
        } finally { c.close() }
    }

    private fun unchunk(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(); var i = 0
        while (i < b.size) {
            var e = i; while (e + 1 < b.size && !(b[e] == '\r'.code.toByte() && b[e + 1] == '\n'.code.toByte())) e++
            val size = String(b, i, e - i).trim().substringBefore(';').toIntOrNull(16) ?: break
            if (size <= 0) break
            i = e + 2
            val n = minOf(size, b.size - i); out.write(b, i, n); i += n + 2
        }
        return out.toByteArray()
    }

    /** Round trips to url's server: the time a TCP connect takes, n times (the name looked up once). */
    fun rtt(url: String, n: Int): DoubleArray {
        val u = parse(url) ?: return DoubleArray(0)
        val addr = ipv4(u.host) ?: return DoubleArray(0)
        val ms = ArrayList<Double>()
        repeat(n) {
            val s = Socket()
            try {
                val t0 = nowMs()
                s.connect(InetSocketAddress(addr, u.port), 3000)
                ms.add(nowMs() - t0)
            } catch (e: Exception) {} finally { try { s.close() } catch (e: Exception) {} }
            Thread.sleep(100)
        }
        return ms.toDoubleArray()
    }
}

// ---------------------------------------------------------------- wifi.c

data class WifiInfo(
    val connected: Boolean = false, val dbm: Int = 0, val freq: Int = 0, val width: Int = 0, val rate: Double = 0.0,
    val ssid: String = "", val bssid: String = "", val gateway: String = "", val roams: Int = 0,
)

object SpeedWifi {
    @Volatile private var cur = WifiInfo()
    @Volatile private var started = false
    private lateinit var app: Context

    fun start(ctx: Context) {
        app = ctx.applicationContext
        readOnce()
        if (started) return
        started = true
        thread(isDaemon = true, name = "wifi") { while (true) { Thread.sleep(1000); readOnce() } }
    }

    fun get(): WifiInfo = cur

    private fun widthMhz(cw: Int) = when (cw) {
        ScanResult.CHANNEL_WIDTH_20MHZ -> 20; ScanResult.CHANNEL_WIDTH_40MHZ -> 40; ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160; 5 -> 320; else -> 0
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readOnce() {
        var w = WifiInfo()
        try {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            val net = cm.activeNetwork
            val caps = net?.let { cm.getNetworkCapabilities(it) }
            val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val wm = app.getSystemService(WifiManager::class.java)
            val info = wm?.connectionInfo
            if (onWifi && info != null) {
                // Android hides the access point's MAC without the location permission (02:00:00:00:00:00)
                val bssid = info.bssid?.takeIf { it != "02:00:00:00:00:00" }?.lowercase() ?: ""
                val ssid = info.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" } ?: ""
                var width = 0
                if (bssid.isNotEmpty()) try {
                    wm.scanResults.firstOrNull { it.BSSID.equals(bssid, true) }?.let { width = widthMhz(it.channelWidth) }
                } catch (e: Exception) {}
                var gw = ""
                net.let { cm.getLinkProperties(it) }?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                    ?.let { gw = it.gateway?.hostAddress ?: "" }
                w = WifiInfo(true, info.rssi, info.frequency, width, info.linkSpeed.toDouble(), ssid, bssid, gw)
            }
        } catch (e: Exception) {}
        val prev = cur
        val roams = prev.roams + if (w.connected && prev.bssid.isNotEmpty() && w.bssid.isNotEmpty() && w.bssid != prev.bssid) 1 else 0
        cur = if (!w.connected) w.copy(roams = prev.roams, bssid = prev.bssid) else w.copy(roams = roams)
    }

    fun channel(f: Int): Int = when {
        f == 2484 -> 14; f in 2412 until 2484 -> (f - 2407) / 5; f in 5000 until 5900 -> (f - 5000) / 5
        f >= 5955 -> (f - 5950) / 5; else -> 0
    }
    fun band(f: Int) = if (f >= 5925) "6 GHz" else if (f >= 4900) "5 GHz" else if (f != 0) "2.4 GHz" else ""
}

// ---------------------------------------------------------------- history.c

class Run(val whenSecs: Long, val target: Int, val down: Double, val up: Double, val ping: Double, val jitter: Double,
          val router: Double, val low: Double, val dbm: Int, val freq: Int, val bssid: String)

class SpeedHistory(dir: File) {
    private val path = File(dir, "history.txt")
    private val runs = ArrayList<Run>()
    init {
        try {
            path.forEachLine { line ->
                if (runs.size >= MAX_RUNS) return@forEachLine
                val p = line.trim().split(Regex("\\s+"))
                if (p.size >= 10) try {
                    runs.add(Run(p[0].toLong(), p[1].toInt(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toDouble(),
                        p[6].toDouble(), p[7].toDouble(), p[8].toInt(), p[9].toInt(), p.getOrNull(10)?.takeIf { it != "-" } ?: ""))
                } catch (e: Exception) {}
            }
        } catch (e: Exception) {}
    }
    @Synchronized fun add(r: Run) {
        runs.add(0, r); while (runs.size > MAX_RUNS) runs.removeAt(runs.size - 1)
        val tmp = File(path.path + ".tmp")
        try {
            tmp.writeText(runs.joinToString("") {
                String.format(java.util.Locale.US, "%d %d %.2f %.2f %.1f %.1f %.1f %.2f %d %d %s\n", it.whenSecs, it.target,
                    it.down, it.up, it.ping, it.jitter, it.router, it.low, it.dbm, it.freq, it.bssid.ifEmpty { "-" })
            })
            tmp.renameTo(path)
        } catch (e: Exception) {}
    }
    @Synchronized fun count() = runs.size
    @Synchronized fun get(i: Int) = runs.getOrNull(i)
    companion object { const val MAX_RUNS = 100 }
}

// ---------------------------------------------------------------- meter.c

const val T_INTERNET = 0; const val T_SERVER = 1; const val NTARGETS = 2
enum class Phase { IDLE, PING, DOWN, UP, DONE, FAIL, WALK }

class Target(val kind: Int) {
    var ok = false; var name = ""; var detail = ""
    var down = ""; var up = ""; var ping = ""; var headers: String? = null
}

/** A copy of the meter's state for one frame (meter_get). */
class MeterState {
    var phase = Phase.IDLE; var error = ""
    var ping = -1.0; var jitter = -1.0; var router = -1.0
    var down = -1.0; var up = -1.0; var low = -1.0; var live = 0.0
    var sdown = FloatArray(SpeedMeter.MAX_SAMPLES); var sup = FloatArray(SpeedMeter.MAX_SAMPLES)
    var ndown = 0; var nup = 0
    var phaseT0 = 0.0; var phaseLen = 0.0
    var wmbit = FloatArray(SpeedMeter.MAX_SAMPLES); var wdbm = IntArray(SpeedMeter.MAX_SAMPLES); var wroam = BooleanArray(SpeedMeter.MAX_SAMPLES)
    var nwalk = 0
    fun copy(): MeterState {
        val m = MeterState()
        m.phase = phase; m.error = error; m.ping = ping; m.jitter = jitter; m.router = router; m.down = down; m.up = up
        m.low = low; m.live = live; m.sdown = sdown.copyOf(); m.sup = sup.copyOf(); m.ndown = ndown; m.nup = nup
        m.phaseT0 = phaseT0; m.phaseLen = phaseLen; m.wmbit = wmbit.copyOf(); m.wdbm = wdbm.copyOf(); m.wroam = wroam.copyOf()
        m.nwalk = nwalk
        return m
    }
}

class SpeedMeter(private val dir: File, private val history: SpeedHistory) {
    companion object {
        const val SAMPLES_PER_S = 4; const val MAX_SAMPLES = 512
        private const val STREAMS = 4; private const val DOWN_MS = 10000.0; private const val UP_MS = 8000.0
        private const val UP_BYTES = 25L * 1000 * 1000
        private const val LS_UP_BYTES = 4L * 1000 * 1000   // LibreSpeed servers cap uploads; 4 MB, looped
        private const val LS_SERVERS = "https://librespeed.org/backend-servers/servers.php"
        private const val LS_MAX = 64
    }

    val targets = arrayOf(Target(T_INTERNET), Target(T_SERVER))
    private val lock = Object()
    private var M = MeterState()
    private var th: Thread? = null
    @Volatile private var stopping = false
    private val total = AtomicLong()
    private val active = AtomicInteger()
    private val liveConns = arrayOfNulls<SpeedNet.Conn>(STREAMS)

    private class LsServer(val name: String, val base: String, val dl: String, val ul: String, val label: String) { @Volatile var ms = -1.0 }
    private var sv: List<LsServer> = emptyList()
    private var lsLoaded = false
    private var lsSel = -1
    private var lsWant = ""
    private val lsFile = File(dir, "location.txt")
    private val lsLock = Object()

    // ---- targets

    private fun readKv(f: File, key: String): String? = try {
        f.readLines().lastOrNull { it.startsWith("$key=") }?.substring(key.length + 1)?.trimEnd('\r', '\n')
    } catch (e: Exception) { null }

    private fun hostOf(url: String): String { val p = url.substringAfter("://", url); return p.substring(0, p.indexOfAny(charArrayOf(':', '/')).let { if (it < 0) p.length else it }) }

    /** speed.txt: server=http://<PC's IP>:8080 (speed-server.py) for the Home server target. */
    fun loadTargets(configDir: File) {
        val t = targets[T_INTERNET]
        t.ok = true; t.name = "Internet"
        lsWant = try { lsFile.readLines().firstOrNull()?.trim() ?: "" } catch (e: Exception) { "" }
        t.detail = "LibreSpeed · " + if (lsWant.isNotEmpty()) "…" else "Auto"
        val s = targets[T_SERVER]
        s.name = "Home server"
        var srv = readKv(File(configDir, "speed.txt"), "server")
        if (!srv.isNullOrEmpty()) {
            s.ok = true; srv = srv.substringBefore(' ').trimEnd('/')
            s.detail = hostOf(srv)
            s.down = "$srv/down?bytes=100000000"; s.up = "$srv/up"; s.ping = "$srv/"
        } else { s.ok = false; s.detail = "set server= in speed.txt" }
    }

    // ---- workers

    private fun hold(slot: Int, c: SpeedNet.Conn?) = synchronized(lock) { liveConns[slot] = c }

    private fun worker(t: Target, slot: Int, up: Boolean) {
        val zeros = ByteArray(16384); val buf = ByteArray(65536)
        while (!stopping) {
            val upBytes = if (t.kind == T_INTERNET) LS_UP_BYTES else UP_BYTES
            val c = SpeedNet.request(if (up) "POST" else "GET", if (up) t.up else t.down, t.headers, if (up) upBytes else 0)
            if (c == null) { Thread.sleep(300); continue }
            hold(slot, c)
            if (up) {
                var left = upBytes
                while (left > 0 && !stopping) {
                    val n = minOf(left, zeros.size.toLong()).toInt()
                    if (c.write(zeros, n) != n) break
                    total.addAndGet(n.toLong()); left -= n
                }
            } else if (c.head() == 200) {
                while (!stopping) { val r = c.read(buf, buf.size); if (r <= 0) break; total.addAndGet(r.toLong()) }
            } else Thread.sleep(300)
            hold(slot, null)
            c.close()
        }
        active.decrementAndGet()
    }

    private fun cutAll() {
        stopping = true
        synchronized(lock) { for (c in liveConns) c?.abort() }
    }

    private class Low(var v: Double)

    /** n workers for ms, a sample every 1/SAMPLES_PER_S s; Mbit/s after the first second, slowest second in low. */
    private fun transfer(t: Target, up: Boolean, n: Int, ms: Double, down: Boolean, low: Low): Double {
        stopping = false; total.set(0); active.set(n)
        val ws = (0 until n).map { i -> thread(name = "worker") { worker(t, i, up) } }
        val t0 = nowMs(); var lastT = t0; var warmT = 0.0; var lastB = 0L; var warmB = 0L
        var k = 0
        val s = FloatArray(MAX_SAMPLES)
        while (nowMs() - t0 < ms && phase() != Phase.IDLE && active.get() > 0) {
            Thread.sleep((1000 / SAMPLES_PER_S).toLong())
            val tn = nowMs(); val b = total.get()
            val mbit = ((b - lastB) * 8 / ((tn - lastT) * 1000)).toFloat()
            synchronized(lock) {
                if (k < MAX_SAMPLES) {
                    s[k++] = mbit
                    if (down) { M.sdown[k - 1] = mbit; M.ndown = k } else { M.sup[k - 1] = mbit; M.nup = k }
                }
                M.live = if (k >= 2) ((s[k - 1] + s[k - 2]) / 2).toDouble() else mbit.toDouble()
            }
            lastB = b; lastT = tn
            if (warmT == 0.0 && tn - t0 >= 1000) { warmT = tn; warmB = b }
        }
        val tn = nowMs(); val b = total.get()
        cutAll()
        ws.forEach { it.join() }
        low.v = -1.0
        var i = SAMPLES_PER_S
        while (i + SAMPLES_PER_S <= k) {   // one-second windows after the first second
            var a = 0.0; for (j in 0 until SAMPLES_PER_S) a += s[i + j]
            a /= SAMPLES_PER_S; if (low.v < 0 || a < low.v) low.v = a
            i++
        }
        if (warmT == 0.0 || tn - warmT < 500) return if (b > 0) b * 8 / ((tn - t0) * 1000) else 0.0
        return (b - warmB) * 8 / ((tn - warmT) * 1000)
    }

    private fun phase() = synchronized(lock) { M.phase }

    private fun setPhase(ph: Phase, len: Double): Boolean = synchronized(lock) {
        val go = M.phase != Phase.IDLE
        if (go) { M.phase = ph; M.phaseT0 = nowMs(); M.phaseLen = len; M.live = 0.0 }
        go
    }
    private fun fail(why: String) = synchronized(lock) { if (M.phase != Phase.IDLE) { M.phase = Phase.FAIL; M.error = why } }

    // ---- ping

    /** The router's round trip: ICMP echo through Android's ping tool (8 times, as the pak's raw socket does). */
    private fun icmpRtt(ip: String, n: Int): DoubleArray = try {
        val p = ProcessBuilder("/system/bin/ping", "-c", "$n", "-i", "0.2", "-W", "1", ip).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText(); p.waitFor()
        Regex("time=([0-9.]+) ms").findAll(out).map { it.groupValues[1].toDouble() }.toList().toDoubleArray()
    } catch (e: Exception) { DoubleArray(0) }

    /** median, and jitter = the mean change from one round trip to the next (in the order measured) */
    private fun median(v: DoubleArray): Pair<Double, Double> {
        if (v.isEmpty()) return -1.0 to -1.0
        var j = 0.0; for (i in 1 until v.size) j += kotlin.math.abs(v[i] - v[i - 1])
        val jitter = if (v.size > 1) j / (v.size - 1) else 0.0
        val s = v.sorted(); val n = s.size
        return (if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2) to jitter
    }

    // ---- LibreSpeed

    private fun lsJoin(base: String, path: String) = base + if (base.endsWith("/") || path.startsWith("/")) path else "/$path"

    /** "Amsterdam, Netherlands (Clouvider)" -> "Amsterdam · Clouvider" */
    private fun lsLabel(name: String): String {
        var city = name.indexOfAny(charArrayOf(',', '(')).let { if (it < 0) name.length else it }
        while (city > 0 && name[city - 1] == ' ') city--
        val open = name.lastIndexOf('('); val close = if (open >= 0) name.indexOf(')', open) else -1
        return if (open >= 0 && close > open + 1) "${name.substring(0, city)} · ${name.substring(open + 1, close)}" else name.substring(0, city)
    }

    private fun lsLoad(): Int = synchronized(lsLock) {
        if (lsLoaded) return sv.size
        val list = ArrayList<LsServer>()
        val body = SpeedNet.get(LS_SERVERS, "Accept: application/json\r\n")
        if (body != null) try {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val base = o.optString("server"); val dl = o.optString("dlURL"); val ul = o.optString("ulURL"); val name = o.optString("name")
                if (base.isEmpty() || dl.isEmpty() || ul.isEmpty() || name.isEmpty() || !base.startsWith("http") || list.size == LS_MAX) continue
                list.add(LsServer(name, base, dl, ul, lsLabel(name)))
            }
            val probes = list.map { s -> thread(name = "probe") { val v = SpeedNet.rtt(s.base, 2); s.ms = if (v.isEmpty()) -1.0 else if (v.size == 2 && v[1] < v[0]) v[1] else v[0] } }
            probes.forEach { it.join() }
            list.sortWith { a, b -> when { a.ms < 0 && b.ms < 0 -> 0; a.ms < 0 -> 1; b.ms < 0 -> -1; else -> a.ms.compareTo(b.ms) } }
        } catch (e: Exception) { list.clear() }
        synchronized(lock) {
            sv = list; lsLoaded = list.isNotEmpty()   // a failed load is tried again by the next test
            lsSel = -1
            if (lsWant.isNotEmpty()) list.forEachIndexed { i, s -> if (s.name == lsWant) lsSel = i }
            if (lsSel >= 0) targets[T_INTERNET].detail = "LibreSpeed · ${list[lsSel].label}"
            else if (lsWant.isNotEmpty() || targets[T_INTERNET].detail.endsWith("…")) targets[T_INTERNET].detail = "LibreSpeed · Auto"
        }
        list.size
    }

    fun loadLocations() { thread(isDaemon = true, name = "servers") { lsLoad() } }
    fun locationCount() = synchronized(lock) { if (lsLoaded) sv.size else 0 }
    fun location() = lsSel
    /** "Auto" or "Frankfurt · Clouvider", plus the round trip measured at start (ms, -1 unknown) */
    fun locationName(i: Int): Pair<String, Double> = synchronized(lock) { if (i < 0 || i >= sv.size) "Auto" to -1.0 else sv[i].label to sv[i].ms }
    fun setLocation(i: Int) {
        synchronized(lock) {
            lsSel = if (i >= 0 && i < sv.size) i else -1
            lsWant = if (lsSel >= 0) sv[lsSel].name else ""
            targets[T_INTERNET].detail = "LibreSpeed · " + if (lsSel >= 0) sv[lsSel].label else "Auto"
        }
        try { lsFile.writeText("$lsWant\n") } catch (e: Exception) {}
    }

    /** The server for this test: the chosen one, or (Auto) the nearest of the first five that serves data. */
    private fun lsPick(t: Target): String? {
        if (lsLoad() == 0) return "Can't get LibreSpeed's server list"
        val sel = lsSel
        var i = if (sel >= 0) sel else 0
        while (i < sv.size && (if (sel >= 0) i == sel else i < 5)) {
            val s = sv[i]
            if (s.ms < 0 && sel < 0) break
            val url = lsJoin(s.base, s.dl)
            val c = SpeedNet.request("GET", "$url?ckSize=1", null, 0)
            val st = c?.head() ?: -2
            c?.close()
            if (st != 200) {
                if (sel >= 0) return if (st > 0) "${s.label} is down ($st)" else "${s.label} didn't answer"
                i++; continue
            }
            synchronized(lock) {
                t.down = "$url?ckSize=100"; t.up = lsJoin(s.base, s.ul); t.ping = s.base
                t.detail = "LibreSpeed · ${s.label}"
            }
            return null
        }
        return "No LibreSpeed server answered"
    }

    // ---- the test and the walk

    private fun testThread(t: Target) {
        var w = SpeedWifi.get()
        if (!setPhase(Phase.PING, 3000.0)) return
        if (w.gateway.isNotEmpty()) { val v = icmpRtt(w.gateway, 8); if (v.isNotEmpty()) { val r = median(v).first; synchronized(lock) { M.router = r } } }
        if (t.kind == T_INTERNET) lsPick(t)?.let { fail(it); return }
        val v = SpeedNet.rtt(t.ping, 8)
        if (v.isEmpty()) { fail(if (t.kind == T_INTERNET) "Can't reach the internet" else "Can't reach the server"); return }
        val (p, jit) = median(v)
        synchronized(lock) { M.ping = p; M.jitter = jit }
        if (!setPhase(Phase.DOWN, DOWN_MS)) return
        val low = Low(-1.0)
        val d = transfer(t, false, STREAMS, DOWN_MS, true, low)
        synchronized(lock) { M.down = d; M.low = low.v }
        if (phase() == Phase.IDLE) return
        if (d <= 0) { fail("Nothing came through"); return }
        if (t.up.isNotEmpty()) {
            if (!setPhase(Phase.UP, UP_MS)) return
            val u = transfer(t, true, STREAMS, UP_MS, false, Low(-1.0))
            synchronized(lock) { M.up = u }
            if (phase() == Phase.IDLE) return
        }
        w = SpeedWifi.get()
        val m = synchronized(lock) { M.copy() }
        history.add(Run(System.currentTimeMillis() / 1000, t.kind, m.down, m.up, m.ping, m.jitter, m.router, m.low, w.dbm, w.freq, w.bssid))
        setPhase(Phase.DONE, 0.0)
    }

    /** Walk: two downloads that never end, and once a second: Mbit/s, signal, and whether the access point changed. */
    private fun walkThread(t: Target) {
        stopping = false; total.set(0); active.set(2)
        val ws = (0 until 2).map { i -> thread(name = "walker") { worker(t, i, false) } }
        var lastB = 0L; var lastT = nowMs(); var roams = -1
        while (phase() == Phase.WALK) {
            for (i in 0 until 4) {
                if (phase() != Phase.WALK) break
                Thread.sleep(250)
                val tn = nowMs(); val b = total.get()
                synchronized(lock) { M.live = (b - lastB) * 8 / ((tn - lastT) * 1000) }
                if (i == 3) {
                    val w = SpeedWifi.get()
                    synchronized(lock) {
                        if (M.nwalk == MAX_SAMPLES) {
                            System.arraycopy(M.wmbit, 1, M.wmbit, 0, MAX_SAMPLES - 1)
                            System.arraycopy(M.wdbm, 1, M.wdbm, 0, MAX_SAMPLES - 1)
                            System.arraycopy(M.wroam, 1, M.wroam, 0, MAX_SAMPLES - 1)
                            M.nwalk--
                        }
                        M.wmbit[M.nwalk] = M.live.toFloat(); M.wdbm[M.nwalk] = if (w.connected) w.dbm else 0
                        M.wroam[M.nwalk] = roams >= 0 && w.roams != roams; M.nwalk++
                    }
                    roams = w.roams; lastB = b; lastT = tn
                }
            }
        }
        cutAll()
        ws.forEach { it.join() }
    }

    private fun begin(ph: Phase) {
        stop()
        synchronized(lock) { M = MeterState(); M.phase = ph; M.phaseT0 = nowMs() }
    }

    fun start(target: Int) { begin(Phase.PING); val t = targets[target]; th = thread(name = "test") { testThread(t) } }
    fun walk(target: Int) { begin(Phase.WALK); val t = targets[target]; th = thread(name = "walk") { walkThread(t) } }

    /** Back to idle; the threads see it and end (their connections cut off). Results of a finished test stay. */
    fun stop() {
        val t = th ?: return
        val ph = synchronized(lock) { val p = M.phase; M.phase = Phase.IDLE; p }
        cutAll()
        t.join(); th = null
        if (ph == Phase.DONE || ph == Phase.FAIL) synchronized(lock) { M.phase = ph }
    }

    fun get(): MeterState = synchronized(lock) { M.copy() }
    /** Clears the shown result (a new target or location: the pak's meter_fake with PH_IDLE). */
    fun idle() = synchronized(lock) { M.phase = Phase.IDLE }
}
