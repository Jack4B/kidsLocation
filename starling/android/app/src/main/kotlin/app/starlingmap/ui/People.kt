package app.starlingmap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

// People of the circle as the native screens show them, read from the engine snapshot.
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
    val act: String?,
    val acc: Double?,
    val verified: Boolean,
    val phone: PhoneInfo?,
    val eta: String?,
    val lat: Double?,
    val lon: Double?,
)

// What the engine knows about someone's phone (phone.js phoneView).
internal class PhoneInfo(val can: Boolean, val why: String?, val vendor: String, val ring: String?, val lost: String?, val pin: String?)

private val ID = Regex("^[0-9a-f]{32}$")

private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun people(snap: JSONObject?): List<Person> {
    val a = snap?.optJSONArray("members") ?: return emptyList()
    return (0 until a.length()).mapNotNull { i ->
        val m = a.optJSONObject(i) ?: return@mapNotNull null
        val id = m.optString("id")
        if (!ID.matches(id)) return@mapNotNull null
        Person(
            id = id,
            name = m.text("name") ?: "Osoba",
            emoji = m.text("emoji") ?: "",
            hue = if (m.isNull("hue")) 160 else m.optInt("hue", 160),
            status = m.optString("status", "live"),
            ts = if (m.isNull("ts")) 0L else m.optLong("ts"),
            bat = if (m.isNull("bat")) null else m.optDouble("bat"),
            st = m.text("st"),
            place = m.text("place"),
            act = m.text("act"),
            acc = if (m.isNull("acc")) null else m.optDouble("acc"),
            verified = m.optBoolean("verified"),
            phone = m.optJSONObject("phone")?.let { PhoneInfo(it.optBoolean("can"), it.text("why"), it.text("vendor") ?: "other", it.text("ring"), it.text("lost"), it.text("pin")) },
            eta = m.optJSONObject("eta")?.let { "${it.text("place") ?: "Cel"} za ok. ${it.optInt("min")} min" },
            lat = m.optDouble("lat").takeIf { it.isFinite() },
            lon = m.optDouble("lon").takeIf { it.isFinite() },
        )
    }.sortedBy { RANK[it.status] ?: 9 }
}

private val RANK = mapOf("sos" to 0, "overdue" to 1, "live" to 2, "checkin" to 2, "stale" to 3, "stopped" to 4)

internal fun ago(now: Long, ts: Long): String {
    if (ts <= 0) return "brak sygnału"
    val min = ((now - ts).coerceAtLeast(0) / 60_000).toInt()
    return when {
        min < 1 -> "teraz"
        min < 60 -> "$min min temu"
        min < 24 * 60 -> "${min / 60} h temu"
        else -> "${min / (24 * 60)} d temu"
    }
}

// Where someone is, in words. An alarm or a silence comes before the place.
internal fun whereText(p: Person): String = when (p.status) {
    "sos" -> "SOS"
    "overdue" -> "Nie dał(a) znać na czas"
    "stopped" -> "Nie udostępnia"
    "stale" -> p.place?.let { "Ostatnio: $it" } ?: "Brak sygnału"
    else -> p.place ?: p.eta ?: when (p.act) {
        "w" -> "Idzie"
        "c" -> "Jedzie rowerem"
        "d" -> "Jedzie autem"
        else -> "Na mapie"
    }
}

@Composable
internal fun Avatar(p: Person, size: Dp) = Face(p.emoji, p.name, p.hue, size)

@Composable
internal fun Face(emoji: String, name: String, hue: Int, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Look.face(hue)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji.ifEmpty { name.take(1) }, fontSize = (size.value * 0.5f).sp, color = Color(0xFF14201C)) }
}

// Home and school get their own picture, any other place the pin.
private fun placeIcon(name: String): ImageVector {
    val n = name.lowercase()
    return when {
        n.startsWith("dom") -> Icons.Home
        "szko" in n || "przedszkol" in n -> Icons.School
        else -> Icons.Pin
    }
}

// A pin before a place, a route before a movement: a place is never read as a name.
@Composable
internal fun WhereLine(p: Person, now: Long) {
    val alarm = p.status == "sos" || p.status == "overdue"
    val color = if (alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val icon = when {
        alarm || p.status == "stopped" -> null
        p.place != null -> placeIcon(p.place)
        p.act == "d" -> Icons.Car
        p.eta != null -> Icons.Route
        p.act == "w" || p.act == "c" -> Icons.Route
        else -> Icons.Pin
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(17.dp))
        Text(
            "${whereText(p)}, ${ago(now, p.ts)}",
            style = MaterialTheme.typography.bodyMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// The battery as a ring around its percent; amber when it is nearly flat.
@Composable
internal fun Battery(level: Double) {
    val pct = (level * 100).toInt().coerceIn(0, 100)
    val low = pct <= 20
    val color = if (low) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Box(
        Modifier
            .size(44.dp)
            .clearAndSetSemantics { contentDescription = "Bateria $pct procent" }
            .drawBehind {
                val w = 4.dp.toPx()
                val at = Offset(w / 2, w / 2)
                val box = Size(size.width - w, size.height - w)
                drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
                drawArc(color, -90f, 360f * pct / 100, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$pct%",
            // Sized by the ring, not the system font scale, so it never spills over.
            fontSize = with(LocalDensity.current) { (if (pct == 100) 10.5.dp else 12.dp).toSp() },
            fontWeight = FontWeight.Bold,
            color = if (low) color else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}
