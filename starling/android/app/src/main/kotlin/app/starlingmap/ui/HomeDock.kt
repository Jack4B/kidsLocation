package app.starlingmap.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.starlingmap.Engine
import app.starlingmap.MainActivity
import app.starlingmap.PageHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// R2-5b: the home screen as in the mockup the owner picked on 2026-12-23. The
// Leaflet map stays in the WebView under it; this panel replaces the web sheet,
// tab bar and person card for good (R7-1): alerts, an active SOS and everything
// about a person are drawn here, so the old look never shows beside the new one.
object HomeDock {
    // Set by the page through the bridge, read by the dock.
    var shown by mutableStateOf(false)

    fun view(ctx: Context): ComposeView = ComposeView(ctx).apply {
        setContent { Dock() }
    }
}

private fun parse(json: String): JSONObject? = if (json.isEmpty()) null else runCatching { JSONObject(json) }.getOrNull()

@Composable
private fun Dock() {
    var snap by remember { mutableStateOf(parse(Engine.latest)) }
    DisposableEffect(Unit) {
        val stop = Engine.listen { json -> android.os.Handler(android.os.Looper.getMainLooper()).post { snap = parse(json) } }
        onDispose { stop() }
    }
    val theme = snap?.optJSONObject("settings")?.optString("theme", "auto") ?: "auto"
    val density = LocalDensity.current
    val ctx = LocalContext.current
    // Small unless the person pulled it up; the choice outlives the app.
    val prefs = remember { ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE) }
    var wide by remember { mutableStateOf(prefs.getBoolean(WIDE, false)) }
    fun setWide(on: Boolean) {
        wide = on
        prefs.edit().putBoolean(WIDE, on).apply()
    }
    var dockDp by remember { mutableIntStateOf(-1) }
    // And again when the page hands the screen over: a page that was loaded anew has forgotten it.
    LaunchedEffect(dockDp, HomeDock.shown) {
        // CSS pixels are dp in the WebView, so the page can keep the map clear. Once per change, not per frame.
        delay(120)
        if (dockDp >= 0) PageHost.eval("document.documentElement.style.setProperty('--native-dock','${dockDp}px')")
    }
    BliskoTheme(theme) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                visible = HomeDock.shown,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                // A card floating over the map; the box around it is what the page must keep clear.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { c -> dockDp = with(density) { c.size.height.toDp().value }.toInt() }
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(34.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 12.dp,
                        modifier = Modifier.drags(wide) { setWide(it) },
                    ) { Box(Modifier.animateContentSize()) { DockBody(snap, wide) { setWide(it) } } }
                }
            }
        }
    }
}

@Composable
private fun DockBody(snap: JSONObject?, wide: Boolean, setWide: (Boolean) -> Unit) {
    val people = people(snap)
    val picked = snap?.takeIf { !it.isNull("focus") }?.optString("focus")
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    Column {
        val person = people.firstOrNull { it.id == picked }
        Handle(wide) { setWide(!wide) }
        Alerts(snap)
        when {
            snap?.optBoolean("sos") == true -> SosPanel(snap)
            person != null -> PersonPanel(person, snap?.optJSONObject("me"), now, snap?.optString("ask") == "ready", snap?.optBoolean("demo") == true, wide)
            wide || people.isEmpty() -> ListPanel(snap, people, now)
            else -> SmallPanel(snap, people) { setWide(true) }
        }
    }
}

// The panel's headline: an alarm first, then whether everyone can be seen.
private fun headline(people: List<Person>): String {
    val alarm = people.firstOrNull { it.status == "sos" } ?: people.firstOrNull { it.status == "overdue" }
    val seen = people.count { it.status == "live" || it.status == "checkin" }
    return when {
        alarm != null -> "${alarm.name}: ${if (alarm.status == "sos") "SOS" else "brak znaku na czas"}"
        seen == people.size -> if (seen == 1) "${people[0].name} na mapie" else "Wszyscy widoczni"
        seen == 0 -> "Teraz nikogo nie widać"
        else -> "Widać $seen z ${people.size}"
    }
}

private fun count(n: Int): String = when {
    n == 1 -> "1 osoba"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "$n osoby"
    else -> "$n osób"
}

@Composable
private fun ListPanel(snap: JSONObject?, people: List<Person>, now: Long) {
    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
        if (people.isEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Nikogo tu jeszcze nie ma", style = MaterialTheme.typography.titleLarge)
                    Text("Zaproś rodzinę kodem albo linkiem", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                MainButton("Zaproś") { openTab("circle") }
            }
        } else {
            Row(Modifier.padding(start = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(headline(people), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val last = people.maxOf { it.ts }
                    Text(
                        "${count(people.size)}, " + if (last <= 0) "brak sygnału" else if (now - last < 120_000) "dane sprzed chwili" else "ostatni sygnał ${ago(now, last)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // Three cards in sight, a bigger family scrolls inside the panel.
        Column(
            Modifier.heightIn(max = 246.dp).clip(RoundedCornerShape(24.dp)).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { for (p in people) PersonCard(p, now) }
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ShareState(snap?.optBoolean("sharing") == true, snap?.optString("note").orEmpty(), Modifier.weight(1f))
            SosHold()
        }
        Extras(snap)
        HomeTabs(snap)
    }
}

@Composable
private fun HomeTabs(snap: JSONObject?) {
    BottomTabs(
        Tab.Map,
        snap?.optInt("unread", 0) ?: 0,
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(5.dp),
    ) { tab ->
        when (tab) {
            Tab.Map -> Unit
            Tab.Chat -> openTab("chat")
            Tab.Places -> openTab("places")
            // The page asks for the PIN first in child mode.
            Tab.Settings -> Engine.command("settings.open")
        }
    }
}

// Folded: who is where in one row, SOS still under the thumb, and the bar. A
// problem with sharing keeps its line, because nobody would open the panel to look for it.
@Composable
private fun SmallPanel(snap: JSONObject?, people: List<Person>, open: () -> Unit) {
    val sharing = snap?.optBoolean("sharing") == true
    val note = snap?.optString("note").orEmpty()
    Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!sharing || note.isNotEmpty()) {
            Text(
                if (!sharing) "Rodzina Cię nie widzi, udostępnianie jest wyłączone" else note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.fillMaxWidth().clip(CircleShape).clickable(role = Role.Button, onClick = open).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).clip(CircleShape).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) { for (p in people) PersonChip(p) }
            SosHold(small = true)
        }
        HomeTabs(snap)
    }
}

@Composable
private fun PersonChip(p: Person) {
    val alarm = p.status == "sos" || p.status == "overdue"
    val quiet = p.status == "stale" || p.status == "stopped"
    val c = if (alarm) MaterialTheme.colorScheme.error else if (quiet) MaterialTheme.colorScheme.outline else Look.person(p.hue)
    Row(
        Modifier
            .clip(CircleShape)
            .background(c.copy(alpha = 0.18f).compositeOver(MaterialTheme.colorScheme.surface))
            .clickable(role = Role.Button) { Engine.command("member.focus", JSONObject().put("id", p.id)) }
            .heightIn(min = 52.dp)
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Avatar(p, 40.dp)
        Column(Modifier.widthIn(max = 96.dp)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                whereText(p),
                style = MaterialTheme.typography.bodySmall,
                color = if (alarm) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// Tinted with the person's own colour, the one of their pin on the map.
@Composable
private fun PersonCard(p: Person, now: Long) {
    val surface = MaterialTheme.colorScheme.surface
    val quiet = p.status == "stale" || p.status == "stopped"
    val alarm = p.status == "sos" || p.status == "overdue"
    val c = if (alarm) MaterialTheme.colorScheme.error else if (quiet) MaterialTheme.colorScheme.outline else Look.person(p.hue)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.horizontalGradient(listOf(c.copy(alpha = 0.24f).compositeOver(surface), c.copy(alpha = 0.07f).compositeOver(surface))))
            .clickable(role = Role.Button) { Engine.command("member.focus", JSONObject().put("id", p.id)) }
            .heightIn(min = 72.dp)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(p, 52.dp)
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            WhereLine(p, now)
        }
        p.bat?.let { Battery(it) }
    }
}

private fun openPhone(ctx: Context, id: String) =
    ctx.startActivity(Intent(ctx, PhoneActivity::class.java).putExtra(PhoneActivity.EXTRA_MEMBER, id))

private fun openTab(tab: String) = Engine.command("tab.open", JSONObject().put("tab", tab))

private const val WIDE = "home_panel_wide"

// Down folds the panel, up opens it.
private fun Modifier.drags(wide: Boolean, setWide: (Boolean) -> Unit): Modifier = pointerInput(wide) {
    var moved = 0f
    detectVerticalDragGestures(
        onDragStart = { moved = 0f },
        onDragEnd = {
            val far = 24.dp.toPx()
            if (moved > far && wide) setWide(false)
            if (moved < -far && !wide) setWide(true)
        },
    ) { change, dy ->
        change.consume()
        moved += dy
    }
}

@Composable
private fun Handle(wide: Boolean, toggle: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            // No ripple: it would paint a grey strip across the top of the panel.
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = toggle)
            .semantics { contentDescription = if (wide) "Zwiń panel" else "Rozwiń panel" }
            .height(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(40.dp).height(5.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)))
    }
}

@Composable
private fun PersonPanel(p: Person, me: JSONObject?, now: Long, canAsk: Boolean, demo: Boolean, wide: Boolean) {
    val ctx = LocalContext.current
    Column(
        Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(p, 56.dp)
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WhereLine(p, now)
            }
            p.bat?.let { Battery(it) }
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(role = Role.Button) { Engine.command("member.unfocus") },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Close, contentDescription = "Wróć do mapy", modifier = Modifier.size(20.dp)) }
        }
        p.st?.let { Text("„$it”", style = MaterialTheme.typography.bodyLarge) }
        // "Lost" outranks a reason for silence; a phone that only might fall asleep waits for the wide panel.
        val lost = p.phone?.lost == "on" || p.phone?.lost == "sent"
        val trouble = trouble(p).takeIf { wide || p.phone?.why != "optimized" }
        if (lost || trouble != null) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f))
                    .clickable(role = Role.Button) { openPhone(ctx, p.id) }
                    .heightIn(min = 52.dp)
                    .padding(16.dp, 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(if (lost) "Oznaczony jako zgubiony" else trouble!!.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(Icons.Next, contentDescription = "Zobacz", modifier = Modifier.size(18.dp))
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action(Icons.Chat, Look.blue, "Napisz", true, Modifier.weight(1f)) { Engine.command("chat.open", JSONObject().put("id", p.id)) }
            Action(Icons.Check, Look.green, if (canAsk) "Zapytaj, czy OK" else "Zapytano", canAsk, Modifier.weight(1f)) {
                Engine.command("member.ask", JSONObject().put("id", p.id))
            }
            Action(Icons.Route, Look.violet, "Trasa", !demo, Modifier.weight(1f)) {
                ctx.startActivity(Intent(ctx, HistoryActivity::class.java).putExtra(HistoryActivity.EXTRA_MEMBER, p.id))
            }
        }
        if (wide) Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column {
                if (p.lat != null && p.lon != null) {
                    LinkRow("Prowadź do tej osoby", spot(p, me)) { navigate(ctx, p) }
                    Divider()
                }
                // People of the demo have no phone to ring and no number to check.
                if (!demo) LinkRow("Znajdź telefon", "Głośne wezwanie, wiadomość dla znalazcy") { openPhone(ctx, p.id) }
                if (!demo) Divider()
                if (!demo) LinkRow("Numer bezpieczeństwa", if (p.verified) "Sprawdzony" else "Jeszcze niesprawdzony") {
                    Engine.command("settings.web", JSONObject().put("focus", "keys"))
                }
            }
        }
    }
}

// How far away, and how sure the phone is of the spot.
private fun spot(p: Person, me: JSONObject?): String {
    val lat = me?.optDouble("lat")?.takeIf { it.isFinite() }
    val lon = me?.optDouble("lon")?.takeIf { it.isFinite() }
    val away = if (lat == null || lon == null) null else {
        val out = FloatArray(1)
        android.location.Location.distanceBetween(lat, lon, p.lat!!, p.lon!!, out)
        val m = out[0].toInt()
        val near = (p.acc ?: 0.0).coerceAtLeast(50.0)
        if (m <= near) "Tuż obok" else if (m < 1000) "$m m stąd" else String.format(java.util.Locale("pl"), "%.1f km stąd", m / 1000f)
    }
    val sure = p.acc?.let { "dokładność około ${it.toInt().coerceAtLeast(1)} m" }
    return listOfNotNull(away, sure).joinToString(", ").replaceFirstChar { it.uppercase() }
}

// The map app the person uses; nothing leaves until they start it there.
private fun navigate(ctx: Context, p: Person) {
    val at = "${p.lat},${p.lon}"
    val uri = android.net.Uri.parse("geo:$at?q=$at(${android.net.Uri.encode(p.name)})")
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        .onFailure { android.widget.Toast.makeText(ctx, "Brak aplikacji z mapami", android.widget.Toast.LENGTH_SHORT).show() }
}

// What asks for attention: one line, opened by a tap into the words and the buttons.
@Composable
private fun Alerts(snap: JSONObject?) {
    val all = snap?.optJSONArray("alerts") ?: return
    val first = all.optJSONObject(0) ?: return
    val id = first.optString("id")
    var open by remember(id) { mutableStateOf(false) }
    val c = when (first.optString("kind")) {
        "sos" -> MaterialTheme.colorScheme.error
        "info" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    Column(
        Modifier
            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.surface))
            .clickable(role = Role.Button) { open = !open }
            .padding(16.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c))
            Text(
                first.optString("title"),
                style = MaterialTheme.typography.titleSmall,
                maxLines = if (open) 4 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (open) "Zwiń" else if (all.length() > 1) "Zobacz (${all.length()})" else "Zobacz",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (open) {
            Text(
                first.optString("text"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
            )
            val actions = first.optJSONArray("actions")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until (actions?.length() ?: 0)) Chip(actions!!.optString(i), i == 0) {
                    Engine.command("alert.act", JSONObject().put("id", id).put("action", i))
                }
            }
        }
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (on) colors.primary else colors.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) colors.onPrimary else colors.onSurface) }
}

// Under the switch: a word to the family, a check-in by a set time, a share that ends by itself.
@Composable
private fun Extras(snap: JSONObject?) {
    val sharing = snap?.optBoolean("sharing") == true
    val until = snap?.optLong("shareUntil", 0L) ?: 0L
    var pick by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(CircleShape).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (pick && sharing) {
            for ((label, ms) in listOf("Bez końca" to 0L, "1 godz." to 3_600_000L, "2 godz." to 7_200_000L, "4 godz." to 14_400_000L)) {
                Chip(label, ms == 0L && until == 0L) {
                    pick = false
                    Engine.command("share.window", JSONObject().put("ms", ms))
                }
            }
        } else {
            Chip("Daj znać, że OK", false) { Engine.command("checkin") }
            if (sharing) {
                val end = if (until > 0L) java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(until)) else null
                Chip(if (end != null) "Udostępniasz do $end" else "Udostępniaj na czas", end != null) { pick = true }
            }
            Chip("Minutnik", false) { Engine.command("timer.open") }
        }
    }
}

// This phone sent an SOS: what the family sees, and the way out of it.
@Composable
private fun SosPanel(snap: JSONObject) {
    Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Look.sos).padding(18.dp, 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("SOS jest aktywny", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text("Rodzina dostaje Twoją pozycję co 15 sekund.", style = MaterialTheme.typography.bodyMedium, color = Color.White)
            val note = snap.optString("note")
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.titleSmall, color = Color.White)
        }
        MainButton("Jestem bezpieczny, odwołaj SOS", Modifier.fillMaxWidth()) { Engine.command("sos.cancel") }
        if (snap.optBoolean("sosHelp")) Chip("Link dla kogoś w pobliżu", false) { Engine.command("sos.help") }
        HomeTabs(snap)
    }
}

@Composable
private fun Action(icon: ImageVector, tint: Brush, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 80.dp)
            .fillMaxHeight()
            .padding(6.dp, 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).then(if (enabled) Modifier.background(tint) else Modifier.background(MaterialTheme.colorScheme.outlineVariant)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = if (enabled) Color.White else soft, modifier = Modifier.size(21.dp)) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (enabled) MaterialTheme.colorScheme.onSurface else soft, textAlign = TextAlign.Center)
    }
}

// The switch asks the page, which confirms (or wants the PIN in child mode) before it turns anything off.
@Composable
private fun ShareState(sharing: Boolean, note: String, modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = sharing, role = Role.Switch) { Engine.command("share.toggle") }
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Toggle(sharing)
        Column {
            val trouble = note.isNotEmpty()
            Text(
                if (sharing && !trouble) "Rodzina Cię widzi" else if (sharing) "Rodzina może Cię nie widzieć" else "Rodzina Cię nie widzi",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                if (trouble) note else if (sharing) "Udostępniasz lokalizację" else "Włącz udostępnianie",
                style = MaterialTheme.typography.bodySmall,
                color = if (trouble) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Hold for 1.5 s, like the web button, so a pocket tap never sends one. The fill shows how long is left.
@Composable
private fun SosHold(small: Boolean = false) {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    val fill = Color.White.copy(alpha = 0.34f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(CircleShape)
            .background(Look.sos)
            .drawBehind { drawRect(fill, size = Size(size.width * progress, size.height)) }
            .semantics(mergeDescendants = true) { contentDescription = "Przytrzymaj, aby wysłać SOS" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        val steps = 30
                        for (i in 1..steps) {
                            delay(50)
                            progress = i / steps.toFloat()
                        }
                        Engine.command("sos.fire")
                    }
                    tryAwaitRelease()
                    job.cancel()
                    progress = 0f
                })
            }
            .heightIn(min = 56.dp)
            .padding(horizontal = if (small) 14.dp else 20.dp),
    ) {
        Text("SOS", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text("przytrzymaj", color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
