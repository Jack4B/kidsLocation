package app.starlingmap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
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
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

// Travel history (R2-3): up to 30 days of what this phone recorded, per day
// and person. The data stays in the page's store; this asks for one day at a
// time through Engine.query and shows the route on the map (RouteMap.kt).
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
        data = if (d == WEEK) ask("history.week") else ask("history.day", JSONObject().put("day", d))
        val ms = data?.optJSONObject("members")
        if (ms != null && (member == null || !ms.has(member))) member = ms.keys().asSequence().firstOrNull()
    }

    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().glow().windowInsetsPadding(WindowInsets.statusBars)) {
            val members = data?.optJSONObject("members")
            val mine = member?.let { members?.optJSONObject(it) }
            val list = entries(mine?.optJSONArray("timeline"))
            val points = mine?.optJSONArray("points")?.takeIf { it.length() > 0 }
            // The stop or trip the map is looking at; a tap on it again shows the whole day.
            var picked by remember(member, data) { mutableStateOf<Entry?>(null) }
            Column(Modifier.padding(horizontal = 16.dp)) {
                ScreenTitle(mine?.optString("name").orEmpty().ifEmpty { "Historia podróży" }, back)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                val chips = days.orEmpty().map { it to dayLabel(it) }
                Chips(if (chips.isEmpty()) chips else listOf(WEEK to "7 dni") + chips, day) { day = it }
                if (members != null && members.length() > 1) {
                    Chips(
                        members.keys().asSequence().map { it to members.optJSONObject(it)?.optString("name").orEmpty().ifEmpty { "Osoba" } }.toList(),
                        member,
                    ) { member = it }
                }
                if (days != null && days!!.isEmpty() && error == null) {
                    Text("Brak zapisów. Historia zbiera się od teraz, gdy aplikacja odbiera pozycje.")
                }
            }
            if (day == WEEK) {
                if (mine != null) WeekList(mine)
                return@Column
            }
            // The map stays put while the day scrolls under it.
            if (points != null) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth().weight(1.1f).padding(horizontal = 12.dp),
                ) {
                    RouteMap(
                        JSONObject()
                            .put("points", points)
                            .put("timeline", mine?.optJSONArray("timeline") ?: JSONArray())
                            .put("basemap", data?.optString("basemap"))
                            .put("theme", if (Look.dark) "dark" else "light")
                            .toString(),
                        picked?.let { it.start to it.end },
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = WindowInsets.navigationBars.add(WindowInsets(left = 16.dp, right = 16.dp, bottom = 16.dp)).asPaddingValues(),
            ) {
                if (mine != null) {
                    val sum = data?.optJSONObject("summary")?.optJSONObject(member!!)
                    item {
                        Text(
                            km(sum?.optInt("meters") ?: 0) + " w ciągu dnia",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    }
                }
                itemsIndexed(list) { i, e -> EntryLine(e, i == list.lastIndex, e == picked) { picked = if (e == picked) null else e } }
                item {
                    Spacer(Modifier.height(12.dp))
                    Note("Historia jest tylko na tym telefonie: to, co odebrał przez ostatnie $keep dni, gdy był włączony. Dotknij postoju albo drogi, żeby zobaczyć je na mapie.")
                }
            }
        }
    }
}

private const val WEEK = "week"

private fun hours(ms: Long): String {
    val min = ms / 60_000
    return if (min < 60) "$min min" else "${min / 60} h"
}

private fun times(n: Int) = if (n == 1) "raz" else "$n razy"

// The last seven days of one person in a few numbers, then the places they were at.
@Composable
private fun WeekList(m: JSONObject) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 14.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat(km(m.optInt("meters")), "przebyte")
            if (!m.isNull("awayMs")) Stat(hours(m.optLong("awayMs")), "poza domem")
            if (!m.isNull("maxKmh")) Stat("${m.optInt("maxKmh")} km/h", "najszybciej")
        }
        val places = m.optJSONArray("places")
        if (places != null && places.length() > 0) {
            Group("Odwiedzone miejsca") {
                for (i in 0 until places.length()) {
                    val p = places.optJSONObject(i) ?: continue
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(16.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(p.optString("name"), times(p.optInt("visits")), Modifier.weight(1f))
                        Text(hours(p.optLong("ms")), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        Note("Policzone na tym telefonie z historii podróży, dni z zapisem: ${m.optInt("days")}. Czas poza domem liczy się od miejsca o nazwie „Dom”. Nic nie jest wysyłane.")
    }
}

@Composable
private fun RowScope.Stat(value: String, label: String) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.weight(1f).fillMaxHeight()) {
        Column(Modifier.padding(14.dp, 16.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge)
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun EntryLine(e: Entry, last: Boolean, on: Boolean, pick: () -> Unit) {
    val mins = max(1L, (e.end - e.start) / 60000)
    val span = if (mins < 60) "$mins min" else "${mins / 60} h ${mins % 60} min"
    val detail = if (e.stay) {
        "do ${hm(e.end)}, $span"
    } else {
        "$span, ${km(e.meters)}" + (e.maxKmh?.let { ", najwięcej $it km/h" } ?: "")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .clickable(role = Role.Button, onClick = pick)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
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
