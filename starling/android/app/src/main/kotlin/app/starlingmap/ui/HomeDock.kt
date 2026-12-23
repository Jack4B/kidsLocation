package app.starlingmap.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
                Surface(
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    // Named: Material cannot match a translucent colour and falls back to black text.
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { c ->
                            // CSS pixels are dp in the WebView, so the page can keep the map's attribution clear.
                            val dp = with(density) { c.size.height.toDp().value }.toInt()
                            if (dp == sentDp) return@onGloballyPositioned
                            sentDp = dp
                            PageHost.eval("document.documentElement.style.setProperty('--native-dock','${dp}px')")
                        },
                ) {
                    DockBody(snap)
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
    Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
        val person = people.firstOrNull { it.id == picked }
        if (person != null) PersonPanel(person, now, snap?.optString("ask") == "ready") else ListPanel(snap, people, now)
    }
}

@Composable
private fun ListPanel(snap: JSONObject?, people: List<Person>, now: Long) {
    Handle()
    if (people.isEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label("Nikogo tu jeszcze nie ma", "Zaproś rodzinę kodem albo linkiem", Modifier.weight(1f))
            Button(onClick = { openTab("circle") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Zaproś") }
        }
    }
    // Three rows in sight, a bigger family scrolls inside the panel.
    Column(Modifier.heightIn(max = 216.dp).verticalScroll(rememberScrollState())) {
        for (p in people) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { Engine.command("member.focus", JSONObject().put("id", p.id)) }
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(p, 44.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    WhereLine(p, now)
                }
                p.bat?.let { Battery(it) }
            }
        }
    }
    HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ShareState(snap?.optBoolean("sharing") == true, snap?.optString("note").orEmpty(), Modifier.weight(1f))
        SosHold()
    }
    BottomTabs(Tab.Map, snap?.optInt("unread", 0) ?: 0) { tab ->
        when (tab) {
            Tab.Map -> Unit
            Tab.Chat -> openTab("chat")
            Tab.Places -> openTab("places")
            // The page asks for the PIN first in child mode.
            Tab.Settings -> Engine.command("settings.open")
        }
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
            .height(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outline))
    }
}

@Composable
private fun PersonPanel(p: Person, now: Long, canAsk: Boolean) {
    val ctx = LocalContext.current
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(p, 56.dp)
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                WhereLine(p, now)
            }
            p.bat?.let { Battery(it) }
        }
        p.st?.let { Text("„$it”", style = MaterialTheme.typography.bodyLarge) }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action(Icons.Chat, "Napisz", true, Modifier.weight(1f)) { Engine.command("chat.open", JSONObject().put("id", p.id)) }
            Action(Icons.Check, if (canAsk) "Zapytaj, czy OK" else "Zapytano", canAsk, Modifier.weight(1f)) {
                Engine.command("member.ask", JSONObject().put("id", p.id))
            }
            Action(Icons.Route, "Trasa", true, Modifier.weight(1f)) {
                ctx.startActivity(Intent(ctx, HistoryActivity::class.java).putExtra(HistoryActivity.EXTRA_MEMBER, p.id))
            }
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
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
        OutlinedButton(onClick = { Engine.command("member.unfocus") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Wróć do mapy", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp)
            .fillMaxHeight()
            .padding(4.dp, 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = if (enabled) MaterialTheme.colorScheme.primary else soft)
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
        Switch(checked = sharing, onCheckedChange = null)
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
    val fill = MaterialTheme.colorScheme.onError.copy(alpha = 0.28f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.error)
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
            .heightIn(min = 52.dp)
            .padding(horizontal = 24.dp),
    ) {
        Text("SOS", color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.titleMedium)
        Text("przytrzymaj", color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelSmall)
    }
}
