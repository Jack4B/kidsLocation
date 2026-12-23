package app.starlingmap

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import app.starlingmap.ui.HistoryActivity
import app.starlingmap.ui.HomeDock
import app.starlingmap.ui.SettingsActivity
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Screens.PREF, true).commit()
        val now = System.currentTimeMillis()
        val a = "a".repeat(32); val b = "b".repeat(32); val c = "c".repeat(32)
        fun m(id: String, n: String, e: String, hue: Int, st: String, min: Int, bat: Double, place: String?, act: String?, ok: Boolean) =
            JSONObject().put("id", id).put("name", n).put("emoji", e).put("hue", hue).put("status", st).put("ts", now - min * 60000L)
                .put("bat", bat).put("place", place ?: JSONObject.NULL).put("act", act ?: JSONObject.NULL).put("acc", 12).put("verified", ok)
        val focus = intent.getStringExtra("focus")
        Engine.publish(
            JSONObject().put("circleName", "Przykład").put("sharing", true).put("unread", 2).put("ask", "ready")
                .put("note", intent.getStringExtra("note") ?: "").put("focus", if (focus != null) a else JSONObject.NULL)
                .put("members", JSONArray().put(m(a, "Zosia", "\uD83E\uDD8A", 30, "live", 2, .81, "Szkoła", null, true))
                    .put(m(b, "Franek", "\uD83D\uDC3B", 210, "live", 0, .16, null, "d", false))
                    .put(m(c, "Babcia Aleksandra", "\uD83C\uDF3B", 90, "stale", 95, .55, "Dom", null, false)))
                .put("settings", JSONObject().put("theme", intent.getStringExtra("theme") ?: "light").put("historyDays", 30)).toString(),
        )
        when (intent.getStringExtra("screen")) {
            "settings" -> { startActivity(Intent(this, SettingsActivity::class.java)); finish(); return }
            "history" -> {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now))
                fun e(kind: String, s: Int, t: Int, place: String?, me: Int) = JSONObject().put("kind", kind).put("start", now - s * 60000L)
                    .put("end", now - t * 60000L).put("place", place ?: JSONObject.NULL).put("meters", me).put("maxKmh", if (kind == "stay") JSONObject.NULL else 34)
                val pts = JSONArray()
                for (i in 0..20) pts.put(JSONObject().put("lat", 52.0 + i * .001).put("lon", 21.0 + (i % 7) * .0012).put("ts", now - (20 - i) * 60000L))
                val data = JSONObject().put("ok", true).put("members", JSONObject().put(a, JSONObject().put("name", "Zosia").put("points", pts)
                    .put("timeline", JSONArray().put(e("stay", 400, 330, "Dom", 0)).put(e("trip", 330, 315, null, 1700)).put(e("stay", 315, 20, "Szkoła", 0)).put(e("trip", 20, 2, null, 1700)))))
                    .put("summary", JSONObject().put(a, JSONObject().put("meters", 3400)))
                thread {
                    repeat(40) {
                        Thread.sleep(250)
                        runOnUiThread {
                            Engine.reply("q1", JSONObject().put("ok", true).put("keep", 30).put("days", JSONArray().put(day).put("2026-12-20").put("2026-12-19")).toString())
                            for (i in 2..4) Engine.reply("q$i", data.toString())
                        }
                    }
                }
                startActivity(Intent(this, HistoryActivity::class.java).putExtra(HistoryActivity.EXTRA_MEMBER, a)); return
            }
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(200, 215, 205)) }
        root.addView(HomeDock.view(this), FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        HomeDock.shown = true
    }
}
