package app.starlingmap

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock

// One wake-up on time even in Doze. An exact alarm may also start the share's
// foreground service from the background on Android 12 and up, and it is let
// through far more often than an inexact one (72 an hour instead of one in nine minutes).
object Alarms {
    fun exact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    fun after(ctx: Context, delayMs: Long, intent: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val at = SystemClock.elapsedRealtime() + delayMs
        val done = exact(ctx) && runCatching { am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent) }.isSuccess
        if (!done) runCatching { am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, intent) }
    }
}
