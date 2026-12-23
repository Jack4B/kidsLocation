package app.starlingmap

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import kotlin.math.sqrt

// Danger events (R2-6): a possible crash or fall seen by this phone's
// accelerometer. The decision is only "ask the person": a notification with
// a 30 second countdown and "Nic mi nie jest". Without an answer the page
// raises an ordinary SOS whose caption says why, so nothing new goes on the
// wire and every phone in the circle already understands it.
//
// Pure rules, JVM-tested in DangerLogicTest.
class DangerLogic(var crash: Boolean = true, var fall: Boolean = false) {

    enum class Kind { CRASH, FALL }

    companion object {
        const val G = 9.81
        const val CRASH_G = 4.0 // impact, in g
        const val CRASH_MIN_MPS = 7.0 // about 25 km/h just before it
        const val STOPPED_MPS = 1.5 // and nearly still after it
        const val CONFIRM_MS = 20_000L
        const val FREEFALL_G = 0.35
        const val FREEFALL_MS = 250L
        const val FALL_IMPACT_G = 2.5
        const val STILL_MS = 10_000L
        const val STILL_BAND_G = 0.15
        const val SPEED_FRESH_MS = 30_000L
    }

    private var speed = 0.0
    private var speedAt = Long.MIN_VALUE / 2
    private var crashAt = -1L
    private var freeSince = -1L
    private var freeEnd = -1L
    private var fallImpactAt = -1L
    private var stillFrom = -1L

    // Whether the sensor is worth running now: always for falls, only at speed for crashes.
    fun wantsSensor(now: Long): Boolean = fall || (crash && (now - speedAt < SPEED_FRESH_MS && speed >= CRASH_MIN_MPS || crashAt >= 0))

    fun speed(mps: Double, now: Long): Kind? {
        speed = mps
        speedAt = now
        if (crashAt >= 0) {
            if (now - crashAt > CONFIRM_MS) crashAt = -1
            else if (mps <= STOPPED_MPS) {
                crashAt = -1
                return Kind.CRASH
            }
        }
        return null
    }

    // One accelerometer reading, total acceleration in m/s2.
    fun sample(mag: Double, now: Long): Kind? {
        val g = mag / G
        if (crash && g >= CRASH_G && now - speedAt < SPEED_FRESH_MS && speed >= CRASH_MIN_MPS) crashAt = now
        if (!fall) return null
        if (g <= FREEFALL_G) {
            if (freeSince < 0) freeSince = now
            freeEnd = now
        } else if (freeSince >= 0) {
            val long = freeEnd - freeSince >= FREEFALL_MS
            if (long && g >= FALL_IMPACT_G && now - freeEnd <= 1000) {
                fallImpactAt = now
                stillFrom = -1
                freeSince = -1
            } else if (now - freeEnd > 1000) {
                freeSince = -1
            }
        }
        if (fallImpactAt >= 0 && now - fallImpactAt > 1500) {
            if (kotlin.math.abs(g - 1.0) <= STILL_BAND_G) {
                if (stillFrom < 0) stillFrom = now
                if (now - stillFrom >= STILL_MS) {
                    fallImpactAt = -1
                    stillFrom = -1
                    return Kind.FALL
                }
            } else {
                stillFrom = -1
                if (now - fallImpactAt > 20_000) fallImpactAt = -1
            }
        }
        return null
    }
}

object Danger {
    const val PREFS_CRASH = "danger_crash"
    const val PREFS_FALL = "danger_fall"
    const val COUNTDOWN_MS = 30_000L
    private const val TAG = "danger"
    private const val PREFS_PENDING = "danger_pending"
    private const val PREFS_PENDING_AT = "danger_pending_at"
    private const val ACTION_OK = "app.starlingmap.DANGER_OK"

    private val main = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var logic = DangerLogic()
    private var listener: SensorEventListener? = null

    fun configure(ctx: Context) {
        val p = ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
        logic.crash = p.getBoolean(PREFS_CRASH, true)
        logic.fall = p.getBoolean(PREFS_FALL, false)
    }

    // From LocationService on each fix with a speed.
    fun onSpeed(ctx: Context, mps: Double) {
        logic.speed(mps, System.currentTimeMillis())?.let { alarm(ctx, it) }
        armSensor(ctx)
    }

    fun armSensor(ctx: Context) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val want = logic.wantsSensor(System.currentTimeMillis())
        if (want && listener == null) {
            val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            val l = object : SensorEventListener {
                override fun onSensorChanged(e: SensorEvent) {
                    val (x, y, z) = Triple(e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble())
                    logic.sample(sqrt(x * x + y * y + z * z), System.currentTimeMillis())?.let { alarm(ctx, it) }
                }
                override fun onAccuracyChanged(s: Sensor?, a: Int) {}
            }
            if (sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_GAME)) listener = l
        } else if (!want && listener != null) {
            stop(ctx)
        }
    }

    fun stop(ctx: Context) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        listener?.let { sm.unregisterListener(it) }
        listener = null
    }

    private fun alarm(ctx: Context, kind: DangerLogic.Kind) {
        if (pending != null) return
        val app = ctx.applicationContext
        // Never an SOS nobody was asked about: with notifications off there is no question to answer.
        if (!notifyAsk(app, kind)) return
        val r = Runnable {
            pending = null
            cancelAsk(app)
            // Kept until the page takes it: a page that is not loaded yet asks on boot.
            app.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).edit()
                .putString(PREFS_PENDING, kind.name.lowercase())
                .putLong(PREFS_PENDING_AT, System.currentTimeMillis())
                .apply()
            if (!runCatching { PageHost.bootHeadless(app) }.getOrDefault(false)) {
                PageHost.eval("globalThis.__bliskoDanger && __bliskoDanger()")
            }
        }
        pending = r
        main.postDelayed(r, COUNTDOWN_MS)
    }

    // The page's one read: the kind, or "" when none waits or it is older than ten minutes.
    fun take(ctx: Context): String {
        val p = ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
        val kind = p.getString(PREFS_PENDING, "") ?: ""
        val at = p.getLong(PREFS_PENDING_AT, 0)
        if (kind.isEmpty()) return ""
        p.edit().remove(PREFS_PENDING).remove(PREFS_PENDING_AT).apply()
        return if (System.currentTimeMillis() - at in 0..600_000) kind else ""
    }

    fun ok(ctx: Context) {
        pending?.let { main.removeCallbacks(it) }
        pending = null
        cancelAsk(ctx)
    }

    private const val NOTIF_ID = 4711

    private fun cancelAsk(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(TAG, NOTIF_ID)
    }

    private fun notifyAsk(ctx: Context, kind: DangerLogic.Kind): Boolean {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.areNotificationsEnabled()) return false
        val channel = Events.ensureSosChannel(ctx)
        if (nm.getNotificationChannel(channel)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        val okIntent = PendingIntent.getBroadcast(
            ctx, 7, Intent(ctx, DangerReceiver::class.java).setAction(ACTION_OK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            ctx, 8, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = ctx.getString(if (kind == DangerLogic.Kind.CRASH) R.string.danger_crash_title else R.string.danger_fall_title)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_starling)
            .setContentTitle(title)
            .setContentText(ctx.getString(R.string.danger_text))
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + COUNTDOWN_MS)
            .setTimeoutAfter(COUNTDOWN_MS)
            .addAction(0, ctx.getString(R.string.danger_ok), okIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        nm.notify(TAG, NOTIF_ID, n)
        return true
    }

    const val ACTION = ACTION_OK
}

class DangerReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Danger.ACTION) Danger.ok(ctx)
    }
}
