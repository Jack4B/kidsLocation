package app.starlingmap

import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

// What this phone may do to stop Blisko, and the way to the switch that ends it
// ("Ochrona przed zamknięciem"). A step's state is true (set), false (to be
// set) or null where the phone gives no answer; then the person says it is done.
object Protection {
    class Step(val id: String, val ok: Boolean?, val byHand: Boolean = false)

    const val PREF_HIDE = "hide_recents"
    private const val PREF_DONE = "protect_done_"

    // MIUI and HyperOS keep their own switches as numbered app ops.
    private const val MIUI_AUTOSTART = 10008
    private const val MIUI_ON_LOCK_SCREEN = 10020
    private const val MIUI_FROM_BACKGROUND = 10021

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)

    fun steps(ctx: Context): List<Step> {
        val vendor = SystemKill.vendor()
        fun hand(id: String) = Step(id, prefs(ctx).getBoolean(PREF_DONE + id, false), true)
        return buildList {
            add(Step("location", ShareResume.backgroundHeld(ctx)))
            add(Step("battery", Health.batteryState(ctx) == "unrestricted"))
            add(Step("notifications", ShareResume.notificationsVisible(ctx)))
            when (autostart(ctx)) {
                "on" -> add(Step("autostart", true))
                "off" -> add(Step("autostart", false))
                else -> if (vendor in setOf("xiaomi", "realme", "huawei", "vivo")) add(hand("autostart"))
            }
            if (vendor in setOf("xiaomi", "realme", "samsung")) add(hand("vendor-battery"))
            if (vendor in setOf("xiaomi", "realme")) add(hand("recents-lock"))
            if (Build.VERSION.SDK_INT >= 30) add(Step("unused", ctx.packageManager.isAutoRevokeWhitelisted))
            fullScreen(ctx)?.let { add(Step("lock-screen", it)) }
        }
    }

    fun setDone(ctx: Context, id: String, done: Boolean) = prefs(ctx).edit().putBoolean(PREF_DONE + id, done).apply()

    fun autostart(ctx: Context): String {
        if (!SystemKill.isXiaomi()) return "unknown"
        val said = runCatching {
            Class.forName("android.miui.AppOpsUtils")
                .getMethod("getApplicationAutoStart", Context::class.java, String::class.java)
                .invoke(null, ctx, ctx.packageName) as Int
        }.getOrNull()
        return when (said) {
            0 -> "on"
            1 -> "off"
            else -> when (miuiOp(ctx, MIUI_AUTOSTART)) {
                true -> "on"
                false -> "off"
                null -> "unknown"
            }
        }
    }

    // May the ring and the finder's message come up over the lock screen? Null: nothing to set here.
    private fun fullScreen(ctx: Context): Boolean? {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val android = if (Build.VERSION.SDK_INT >= 34) nm?.canUseFullScreenIntent() != false else null
        val miui = if (SystemKill.isXiaomi()) listOf(MIUI_ON_LOCK_SCREEN, MIUI_FROM_BACKGROUND).mapNotNull { miuiOp(ctx, it) } else emptyList()
        if (android == null && miui.isEmpty()) return null
        return android != false && miui.all { it }
    }

    private fun miuiOp(ctx: Context, op: Int): Boolean? = runCatching {
        val mode = AppOpsManager::class.java
            .getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
            .invoke(ctx.getSystemService(AppOpsManager::class.java), op, Process.myUid(), ctx.packageName) as Int
        when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> false
            else -> null
        }
    }.getOrNull()

    fun open(ctx: Context, id: String) {
        val app = Uri.fromParts("package", ctx.packageName, null)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        val targets = when (id) {
            "battery" ->
                if (Health.batteryState(ctx) == "optimized") listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)) else emptyList()
            "notifications" -> listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            "autostart" -> return Unit.also { SystemKill.openHelp(ctx, "autostart") }
            "vendor-battery" -> return Unit.also { SystemKill.openHelp(ctx, "battery") }
            "unused" -> if (Build.VERSION.SDK_INT == 30) listOf(Intent(Intent.ACTION_AUTO_REVOKE_PERMISSIONS, app)) else emptyList()
            "lock-screen" -> lockScreenTargets(ctx, app)
            else -> emptyList()
        }
        for (i in targets + details) {
            if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
        }
    }

    private fun lockScreenTargets(ctx: Context, app: Uri): List<Intent> = buildList {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 34 && nm?.canUseFullScreenIntent() == false) add(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app))
        if (SystemKill.isXiaomi()) add(Intent("miui.intent.action.APP_PERM_EDITOR").putExtra("extra_pkgname", ctx.packageName))
    }

    // Off the list of recent apps there is nothing to swipe away or to clean with one tap.
    fun applyHide(ctx: Context) {
        val hide = prefs(ctx).getBoolean(PREF_HIDE, false)
        runCatching { ctx.getSystemService(ActivityManager::class.java).appTasks.forEach { it.setExcludeFromRecents(hide) } }
    }
}
