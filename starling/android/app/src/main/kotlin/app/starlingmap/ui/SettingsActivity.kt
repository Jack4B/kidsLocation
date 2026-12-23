package app.starlingmap.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.starlingmap.BuildConfig
import app.starlingmap.Engine
import app.starlingmap.Danger
import app.starlingmap.LocationService
import app.starlingmap.MainActivity
import app.starlingmap.Updater
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import org.json.JSONObject

// The first native screen (R2-2): settings in six plain groups. It reads the
// engine snapshot and changes only what engine.js lets it change; anything
// that touches keys, the relay, the lock or the circle opens the web sheet at
// that group, where the existing checks (child mode PIN, confirmations) live.
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            var snap by remember { mutableStateOf(Engine.latest.toSnapshot()) }
            DisposableEffect(Unit) {
                val stop = Engine.listen { json -> runOnUiThread { snap = json.toSnapshot() } }
                onDispose { stop() }
            }
            val settings = snap?.optJSONObject("settings") ?: JSONObject()
            BliskoTheme(settings.optString("theme", "auto")) {
                SettingsScreen(
                    snap = snap,
                    settings = settings,
                    set = { key, value -> Engine.command("settings.set", JSONObject().put("key", key).put("value", value)) },
                    web = { focus ->
                        Engine.command("settings.web", JSONObject().apply { if (focus != null) put("focus", focus) })
                        finish()
                    },
                    toggleShare = { Engine.command("share.toggle") },
                    back = { finish() },
                    openHistory = { startActivity(Intent(this, HistoryActivity::class.java)) },
                    openFamily = { startActivity(Intent(this, FamilyActivity::class.java)) },
                    clearHistory = { Engine.command("history.clear") },
                )
            }
        }
    }
}

private fun String.toSnapshot(): JSONObject? =
    if (isEmpty()) null else runCatching { JSONObject(this) }.getOrNull()

private val SPEEDS = listOf(0 to "Wył.", 50 to "50", 70 to "70", 90 to "90", 120 to "120")

@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
private fun SettingsScreen(
    snap: JSONObject?,
    settings: JSONObject,
    set: (String, Any) -> Unit,
    web: (String?) -> Unit,
    toggleShare: () -> Unit,
    back: () -> Unit,
    openHistory: () -> Unit,
    openFamily: () -> Unit,
    clearHistory: () -> Unit,
) {
    val haze = remember { HazeState() }
    val bool = { key: String, def: Boolean -> settings.optBoolean(key, def) }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().hazeSource(haze),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 104.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Group("Udostępnianie") {
                        SwitchRow("Udostępniaj moją lokalizację", snap?.optBoolean("sharing") == true, null) { toggleShare() }
                        Divider()
                        ChoiceRow(
                            "Dokładność",
                            listOf("precise" to "Dokładna", "coarse" to "Okolica"),
                            settings.optString("precision", "precise"),
                        ) { set("precision", it) }
                        Divider()
                        SwitchRow("Oszczędzaj baterię w bezruchu", bool("stillSave", true), "Gdy telefon leży, wysyła rzadziej") { set("stillSave", it) }
                        Divider()
                        SwitchRow("Pokazuj, co robię", bool("showActivity", false), "Idę, jadę rowerem, jadę autem") { set("showActivity", it) }
                    }
                }
                item {
                    Group("Powiadomienia i alerty") {
                        SwitchRow("Miejsca", bool("placeAlerts", true), "Gdy ktoś wychodzi lub dociera do miejsca") { set("placeAlerts", it) }
                        Divider()
                        SwitchRow("Słaba bateria", bool("batAlerts", true), null) { set("batAlerts", it) }
                        Divider()
                        ChoiceRow(
                            "Szybka jazda (km/h)",
                            SPEEDS.map { it.first.toString() to it.second },
                            settings.optInt("speedAlertKmh", 0).toString(),
                        ) { set("speedAlertKmh", it.toInt()) }
                        Divider()
                        SwitchRow("Cisza nocna 22:00 do 7:00", bool("quietHours", false), "SOS zawsze dzwoni") { set("quietHours", it) }
                        Divider()
                        SwitchRow("Szczegóły w powiadomieniu", bool("detailAlerts", true), "Kto, gdzie i kiedy") { set("detailAlerts", it) }
                        Divider()
                        SwitchRow("Szczegóły na zablokowanym ekranie", bool("detailOnLock", true), null) { set("detailOnLock", it) }
                        Divider()
                        SwitchRow("Treść wiadomości czatu", bool("chatPreview", true), null) { set("chatPreview", it) }
                    }
                }
                item {
                    Group("Wypadek i upadek") { DangerRows() }
                }
                item {
                    Group("Historia podróży") {
                        LinkRow("Pokaż historię", "Dni, postoje i trasy osób z kręgu") { openHistory() }
                        Divider()
                        ChoiceRow(
                            "Pamiętaj na tym telefonie",
                            listOf("1" to "1 dzień", "7" to "7 dni", "30" to "30 dni"),
                            settings.optInt("historyDays", 30).toString(),
                        ) { set("historyDays", it.toInt()) }
                        Divider()
                        ClearHistoryRow { clearHistory() }
                    }
                }
                item {
                    Group("Rodzina") {
                        LinkRow("Lista rodziny", "Kto gdzie jest, bateria, czat i historia") { openFamily() }
                        Divider()
                        LinkRow("Osoby i klucze", "Kto jest w kręgu, numery bezpieczeństwa") { web("keys") }
                        Divider()
                        LinkRow("Krąg i zaproszenia", null) { web("circle") }
                    }
                }
                item {
                    Group("Bezpieczeństwo") {
                        LinkRow("Blokada aplikacji i odcisk palca", null) { web("lock") }
                    }
                }
                item {
                    Group("Wygląd") {
                        NewHomeRow()
                        Divider()
                        ChoiceRow(
                            "Motyw",
                            listOf("auto" to "Jak telefon", "light" to "Jasny", "dark" to "Ciemny"),
                            settings.optString("theme", "auto"),
                        ) { set("theme", it) }
                        Divider()
                        SwitchRow("Ślad na mapie", bool("trail", true), null) { set("trail", it) }
                    }
                }
                item {
                    Group("O aplikacji") {
                        InfoRow("Wersja", BuildConfig.VERSION_NAME)
                        Divider()
                        UpdateRow()
                        Divider()
                        LinkRow("Zaawansowane", "Relay, raport, eksport, wyczyszczenie danych") { web("advanced") }
                        Divider()
                        Text(
                            "Blisko bazuje na otwartym projekcie Starling (munzzyy/starling). Licencja GPL-3.0-or-later.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
            // Glass top bar: the list scrolls under it, blurred (Android 12+;
            // Haze falls back to a translucent scrim on older phones).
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
                Text("Ustawienia", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth(),
        ) { Column { content() } }
    }
}

@Composable
private fun Divider() = HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

@Composable
private fun Label(title: String, note: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// R2-5b: a native setting; the page reads it through the bridge.
@Composable
private fun NewHomeRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(MainActivity.PREFS, android.content.Context.MODE_PRIVATE) }
    var on by remember { mutableStateOf(prefs.getBoolean(HomeDock.PREF, false)) }
    SwitchRow("Nowy ekran główny (próbny)", on, "Szklany panel zamiast arkusza pod mapą") {
        on = it
        prefs.edit().putBoolean(HomeDock.PREF, it).apply()
        if (!it) HomeDock.shown = false
    }
}

// R2-6: on this phone, only while it shares its location. Native settings, the page never sees them.
@Composable
private fun DangerRows() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(MainActivity.PREFS, android.content.Context.MODE_PRIVATE) }
    var crash by remember { mutableStateOf(prefs.getBoolean(Danger.PREFS_CRASH, true)) }
    var fall by remember { mutableStateOf(prefs.getBoolean(Danger.PREFS_FALL, false)) }
    fun save(key: String, on: Boolean) {
        prefs.edit().putBoolean(key, on).apply()
        Danger.configure(ctx)
        if (LocationService.running) Danger.armSensor(ctx.applicationContext)
    }
    SwitchRow("Wykrywaj wypadek w aucie", crash, "Mocne uderzenie w czasie jazdy i nagłe zatrzymanie") {
        crash = it
        save(Danger.PREFS_CRASH, it)
    }
    Divider()
    SwitchRow("Wykrywaj upadek", fall, "Spadek, uderzenie i bezruch. Zużywa więcej baterii") {
        fall = it
        save(Danger.PREFS_FALL, it)
    }
    InfoRow("Najpierw pytamy", "Telefon pyta przez 30 s, czy wszystko w porządku. Bez odpowiedzi wysyła SOS z dopiskiem")
}

@Composable
private fun SwitchRow(title: String, value: Boolean, note: String?, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Switch) { onChange(!value) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(title, note, Modifier.weight(1f))
        Spacer(Modifier.padding(4.dp))
        Switch(checked = value, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(title: String, note: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(title, note, Modifier.weight(1f))
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChoiceRow(title: String, choices: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()),
        ) {
            for ((id, label) in choices) {
                FilterChip(
                    selected = id == value,
                    onClick = { onPick(id) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object Current : UpdateUi
    data class Offer(val offer: Updater.Offer) : UpdateUi
    data class Downloading(val progress: Float) : UpdateUi
    data object NeedsPermission : UpdateUi
    data class Failed(val why: String) : UpdateUi
}

// "Sprawdź aktualizację": check, download, verify, then the system installer.
@Composable
private fun UpdateRow() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }

    fun installNow(offer: Updater.Offer) {
        if (!Updater.canInstall(ctx)) {
            ui = UpdateUi.NeedsPermission
            return
        }
        ui = UpdateUi.Downloading(0f)
        scope.launch {
            ui = runCatching {
                val file = withContext(Dispatchers.IO) {
                    Updater.download(ctx, offer) { p -> scope.launch { ui = UpdateUi.Downloading(p) } }
                }
                withContext(Dispatchers.IO) { Updater.install(ctx, file) }
                UpdateUi.Idle
            }.getOrElse { UpdateUi.Failed(it.message ?: "Nie udało się") }
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        val (title, note) = when (val u = ui) {
            UpdateUi.Idle -> "Aktualizacja" to "Sprawdza GitHub, nic nie wysyła o rodzinie"
            UpdateUi.Checking -> "Sprawdzam..." to null
            UpdateUi.Current -> "Masz najnowszą wersję" to null
            is UpdateUi.Offer -> "Jest wersja ${u.offer.versionName}" to "Android zapyta o zgodę na instalację"
            is UpdateUi.Downloading -> "Pobieram..." to null
            UpdateUi.NeedsPermission -> "Potrzebna zgoda" to "Pozwól Blisko instalować aplikacje, potem wróć tutaj"
            is UpdateUi.Failed -> "Nie udało się" to u.why
        }
        Label(title, note, Modifier.fillMaxWidth())
        val u = ui
        if (u is UpdateUi.Downloading) {
            LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            when (u) {
                is UpdateUi.Offer -> Button(onClick = { installNow(u.offer) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Pobierz i zainstaluj")
                }
                UpdateUi.NeedsPermission -> Button(
                    onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)),
                        )
                        ui = UpdateUi.Idle
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Otwórz ustawienia") }
                UpdateUi.Checking, is UpdateUi.Downloading -> Unit
                else -> Button(
                    onClick = {
                        ui = UpdateUi.Checking
                        scope.launch {
                            ui = when (val r = withContext(Dispatchers.IO) { Updater.check(ctx) }) {
                                Updater.Result.Current -> UpdateUi.Current
                                is Updater.Result.Available -> UpdateUi.Offer(r.offer)
                                is Updater.Result.Failed -> UpdateUi.Failed(r.why)
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Sprawdź aktualizację") }
            }
        }
    }
}

// Two taps: the first asks, the second deletes. Nothing to undo afterwards.
@Composable
private fun ClearHistoryRow(onClear: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    LinkRow(
        when {
            done -> "Historia usunięta"
            armed -> "Dotknij jeszcze raz, żeby usunąć"
            else -> "Wyczyść historię"
        },
        if (armed) "Usuwa historię z tego telefonu, bez cofania" else null,
    ) {
        if (done) return@LinkRow
        if (armed) {
            onClear()
            done = true
            armed = false
        } else {
            armed = true
        }
    }
}
