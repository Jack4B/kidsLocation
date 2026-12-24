package app.starlingmap

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import app.starlingmap.ui.FindActivity
import org.json.JSONObject

// Finding a phone (R4-1, docs/PHONE.md): someone in the family makes this one
// ring at full alarm volume, or puts a number to call on its lock screen. The
// page checks who asked and whether the order is new; this only carries it out.
object Find {
    class Lost(val tel: String, val text: String)

    // Read by FindActivity. Who is ringing this phone, and what its finder should read.
    var ringing by mutableStateOf<String?>(null)
        private set
    var lost by mutableStateOf<Lost?>(null)
        private set

    // For the sharing report: when this phone last rang, and what it played.
    @Volatile var lastRingAt = 0L
        private set
    @Volatile var lastSound = ""
        private set

    const val ACTION_QUIET = "app.starlingmap.FIND_QUIET"
    private const val RING_MS = 3 * 60_000L
    private const val CHANNEL = "starling-find"
    private const val RING_ID = 4721
    private const val LOST_ID = 4722
    private const val PREF_LOST = "find_lost"
    private const val PREF_VOLUME = "find_volume"

    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private val timeout = Runnable { app?.let { quiet(it) } }
    private var app: Context? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)

    fun ring(ctx: Context, who: String) {
        main.post {
            val c = ctx.applicationContext
            app = c
            ringing = who
            main.removeCallbacks(timeout)
            main.postDelayed(timeout, RING_MS)
            louder(c)
            lastRingAt = SystemClock.elapsedRealtime()
            if (player == null && tone == null) play(c)
            shake(c)
            post(c, RING_ID, c.getString(R.string.find_ring_title), c.getString(R.string.find_ring_text, who), true)
        }
    }

    // Silenced here, by whoever holds the phone, or by the family. Telling the page twice does no harm.
    fun quiet(ctx: Context) {
        main.post {
            val c = ctx.applicationContext
            main.removeCallbacks(timeout)
            silence(c)
            restoreVolume(c)
            cancel(c, RING_ID)
            if (ringing != null) tell(c, "globalThis.__bliskoPhone && __bliskoPhone('quiet')")
            ringing = null
        }
    }

    // json: {tel, x}, or "" to take the message down.
    fun setLost(ctx: Context, json: String) {
        main.post {
            val c = ctx.applicationContext
            prefs(c).edit().putString(PREF_LOST, json).apply()
            lost = read(json)
            show(c)
            val l = lost
            ChildLock.lockScreenInfo(c, l?.let { "${c.getString(R.string.find_lost_title)}\n${it.tel}\n${it.text}".trim() })
        }
    }

    // The owner has the phone back and says so on it, after unlocking.
    fun found(ctx: Context) {
        setLost(ctx, "")
        tell(ctx, "globalThis.__bliskoPhone && __bliskoPhone('found')")
    }

    // Awake until the page has told the family.
    private fun tell(c: Context, script: String) {
        LocationService.holdAwake(c)
        PageHost.evalAwake(script)
    }

    fun lostShown(ctx: Context): Boolean = read(prefs(ctx).getString(PREF_LOST, "") ?: "") != null

    // Every process start: the message outlives a restart, a volume left up by a killed ring does not.
    fun restore(ctx: Context) {
        val c = ctx.applicationContext
        restoreVolume(c)
        lost = read(prefs(c).getString(PREF_LOST, "") ?: "")
        if (lost != null) show(c)
    }

    private fun read(json: String): Lost? = runCatching {
        val o = JSONObject(json)
        Lost(o.getString("tel").take(20), o.optString("x").take(140))
    }.getOrNull()?.takeIf { it.tel.isNotEmpty() }

    private fun show(c: Context) {
        val l = lost
        if (l == null) cancel(c, LOST_ID)
        else post(c, LOST_ID, c.getString(R.string.find_lost_title), listOf(c.getString(R.string.find_lost_text, l.tel), l.text).filter { it.isNotEmpty() }.joinToString("\n"), false)
    }

    // A theme's alarm sound may be missing or closed to other apps, so the next one is tried,
    // and in the end a tone the phone makes itself.
    private fun play(c: Context) {
        val sounds = listOf(
            "alarm" to RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM),
            "ringtone" to RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE),
            "system" to RingtoneManager.getValidRingtoneUri(c),
        )
        for ((name, uri) in sounds) {
            player = open(c, uri ?: continue) ?: continue
            lastSound = name
            return
        }
        beep()
    }

    private fun open(c: Context, uri: Uri): MediaPlayer? {
        val p = MediaPlayer()
        return runCatching {
            // Alarm usage sounds on a muted phone and through Do Not Disturb.
            p.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            p.setDataSource(c, uri)
            p.isLooping = true
            p.setOnErrorListener { broken, _, _ ->
                if (player === broken) {
                    player = null
                    broken.release()
                    beep()
                }
                true
            }
            p.prepare()
            p.start()
            p
        }.getOrElse {
            p.release()
            null
        }
    }

    private fun beep() {
        tone = runCatching {
            ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME).apply { startTone(ToneGenerator.TONE_SUP_BUSY) }
        }.getOrNull()
        lastSound = if (tone != null) "tone" else "none"
    }

    private fun silence(c: Context) {
        player?.let { p -> runCatching { p.stop() }; p.release() }
        player = null
        tone?.let { t -> runCatching { t.stopTone() }; t.release() }
        tone = null
        runCatching { vibrator(c)?.cancel() }
    }

    @Suppress("DEPRECATION")
    private fun vibrator(c: Context) = c.getSystemService(Vibrator::class.java)

    // Not left to the notification: it vibrates once, and not at all on a muted phone.
    @Suppress("DEPRECATION")
    private fun shake(c: Context) {
        val usage = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        runCatching { vibrator(c)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 300), 0), usage) }
    }

    private fun louder(c: Context) {
        val am = c.getSystemService(AudioManager::class.java) ?: return
        val p = prefs(c)
        if (!p.contains(PREF_VOLUME)) p.edit().putInt(PREF_VOLUME, am.getStreamVolume(AudioManager.STREAM_ALARM)).apply()
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
    }

    private fun restoreVolume(c: Context) {
        val p = prefs(c)
        if (!p.contains(PREF_VOLUME)) return
        val was = p.getInt(PREF_VOLUME, 0)
        p.edit().remove(PREF_VOLUME).apply()
        runCatching { c.getSystemService(AudioManager::class.java)?.setStreamVolume(AudioManager.STREAM_ALARM, was, 0) }
    }

    private fun cancel(c: Context, id: Int) = c.getSystemService(NotificationManager::class.java)?.cancel(id)

    // Public on purpose: these words are for whoever is holding the phone.
    private fun post(c: Context, id: Int, title: String, text: String, ring: Boolean) {
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, c.getString(R.string.find_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 700, 300, 700, 300, 700)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
        )
        val open = PendingIntent.getActivity(
            c, id, Intent(c, FindActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_starling)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            // On a locked phone the screen itself comes up; on one in use this is a heads-up.
            .setFullScreenIntent(open, true)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(if (ring) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (ring) {
            val stop = PendingIntent.getBroadcast(
                c, 21, Intent(c, FindReceiver::class.java).setAction(ACTION_QUIET),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            n.addAction(0, c.getString(R.string.find_ring_stop), stop)
        }
        runCatching { nm.notify(id, n.build()) }
    }
}

class FindReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Find.ACTION_QUIET) Find.quiet(ctx)
    }
}
