package app.starlingmap

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.RemoteViews
import app.starlingmap.ui.Person
import app.starlingmap.ui.people
import app.starlingmap.ui.whereText
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// The family on the home screen: who, where, since when, battery. It shows the
// engine snapshot the page last pushed and stores nothing of its own. Every
// line carries the clock time of that person's last signal, because the
// launcher keeps the last picture for as long as Blisko is not running.
class FamilyWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = draw(ctx, mgr, ids, parse(Engine.latest))

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: Bundle) =
        draw(ctx, mgr, intArrayOf(id), parse(Engine.latest))

    companion object {
        private const val ROWS = 4
        private const val ROW_DP = 48
        // Our own padding and the margin launchers add around a widget.
        private const val EDGE_DP = 28
        private const val FACE_PX = 132
        private const val SETTLE_MS = 1_000L
        private val main = Handler(Looper.getMainLooper())

        @Volatile
        private var shown = ""

        // Called once per process. Redraws only when something on it changed.
        fun follow(ctx: Context) {
            val app = ctx.applicationContext
            val redraw = Runnable {
                runCatching {
                    val snap = parse(Engine.latest)
                    val key = keyOf(snap)
                    if (key == shown) return@runCatching
                    val mgr = AppWidgetManager.getInstance(app) ?: return@runCatching
                    val ids = mgr.getAppWidgetIds(ComponentName(app, FamilyWidget::class.java))
                    if (ids.isEmpty()) return@runCatching
                    shown = key
                    draw(app, mgr, ids, snap)
                }
            }
            Engine.listen {
                main.removeCallbacks(redraw)
                main.postDelayed(redraw, SETTLE_MS)
            }
        }

        // A wipe leaves no name and no place on the home screen.
        fun clear(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            draw(ctx, mgr, mgr.getAppWidgetIds(ComponentName(ctx, FamilyWidget::class.java)), null)
        }

        private fun parse(json: String): JSONObject? =
            if (json.isEmpty()) null else runCatching { JSONObject(json) }.getOrNull()

        private fun family(snap: JSONObject?): List<Person> =
            if (snap == null || snap.optBoolean("demo") || snap.optBoolean("locked")) emptyList() else people(snap)

        private fun keyOf(snap: JSONObject?): String =
            message(snap) + family(snap).joinToString("|") { "${it.id}${it.name}${it.emoji}${it.hue}${line(it)}${battery(it)}" }

        private fun message(snap: JSONObject?): String = when {
            snap == null || snap.optBoolean("demo") -> "Otwórz Blisko, żeby zobaczyć rodzinę"
            snap.optBoolean("locked") -> "Blisko jest zablokowane"
            else -> "W kręgu nie ma jeszcze nikogo więcej"
        }

        private fun line(p: Person): String = if (p.ts <= 0) whereText(p) else "${whereText(p)}, ${clock(p.ts)}"

        private fun clock(ts: Long): String {
            val day = SimpleDateFormat("yyyyMMdd", Locale.ROOT)
            val at = Date(ts)
            val today = day.format(at) == day.format(Date())
            return SimpleDateFormat(if (today) "H:mm" else "d MMM, H:mm", Locale("pl")).format(at)
        }

        private fun battery(p: Person): String = p.bat?.let { "${(it * 100).toInt().coerceIn(0, 100)}%" } ?: ""

        private fun open(ctx: Context, member: String?): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java)
            if (member != null) i.putExtra(MainActivity.EXTRA_MEMBER, member)
            return PendingIntent.getActivity(
                ctx, "widget-${member.orEmpty()}".hashCode(), i,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        private fun face(p: Person): Bitmap {
            val b = Bitmap.createBitmap(FACE_PX, FACE_PX, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val r = FACE_PX / 2f
            val hue = p.hue.mod(360).toFloat()
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f, 0f, FACE_PX.toFloat(), FACE_PX.toFloat(),
                android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.27f, 1f)),
                android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.58f, 0.96f)),
                Shader.TileMode.CLAMP,
            )
            c.drawCircle(r, r, r, paint)
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF14201C.toInt()
                textSize = FACE_PX * 0.5f
                textAlign = Paint.Align.CENTER
            }
            c.drawText(p.emoji.ifEmpty { p.name.take(1) }, r, r - (text.ascent() + text.descent()) / 2, text)
            return b
        }

        private fun draw(ctx: Context, mgr: AppWidgetManager, ids: IntArray, snap: JSONObject?) {
            val all = family(snap)
            for (id in ids) {
                val high = mgr.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                val fit = if (high <= 0) ROWS else ((high - EDGE_DP) / ROW_DP).coerceIn(1, ROWS)
                val v = RemoteViews(ctx.packageName, R.layout.widget_family)
                v.setOnClickPendingIntent(android.R.id.background, open(ctx, null))
                v.removeAllViews(R.id.widget_rows)
                v.setViewVisibility(R.id.widget_empty, if (all.isEmpty()) View.VISIBLE else View.GONE)
                if (all.isEmpty()) v.setTextViewText(R.id.widget_empty, message(snap))
                for (p in all.take(fit)) {
                    val row = RemoteViews(ctx.packageName, R.layout.widget_person)
                    val alarm = p.status == "sos" || p.status == "overdue"
                    row.setImageViewBitmap(R.id.widget_face, face(p))
                    row.setTextViewText(R.id.widget_name, p.name)
                    row.setTextViewText(R.id.widget_where, line(p))
                    row.setTextColor(R.id.widget_where, ctx.getColor(if (alarm) R.color.widget_alarm else R.color.starling_fg_dim))
                    row.setTextViewText(R.id.widget_battery, battery(p))
                    row.setOnClickPendingIntent(R.id.widget_row, open(ctx, p.id))
                    v.addView(R.id.widget_rows, row)
                }
                mgr.updateAppWidget(id, v)
            }
        }
    }
}
