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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.starlingmap.Engine
import app.starlingmap.MainActivity
import app.starlingmap.PageHost
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

// R2-5b: the new home screen. The Leaflet map stays in the WebView under it;
// this glass dock replaces the web sheet and tab bar while the page says the
// map is plain (no alert, no SOS, no dialog). Behind a setting while it is new.
object HomeDock {
    const val PREF = "new_home"

    // Set by the page through the bridge, read by the dock.
    var shown by mutableStateOf(false)

    fun wanted(ctx: Context): Boolean =
        ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getBoolean(PREF, false)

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
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    shadowElevation = 8.dp,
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
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val people = people(snap)
    val unread = snap?.optInt("unread", 0) ?: 0
    val sharing = snap?.optBoolean("sharing") == true
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    snap?.optString("circleName").orEmpty().ifEmpty { "Rodzina" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (sharing) "Udostępniasz lokalizację" else "Nie udostępniasz lokalizacji",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { Engine.command("share.toggle") },
                )
            }
            SosHold()
        }
        if (people.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (p in people) Avatar(p) { Engine.command("member.focus", JSONObject().put("id", p.id)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DockButton("Rodzina", Modifier.weight(1f)) { ctx.startActivity(Intent(ctx, FamilyActivity::class.java)) }
            DockButton(if (unread > 0) "Czat ($unread)" else "Czat", Modifier.weight(1f)) {
                Engine.command("tab.open", JSONObject().put("tab", "chat"))
            }
            DockButton("Miejsca", Modifier.weight(1f)) { Engine.command("tab.open", JSONObject().put("tab", "places")) }
            DockButton("Więcej", Modifier.weight(1f)) { Engine.command("home.more") }
        }
    }
}

@Composable
private fun DockButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
    }
}

@Composable
private fun Avatar(p: Person, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 56.dp).clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(Color.hsv(p.hue.mod(360).toFloat(), 0.45f, 0.85f)),
            contentAlignment = Alignment.Center,
        ) { Text(p.emoji.ifEmpty { p.name.take(1) }, fontSize = 20.sp) }
        Text(p.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            p.place ?: statusLabel(p.status),
            style = MaterialTheme.typography.labelSmall,
            color = if (p.status == "sos") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

// Hold for 1.5 s, like the web button, so a pocket tap never sends one.
@Composable
private fun SosHold() {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var job by remember { mutableStateOf<Job?>(null) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.55f + 0.45f * progress))
            .semantics { contentDescription = "Przytrzymaj, aby wysłać SOS" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    job = scope.launch {
                        val steps = 30
                        for (i in 1..steps) {
                            delay(50)
                            progress = i / steps.toFloat()
                        }
                        Engine.command("sos.fire")
                    }
                    tryAwaitRelease()
                    job?.cancel()
                    progress = 0f
                })
            }
            .padding(horizontal = 20.dp),
    ) {
        Text("Przytrzymaj SOS", color = MaterialTheme.colorScheme.onError, fontWeight = FontWeight.SemiBold)
    }
}
