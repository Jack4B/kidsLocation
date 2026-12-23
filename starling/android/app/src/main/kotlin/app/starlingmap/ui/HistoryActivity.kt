package app.starlingmap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.starlingmap.Engine
import app.starlingmap.Screens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.cos
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

// Travel history (R2-3): up to 30 days of what this phone recorded, per day
// and person. The data stays in the page's store; this asks for one day at a
// time through Engine.query and draws the route as a sketch, no map tiles.
class HistoryActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MEMBER = "member"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Screens.apply(this)
        val first = intent.getStringExtra(EXTRA_MEMBER)?.takeIf { Regex("^[0-9a-f]{32}$").matches(it) }
        val theme = runCatching { JSONObject(Engine.latest).optJSONObject("settings")?.optString("theme") }.getOrNull() ?: "auto"
        setContent { BliskoTheme(theme, bars = true) { HistoryScreen(first) { finish() } } }
    }
}

private suspend fun ask(name: String, args: JSONObject = JSONObject()): JSONObject? = suspendCoroutine { cont ->
    Engine.query(name, args) { json -> cont.resume(runCatching { JSONObject(json) }.getOrNull()) }
}

private data class Entry(val stay: Boolean, val start: Long, val end: Long, val place: String?, val meters: Int, val maxKmh: Int?)

private fun entries(a: JSONArray?): List<Entry> = (0 until (a?.length() ?: 0)).mapNotNull { i ->
    val e = a!!.optJSONObject(i) ?: return@mapNotNull null
    Entry(
        stay = e.optString("kind") == "stay",
        start = e.optLong("start"),
        end = e.optLong("end"),
        place = e.optString("place").takeIf { it.isNotEmpty() && it != "null" },
        meters = e.optInt("meters", 0),
        maxKmh = if (e.isNull("maxKmh")) null else e.optInt("maxKmh"),
    )
}

private val HM = SimpleDateFormat("H:mm", Locale.forLanguageTag("pl"))
private val DAY = SimpleDateFormat("EEE d MMM", Locale.forLanguageTag("pl"))
private fun hm(t: Long) = HM.format(Date(t))
private fun km(m: Int) = if (m < 1000) "$m m" else String.format(Locale.forLanguageTag("pl"), "%.1f km", m / 1000.0)

@Composable
private fun HistoryScreen(firstMember: String?, back: () -> Unit) {
    var days by remember { mutableStateOf<List<String>?>(null) }
    var keep by remember { mutableStateOf(30) }
    var day by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var member by remember { mutableStateOf(firstMember) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val r = ask("history.days")
        if (r?.optBoolean("ok") != true) {
            error = "Odblokuj aplikację, żeby zobaczyć historię."
            days = emptyList()
            return@LaunchedEffect
        }
        val a = r.optJSONArray("days")
        days = (0 until (a?.length() ?: 0)).map { a!!.getString(it) }
        keep = r.optInt("keep", 30)
        day = days?.firstOrNull()
    }
    LaunchedEffect(day) {
        val d = day ?: return@LaunchedEffect
        data = null
        data = ask("history.day", JSONObject().put("day", d))
        val ms = data?.optJSONObject("members")
        if (ms != null && (member == null || !ms.has(member))) member = ms.keys().asSequence().firstOrNull()
    }

    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().glow()) {
            val members = data?.optJSONObject("members")
            val mine = member?.let { members?.optJSONObject(it) }
            val list = entries(mine?.optJSONArray("timeline"))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = WindowInsets.systemBars.add(WindowInsets(left = 16.dp, right = 16.dp, bottom = 16.dp)).asPaddingValues(),
            ) {
                item { ScreenTitle(mine?.optString("name").orEmpty().ifEmpty { "Historia podróży" }, back) }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                item {
                    Chips(days.orEmpty().map { it to dayLabel(it) }, day) { day = it }
                }
                if (members != null && members.length() > 1) {
                    item {
                        Chips(
                            members.keys().asSequence().map { it to members.optJSONObject(it)?.optString("name").orEmpty().ifEmpty { "Osoba" } }.toList(),
                            member,
                        ) { member = it }
                    }
                }
                if (days != null && days!!.isEmpty() && error == null) {
                    item { Text("Brak zapisów. Historia zbiera się od teraz, gdy aplikacja odbiera pozycje.") }
                }
                mine?.optJSONArray("points")?.let { pts ->
                    if (pts.length() > 1) item { RouteSketch(pts) }
                }
                if (mine != null) {
                    val sum = data?.optJSONObject("summary")?.optJSONObject(member!!)
                    item {
                        Text(
                            km(sum?.optInt("meters") ?: 0) + " w ciągu dnia",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
                itemsIndexed(list) { i, e -> EntryLine(e, i == list.lastIndex) }
                item {
                    Spacer(Modifier.height(20.dp))
                    Note("Historia jest tylko na tym telefonie: to, co odebrał przez ostatnie $keep dni, gdy był włączony.")
                }
            }
        }
    }
}

private fun dayLabel(d: String): String {
    val date = runCatching { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(d)!! }.getOrNull() ?: return d
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.time
    return when (d) {
        key.format(Date()) -> "Dziś"
        key.format(yesterday) -> "Wczoraj"
        else -> DAY.format(date)
    }
}

@Composable
private fun Chips(choices: List<Pair<String, String>>, value: String?, pick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((id, label) in choices) {
            val on = id == value
            Box(
                Modifier
                    .clip(CircleShape)
                    .then(if (on) Modifier.background(Look.accent) else Modifier.background(MaterialTheme.colorScheme.surface))
                    .selectable(selected = on, role = Role.RadioButton) { pick(id) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

// One stop or trip on the day's line: when, what, how long.
@Composable
private fun EntryLine(e: Entry, last: Boolean) {
    val mins = max(1L, (e.end - e.start) / 60000)
    val span = if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
    val detail = if (e.stay) {
        "do ${hm(e.end)}, $span"
    } else {
        "$span, ${km(e.meters)}" + (e.maxKmh?.let { ", najwięcej $it km/h" } ?: "")
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            hm(e.start),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 40.dp).padding(top = 9.dp),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (e.stay) Look.green else Look.violet),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (e.stay) Icons.Pin else Icons.Route, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(MaterialTheme.colorScheme.outlineVariant))
        }
        Column(Modifier.weight(1f).padding(top = 1.dp, bottom = 22.dp)) {
            Text(if (e.stay) (e.place ?: "Postój") else "W drodze", style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// The day's route as a line in its own box: north up, scaled to fit.
@Composable
private fun RouteSketch(pts: JSONArray) {
    val color = MaterialTheme.colorScheme.primary
    val lats = (0 until pts.length()).map { pts.getJSONObject(it).optDouble("lat") }
    val lons = (0 until pts.length()).map { pts.getJSONObject(it).optDouble("lon") }
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Canvas(Modifier.fillMaxWidth().height(220.dp).padding(16.dp)) {
            val k = cos(Math.toRadians(lats.average()))
            val minX = lons.min() * k
            val maxX = lons.max() * k
            val minY = lats.min()
            val maxY = lats.max()
            val span = max(max(maxX - minX, maxY - minY), 1e-6)
            val scale = minOf(size.width, size.height) / span
            val ox = (size.width - (maxX - minX) * scale) / 2
            val oy = (size.height - (maxY - minY) * scale) / 2
            fun at(i: Int) = Offset((ox + (lons[i] * k - minX) * scale).toFloat(), (oy + (maxY - lats[i]) * scale).toFloat())
            val path = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (i in 1 until lats.size) lineTo(at(i).x, at(i).y)
            }
            drawPath(path, color, style = Stroke(width = 6f))
            drawCircle(color, radius = 10f, center = at(lats.size - 1))
        }
    }
}
