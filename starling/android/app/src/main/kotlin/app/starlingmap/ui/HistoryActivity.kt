package app.starlingmap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.starlingmap.Engine
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.math.cos
import kotlin.math.max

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
        val first = intent.getStringExtra(EXTRA_MEMBER)?.takeIf { Regex("^[0-9a-f]{32}$").matches(it) }
        val theme = runCatching { JSONObject(Engine.latest).optJSONObject("settings")?.optString("theme") }.getOrNull() ?: "auto"
        setContent { BliskoTheme(theme) { HistoryScreen(first) { finish() } } }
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

@OptIn(ExperimentalHazeMaterialsApi::class)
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

    val haze = remember { HazeState() }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            val members = data?.optJSONObject("members")
            val mine = member?.let { members?.optJSONObject(it) }
            val list = entries(mine?.optJSONArray("timeline"))
            LazyColumn(
                modifier = Modifier.fillMaxSize().hazeSource(haze),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 104.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        "Historia jest tylko na tym telefonie: to, co odebrał przez ostatnie $keep dni, gdy był włączony.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (d in days.orEmpty()) {
                            val label = runCatching { DAY.format(SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(d)!!) }.getOrDefault(d)
                            FilterChip(selected = d == day, onClick = { day = d }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                if (members != null && members.length() > 1) {
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (id in members.keys().asSequence().toList()) {
                                val name = members.optJSONObject(id)?.optString("name").orEmpty().ifEmpty { "Osoba" }
                                FilterChip(selected = id == member, onClick = { member = id }, label = { Text(name) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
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
                            "Razem ${km(sum?.optInt("meters") ?: 0)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                items(list) { e -> EntryCard(e) }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .hazeEffect(state = haze, style = HazeMaterials.thin())
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = back, modifier = Modifier.heightIn(min = 48.dp)) { Text("Wróć") }
                Text("Historia podróży", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun EntryCard(e: Entry) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            val title = if (e.stay) (e.place ?: "Postój") else "W drodze"
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val mins = max(1L, (e.end - e.start) / 60000)
            val detail = if (e.stay) {
                "${hm(e.start)} do ${hm(e.end)}, $mins min"
            } else {
                buildString {
                    append("${hm(e.start)} do ${hm(e.end)}, $mins min, ${km(e.meters)}")
                    e.maxKmh?.let { append(", maks. $it km/h") }
                }
            }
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
        shape = RoundedCornerShape(20.dp),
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
