package app.starlingmap

import android.app.Activity
import android.content.Context
import android.view.WindowManager

// Whether the phone may take screenshots of the app (and show it in the app
// switcher). Off until the person turns it on in Settings: a live map of the
// family is not something to leave in a thumbnail by accident.
object Screens {
    const val PREF = "allow_screenshots"

    fun allowed(ctx: Context): Boolean =
        ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getBoolean(PREF, false)

    // Called on every resume, so the switch works without a restart.
    fun apply(a: Activity) {
        if (allowed(a)) a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else a.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    }
}
