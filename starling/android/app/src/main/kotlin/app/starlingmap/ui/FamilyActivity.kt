package app.starlingmap.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.starlingmap.Engine
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.delay
import org.json.JSONObject

// The circle at a glance (R2-5): who is where, how fresh, battery, caption.
// Live from the engine snapshot; every action goes back to the page as a
// command, so the map, the chat and the checks stay where they are.
class FamilyActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            var snap by remember { mutableStateOf(parse(Engine.latest)) }
            DisposableEffect(Unit) {
                val stop = Engine.listen { json -> runOnUiThread { snap = parse(json) } }
                onDispose { stop() }
            }
            val theme = snap?.optJSONObject("settings")?.optString("theme", "auto") ?: "auto"
            BliskoTheme(theme) {
                FamilyScreen(
                    people = people(snap),
                    sharing = snap?.optBoolean("sharing") == true,
                    locked = snap?.optBoolean("locked") == true,
                    back = { finish() },
                    map = { id ->
                        Engine.command("member.focus", JSONObject().put("id", id))
                        finish()
                    },
                    chat = { id ->
                        Engine.command("chat.open", JSONObject().put("id", id))
                        finish()
                    },
                    history = { id -> startActivity(Intent(this, HistoryActivity::class.java).putExtra(HistoryActivity.EXTRA_MEMBER, id)) },
                    toggleShare = { Engine.command("share.toggle") },
                )
            }
        }
    }
}

private fun parse(json: String): JSONObject? = if (json.isEmpty()) null else runCatching { JSONObject(json) }.getOrNull()

internal data class Person(
    val id: String,
    val name: String,
    val emoji: String,
    val hue: Int,
    val status: String,
    val ts: Long,
    val bat: Double?,
    val st: String?,
    val place: String?,
    val unread: Int,
)

private val ID = Regex("^[0-9a-f]{32}$")

internal fun people(snap: JSONObject?): List<Person> {
    val a = snap?.optJSONArray("members") ?: return emptyList()
    return (0 until a.length()).mapNotNull { i ->
        val m = a.optJSONObject(i) ?: return@mapNotNull null
        val id = m.optString("id")
        if (!ID.matches(id)) return@mapNotNull null
        Person(
            id = id,
            name = m.optString("name").takeIf { it.isNotEmpty() && it != "null" } ?: "Osoba",
            emoji = m.optString("emoji").takeIf { it.isNotEmpty() && it != "null" } ?: "",
            hue = if (m.isNull("hue")) 160 else m.optInt("hue", 160),
            status = m.optString("status", "live"),
            ts = if (m.isNull("ts")) 0L else m.optLong("ts"),
            bat = if (m.isNull("bat")) null else m.optDouble("bat"),
            st = m.optString("st").takeIf { it.isNotEmpty() && it != "null" },
            place = m.optString("place").takeIf { it.isNotEmpty() && it != "null" },
            unread = m.optInt("unread", 0),
        )
    }.sortedBy { RANK[it.status] ?: 9 }
}

private val RANK = mapOf("sos" to 0, "overdue" to 1, "live" to 2, "checkin" to 2, "stale" to 3, "stopped" to 4)

internal fun statusLabel(s: String): String = when (s) {
    "sos" -> "SOS"
    "overdue" -> "Spóźnia się"
    "live" -> "Na żywo"
    "checkin" -> "Dał znać"
    "stale" -> "Dawno bez sygnału"
    "stopped" -> "Nie udostępnia"
    else -> "Na żywo"
}

internal fun ago(now: Long, ts: Long): String {
    if (ts <= 0) return ""
    val min = ((now - ts).coerceAtLeast(0) / 60_000).toInt()
    return when {
        min < 1 -> "przed chwilą"
        min < 60 -> "$min min temu"
        min < 24 * 60 -> "${min / 60} h temu"
        else -> "${min / (24 * 60)} d temu"
    }
}

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun FamilyScreen(
    people: List<Person>,
    sharing: Boolean,
    locked: Boolean,
    back: () -> Unit,
    map: (String) -> Unit,
    chat: (String) -> Unit,
    history: (String) -> Unit,
    toggleShare: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val haze = remember { HazeState() }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().hazeSource(haze),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 104.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { ShareCard(sharing, toggleShare) }
                if (locked) {
                    item { Text("Odblokuj aplikację, żeby zobaczyć rodzinę.", color = MaterialTheme.colorScheme.error) }
                } else if (people.isEmpty()) {
                    item { Text("Nikt jeszcze nie udostępnia. Zaproś rodzinę w ustawieniach, w grupie Rodzina.") }
                }
                items(people, key = { it.id }) { p -> PersonCard(p, now, map, chat, history) }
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
                Text("Rodzina", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ShareCard(sharing: Boolean, toggleShare: () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (sharing) "Udostępniasz lokalizację" else "Nie udostępniasz lokalizacji", fontWeight = FontWeight.SemiBold)
                Text(
                    if (sharing) "Rodzina widzi, gdzie jesteś" else "Rodzina widzi ostatnią pozycję",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = toggleShare, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (sharing) "Wyłącz" else "Włącz")
            }
        }
    }
}

@Composable
private fun PersonCard(p: Person, now: Long, map: (String) -> Unit, chat: (String) -> Unit, history: (String) -> Unit) {
    val sos = p.status == "sos"
    val container = if (sos) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Color.hsv(p.hue.mod(360).toFloat(), 0.45f, 0.85f)),
                    contentAlignment = Alignment.Center,
                ) { Text(p.emoji.ifEmpty { p.name.take(1) }, fontSize = 20.sp) }
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val line = listOfNotNull(statusLabel(p.status), p.place, ago(now, p.ts).ifEmpty { null }).joinToString(" · ")
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                p.bat?.let { b ->
                    val pct = (b * 100).toInt().coerceIn(0, 100)
                    Text("$pct%", color = if (pct <= 15) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            p.st?.let { Text("„$it”", style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { map(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Mapa") }
                FilledTonalButton(onClick = { history(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Historia") }
                FilledTonalButton(onClick = { chat(p.id) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(if (p.unread > 0) "Czat (${p.unread})" else "Czat")
                }
            }
        }
    }
}
