package app.starlingmap
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import app.starlingmap.ui.HomeDock
class ProbeActivity : Activity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b)
    val h = Handler(Looper.getMainLooper()); val app = applicationContext
    fun say(s: String) = Log.i("PVX", " PVX $s activity=${PageHost.activity != null} dock=${HomeDock.shown}")
    getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit().putBoolean(Screens.PREF, true).commit()
    say("boot=" + PageHost.bootHeadless(app))
    h.postDelayed({ PageHost.eval("location.href='/index.html?demo=1'") }, 6000)
    h.postDelayed({ say("headless") }, 16000)
    h.postDelayed({ startActivity(Intent(this, MainActivity::class.java)); finish() }, 17000)
    h.postDelayed({ say("window") }, 23000) }
}
