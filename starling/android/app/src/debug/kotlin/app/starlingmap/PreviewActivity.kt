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
        getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).edit().putBoolean(Screens.PREF, true).putBoolean("home_panel_wide", intent.getStringExtra("wide") != null).commit()
        val now = System.currentTimeMillis()
        val a = "a".repeat(32); val b = "b".repeat(32); val c = "c".repeat(32)
        fun ph(n: String) = JSONObject().put("can", n != "Franek").put("vendor", "xiaomi")
            .put("why", if (n.startsWith("Babcia")) "killed" else JSONObject.NULL)
            .put("ring", intent.getStringExtra("ring") ?: JSONObject.NULL).put("lost", intent.getStringExtra("lost") ?: JSONObject.NULL).put("pin", intent.getStringExtra("pin") ?: JSONObject.NULL)
        fun m(id: String, n: String, e: String, hue: Int, st: String, min: Int, bat: Double, place: String?, act: String?, ok: Boolean) =
            JSONObject().put("id", id).put("name", n).put("emoji", e).put("hue", hue).put("status", st).put("ts", now - min * 60000L)
                .put("bat", bat).put("place", place ?: JSONObject.NULL).put("act", act ?: JSONObject.NULL).put("acc", 12).put("lat", 40.7711).put("lon", -73.9742).put("verified", ok).put("phone", ph(n))
                .put("eta", if (n == "Franek") JSONObject().put("place", "Dom").put("min", 12) else JSONObject.NULL)
        val focus = intent.getStringExtra("focus")
        Engine.publish(
            JSONObject().put("circleName", "Przykład").put("sharing", true).put("profile", JSONObject().put("name", "Mama").put("emoji", "🦊").put("st", "W pracy").put("hue", 330)).put("unread", 2).put("ask", "ready").put("sos", intent.getStringExtra("sos") != null).put("sosHelp", true)
                .put("me", JSONObject().put("lat", 40.7790).put("lon", -73.9676))
                .put("alerts", if (intent.getStringExtra("alert") == null) JSONArray() else JSONArray().put(JSONObject().put("id", "x").put("kind", intent.getStringExtra("alert")).put("title", "Bateria w tym telefonie: 14%").put("text", "Rzadsze wysyłanie pozycji pozwoli telefonowi działać dłużej.").put("actions", JSONArray().put("Co 5 minut").put("Nie teraz"))))
                .put("note", intent.getStringExtra("note") ?: "").put("focus", if (focus == "c") c else if (focus != null) a else JSONObject.NULL)
                .put("members", JSONArray().put(m(a, "Zosia", "\uD83E\uDD8A", 30, "live", 2, .81, "Szkoła", null, true))
                    .put(m(b, "Franek", "\uD83D\uDC3B", 210, "live", 0, .16, null, "d", false))
                    .put(m(c, "Babcia Aleksandra", "\uD83C\uDF3B", 90, "stale", 95, .55, "Dom", null, false)))
                .put("settings", JSONObject().put("theme", intent.getStringExtra("theme") ?: "light").put("historyDays", 30)).toString(),
        )
        when (intent.getStringExtra("screen")) {
            "widget" -> {
                val mgr = android.appwidget.AppWidgetManager.getInstance(this)
                val host = android.appwidget.AppWidgetHost(this, 7)
                val comp = android.content.ComponentName(this, FamilyWidget::class.java)
                val box = android.widget.LinearLayout(this).apply { orientation = 1; setPadding(40, 200, 40, 40); setBackgroundColor(Color.rgb(90, 120, 150)) }
                val d = resources.displayMetrics.density
                for ((w, h) in listOf(340 to 240, 340 to 124, 220 to 180)) {
                    val id = host.allocateAppWidgetId()
                    val ok = mgr.bindAppWidgetIdIfAllowed(id, comp)
                    android.util.Log.i("PV", "bind $ok")
                    if (!ok) continue
                    mgr.updateAppWidgetOptions(id, Bundle().apply { putInt("appWidgetMinHeight", h); putInt("appWidgetMinWidth", w) })
                    box.addView(host.createView(applicationContext, id, mgr.getAppWidgetInfo(id)), android.widget.LinearLayout.LayoutParams((w * d).toInt(), (h * d).toInt()).apply { bottomMargin = 50 })
                }
                setContentView(box); host.startListening(); return
            }
            "alive" -> {
                val h = android.os.Handler(mainLooper)
                fun go(c: Class<*>) = applicationContext.startActivity(Intent(applicationContext, c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                fun probe(tag: String) {
                    val t = android.os.SystemClock.elapsedRealtime()
                    PageHost.eval("setTimeout(()=>StarlingNative.pulse(0),300)")
                    h.postDelayed({ android.util.Log.i("PV", "PV alive $tag answered=${PageHost.lastPulseAt > t} freezes=${PageHost.freezes} open=${PageHost.screenOpen}") }, 4000)
                }
                go(MainActivity::class.java)
                h.postDelayed({ go(app.starlingmap.ui.PhoneActivity::class.java) }, 12000)
                h.postDelayed({ probe("new") }, 110000)
                h.postDelayed({ PageHost.onScreen(false) }, 116000)
                h.postDelayed({ probe("old") }, 215000)
                return
            }
            "phone" -> { startActivity(Intent(this, app.starlingmap.ui.PhoneActivity::class.java).putExtra("member", if (focus == "c") c else a)); finish(); return }
            "ring" -> { android.os.Handler(mainLooper).postDelayed({ Find.ring(this, "Mama") }, 5000); return }
            "lost" -> { android.os.Handler(mainLooper).postDelayed({ Find.setLost(this, "{\"tel\":\"600 100 200\",\"x\":\"Proszę o kontakt, dziękuję!\"}") }, 5000); return }
            "quietall" -> { Find.quiet(this); Find.setLost(this, ""); return }
            "chat" -> { Events.postDetail(this, "Tata", "Kiedy będziesz?", "chat", "chat", "chat", true); finish(); return }
            "settings" -> {
                SettingsActivity.back = intent.getStringExtra("page"); startActivity(Intent(this, SettingsActivity::class.java)); finish(); return }
            "history" -> {
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now))
                fun e(kind: String, s: Int, t: Int, place: String?, me: Int) = JSONObject().put("kind", kind).put("start", now - s * 60000L)
                    .put("end", now - t * 60000L).put("place", place ?: JSONObject.NULL).put("meters", me).put("maxKmh", if (kind == "stay") JSONObject.NULL else 34)
                val pts = JSONArray()
                val way = listOf(40.7711 to -73.9742, 40.7722 to -73.9717, 40.7739 to -73.9708, 40.7755 to -73.9700, 40.7772 to -73.9690, 40.7790 to -73.9676, 40.7794 to -73.9632, 40.7785 to -73.9612, 40.7768 to -73.9620)
                fun at(min: Double, k: Int) = pts.put(JSONObject().put("lat", way[k].first).put("lon", way[k].second).put("ts", now - (min * 60000).toLong()))
                for (i in 0..7) at(400.0 - i * 10, 0)
                for (k in 1..6) at(330.0 - k * 2.2, k)
                for (i in 0..29) at(315.0 - i * 10, 6)
                at(18.0, 7); at(3.0, 8)
                val data = JSONObject().put("ok", true).put("basemap", intent.getStringExtra("theme") ?: "light").put("members", JSONObject().put(a, JSONObject().put("name", "Zosia").put("points", pts)
                    .put("timeline", JSONArray().put(e("stay", 400, 330, "Dom", 0)).put(e("move", 330, 315, null, 1700)).put(e("stay", 315, 20, "Szkoła", 0)).put(e("move", 20, 2, null, 1700)))))
                    .put("summary", JSONObject().put(a, JSONObject().put("meters", 3400)))
                thread {
                    repeat(200) {
                        Thread.sleep(250)
                        val week = JSONObject().put("ok", true).put("members", JSONObject().put(a, JSONObject().put("name", "Zosia").put("days", 6).put("meters", 48200).put("awayMs", 151200000L).put("maxKmh", 74)
                            .put("places", JSONArray().put(JSONObject().put("name", "Szkoła").put("visits", 5).put("ms", 108000000L)).put(JSONObject().put("name", "Basen").put("visits", 2).put("ms", 9000000L)).put(JSONObject().put("name", "Babcia").put("visits", 1).put("ms", 2700000L)))))
                        runOnUiThread {
                            if (it > 14) for (i in 3..6) Engine.reply("q$i", week.toString())
                            Engine.reply("q1", JSONObject().put("ok", true).put("keep", 30).put("days", JSONArray().put(day).put("2026-12-20").put("2026-12-19")).toString())
                            if (it <= 14) for (i in 2..2) Engine.reply("q$i", data.toString())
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
