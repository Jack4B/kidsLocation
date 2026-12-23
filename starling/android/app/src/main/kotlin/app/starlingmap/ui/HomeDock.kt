package app.starlingmap.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import app.starlingmap.PageHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// R2-5b: the home screen as in the mockup the owner picked on 2026-12-23. The
// Leaflet map stays in the WebView under it; this panel replaces the web sheet,
// tab bar and person card while the page says the map is plain (no alert, no
// SOS, no dialog).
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
    var sentDp by remember { mutableStateOf(-1) }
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
                        .onGloballyPositioned { c ->
                            // CSS pixels are dp in the WebView, so the page can keep the map's attribution clear.
                            val dp = with(density) { c.size.height.toDp().value }.toInt()
                            if (dp == sentDp) return@onGloballyPositioned
                            sentDp = dp
                            PageHost.eval("document.documentElement.style.setProperty('--native-dock','${dp}px')")
                        }
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(34.dp),
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shadowElevation = 12.dp,
                    ) { DockBody(snap) }
                }
            }
        }
    }
}

@Composable
private fun DockBody(snap: JSONObject?) {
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
        if (person != null) PersonPanel(person, now, snap?.optString("ask") == "ready") else ListPanel(snap, people, now)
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
    Handle()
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
            Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp)) {
                Text(headline(people), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val last = people.maxOf { it.ts }
                Text(
                    "${count(people.size)}, " + if (last <= 0) "brak sygnału" else if (now - last < 120_000) "dane sprzed chwili" else "ostatni sygnał ${ago(now, last)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

private fun openTab(tab: String) = Engine.command("tab.open", JSONObject().put("tab", tab))

// Tap or swipe up: the web sheet with the timer, the check-in and the rest.
@Composable
private fun Handle() {
    Box(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Więcej", role = Role.Button) { Engine.command("home.more") }
            .pointerInput(Unit) {
                var moved = 0f
                detectVerticalDragGestures(
                    onDragStart = { moved = 0f },
                    onDragEnd = { if (moved < -20.dp.toPx()) Engine.command("home.more") },
                ) { _, dy -> moved += dy }
            }
            .semantics { contentDescription = "Więcej: minutnik i dawanie znać" }
            .height(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

@Composable
private fun PersonPanel(p: Person, now: Long, canAsk: Boolean) {
    val ctx = LocalContext.current
    Column(
        Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(p, 68.dp)
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WhereLine(p, now)
            }
            p.bat?.let { Battery(it) }
        }
        p.st?.let { Text("„$it”", style = MaterialTheme.typography.bodyLarge) }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action(Icons.Chat, Look.blue, "Napisz", true, Modifier.weight(1f)) { Engine.command("chat.open", JSONObject().put("id", p.id)) }
            Action(Icons.Check, Look.green, if (canAsk) "Zapytaj, czy OK" else "Zapytano", canAsk, Modifier.weight(1f)) {
                Engine.command("member.ask", JSONObject().put("id", p.id))
            }
            Action(Icons.Route, Look.violet, "Trasa", true, Modifier.weight(1f)) {
                ctx.startActivity(Intent(ctx, HistoryActivity::class.java).putExtra(HistoryActivity.EXTRA_MEMBER, p.id))
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column {
                p.acc?.let {
                    Row(Modifier.fillMaxWidth().padding(16.dp, 13.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Dokładność", style = MaterialTheme.typography.bodyLarge)
                        Text("około ${it.toInt().coerceAtLeast(1)} m", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Divider()
                }
                LinkRow("Więcej o tej osobie") { Engine.command("home.more") }
            }
        }
        MainButton("Wróć do mapy", Modifier.fillMaxWidth()) { Engine.command("member.unfocus") }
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
            .heightIn(min = 88.dp)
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
private fun SosHold() {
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
            .padding(horizontal = 20.dp),
    ) {
        Text("SOS", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text("przytrzymaj", color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
