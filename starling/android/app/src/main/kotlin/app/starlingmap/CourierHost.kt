package app.starlingmap

import android.content.Context
import android.os.BatteryManager
import android.os.SystemClock
import app.starlingmap.engine.Courier
import app.starlingmap.engine.Identity
import app.starlingmap.engine.Json
import app.starlingmap.engine.KeyImport
import app.starlingmap.engine.Wire
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

// The Android half of engine/Courier.kt: who arms it, when it posts, and the
// network. The page is the one that posts; this only fills its silence, on a
// fix the page was handed and did not answer. See docs/SILNIK-KOTLIN.md.
object CourierHost {

    private const val TIMEOUT_MS = 15_000
    private const val FRESH_MS = 5 * 60_000L
    private const val REWRITES = 3

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "courier").apply { isDaemon = true } }

    // Every stop raises it, so an arm or a post that was already queued knows it is late.
    private val turn = AtomicInteger()

    // Worker thread only.
    private var courier: Courier? = null
    private var identity: Identity? = null
    private var rewrites = 0
    private var lostKeys: ByteArray? = null

    @Volatile private var fix: Map<String, Any?>? = null
    @Volatile private var everyMs = 0L
    @Volatile private var untilMs = 0L
    @Volatile private var lastTryAt = 0L

    // For the sharing report: counts and words, no position and no key.
    @Volatile var ready = false
        private set
    @Volatile var sent = 0
        private set
    @Volatile var failed = 0
        private set
    @Volatile var trouble = ""
        private set
    @Volatile private var lastOkAt = 0L

    // The share goes on although the page is silent.
    fun carrying(): Boolean = lastOkAt != 0L && SystemClock.elapsedRealtime() - lastOkAt < FRESH_MS

    // From the page, after each position it posted itself.
    fun arm(ctx: Context, json: String) {
        val app = ctx.applicationContext
        val mine = turn.get()
        worker.execute {
            if (mine != turn.get()) return@execute
            val o = Json.readObject(json)
            val next = o?.let { Courier.from(it, System.currentTimeMillis()) { pk, epk -> identityFor(app, pk, epk) } }
            courier?.destroy()
            courier = next
            ready = next != null
            if (next == null) {
                if (trouble != "keys") trouble = "handover"
                return@execute
            }
            trouble = ""
            everyMs = (Json.safeInt(o["every"]) ?: 0L).coerceAtLeast(LocationPlan.LISTEN_MS / 4)
            untilMs = Json.safeInt(o["until"]) ?: 0L
        }
    }

    // The share ended, the app locked, the circle changed, or anything else the
    // page wants to say first. Nothing goes out until the page arms it again.
    fun stop() {
        turn.incrementAndGet()
        ready = false
        fix = null
        lastOkAt = 0L
        worker.execute {
            courier?.destroy()
            courier = null
            // A handover that was finishing just now had set it again.
            ready = false
        }
    }

    // The keys go too: the page is being wiped or replaced.
    fun forget() {
        stop()
        worker.execute { identity = null }
    }

    // Everything the service tells the page passes here; only positions count.
    fun onFix(json: String) {
        val o = Json.readObject(json) ?: return
        if (o["lat"] != null) fix = o else if (o["paused"] != null) fix = null
    }

    // Main thread: the page has had a fix for ten seconds and said nothing.
    fun pageSilent(ctx: Context, pagePulseAt: Long) {
        val f = fix ?: return
        val now = SystemClock.elapsedRealtime()
        if (!ready || TorProxy.enabled(ctx)) return
        if (now - maxOf(lastTryAt, pagePulseAt) < everyMs) return
        // A timed share ends on time even if the page is not awake to end it.
        if (untilMs in 1..System.currentTimeMillis()) return
        lastTryAt = now
        val app = ctx.applicationContext
        val mine = turn.get()
        LocationService.holdAwake(app)
        worker.execute {
            val c = courier
            if (c == null || mine != turn.get()) return@execute
            val lat = Json.number(f["lat"])
            val lon = Json.number(f["lon"])
            if (lat == null || lon == null) return@execute
            val post = c.post(Courier.Fix(lat, lon, Json.number(f["acc"]), battery(app)), System.currentTimeMillis())
            if (post == null) {
                ready = false
                trouble = "chain"
                return@execute
            }
            val code = runCatching { send("${c.relay}/api/v2/f/${c.channel}/loc", Json.write(post)) }.getOrDefault(0)
            if (code in 200..299) {
                sent++
                trouble = ""
                if (mine == turn.get()) lastOkAt = SystemClock.elapsedRealtime()
            } else {
                failed++
                trouble = if (code == 0) "network" else "relay $code"
            }
        }
    }

    private fun battery(ctx: Context): Double? =
        ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            ?.takeIf { it in 1..100 }?.let { it / 100.0 }

    private fun send(url: String, body: String): Int {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            // The default names the phone model and its build.
            c.setRequestProperty("User-Agent", "Blisko")
            c.outputStream.use { it.write(Wire.utf8(body)) }
            return c.responseCode
        } finally {
            c.disconnect()
        }
    }

    private fun identityFor(ctx: Context, pk: ByteArray, epk: ByteArray): Identity? {
        identity?.takeIf { it.pk.contentEquals(pk) && it.epk.contentEquals(epk) }?.let { return it }
        // Every search reads the page's whole storage, so a phone where it fails is left alone.
        val asked = pk + epk
        if (!asked.contentEquals(lostKeys)) {
            lostKeys = null
            rewrites = 0
        } else if (rewrites > REWRITES) {
            return null
        }
        val found = File(ctx.dataDir, "app_webview").walkTopDown().filter { it.isDirectory && it.name == "IndexedDB" }
            .firstNotNullOfOrNull { KeyImport.find(it, pk, epk) }
        identity = found
        if (found != null) {
            rewrites = 0
            lostKeys = null
        } else {
            lostKeys = asked
            trouble = "keys"
            // A copy cut by a storage block cannot be read; a fresh one lands elsewhere.
            if (rewrites++ < REWRITES) PageHost.eval("globalThis.__bliskoRewriteKeys && __bliskoRewriteKeys()")
        }
        return found
    }
}
