package app.starlingmap
import android.app.Activity
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
class ProbeActivity : Activity() {
  override fun onCreate(b: Bundle?) { super.onCreate(b)
    val am = getSystemService(AudioManager::class.java); val h = Handler(Looper.getMainLooper())
    fun say(s: String) = Log.i("PVX", " PVX $s sound=${Find.lastSound} alarmVol=${am.getStreamVolume(AudioManager.STREAM_ALARM)}/${am.getStreamMaxVolume(AudioManager.STREAM_ALARM)} playing=${am.activePlaybackConfigurations.map { it.audioAttributes.usage }}")
    say("before"); Find.ring(this, "Kuba")
    h.postDelayed({ say("ringing") }, 4000)
    h.postDelayed({ Find.quiet(this) }, 9000)
    h.postDelayed({ say("after") }, 11000) }
}
