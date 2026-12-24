package app.starlingmap.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.starlingmap.BuildConfig
import app.starlingmap.Danger
import app.starlingmap.Engine
import app.starlingmap.FamilyWidget
import app.starlingmap.LocationService
import app.starlingmap.MainActivity
import app.starlingmap.Protection
import app.starlingmap.Screens
import app.starlingmap.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// Settings as in the owner's mockup (2026-12-23): a short menu, and one screen
// per category. It reads the engine snapshot and changes only what engine.js
// lets it change; anything that touches keys, the relay, the lock or the circle
// opens the web page at that place, where the existing checks live.
class SettingsActivity : ComponentActivity() {

    companion object {
        // The page whose row opened a web page, to come back to (StarlingBridge).
        @Volatile
        internal var back: String? = null

        internal fun openProtection(a: Activity) {
            back = Page.Protection.name
            a.startActivity(Intent(a, SettingsActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Screens.apply(this)
        setContent {
            var snap by remember { mutableStateOf(Engine.latest.toSnapshot()) }
            DisposableEffect(Unit) {
                val stop = Engine.listen { json -> runOnUiThread { snap = json.toSnapshot() } }
                onDispose { stop() }
            }
            val theme = snap?.optJSONObject("settings")?.optString("theme", "auto") ?: "auto"
            BliskoTheme(theme, bars = true) { SettingsScreen(snap, ::finish) }
        }
    }
}

private fun String.toSnapshot(): JSONObject? =
    if (isEmpty()) null else runCatching { JSONObject(this) }.getOrNull()

private enum class Page(val title: String) {
    Menu("Ustawienia"),
    Profile("Mój profil"),
    Sharing("Udostępnianie"),
    Protection("Ochrona przed zamknięciem"),
    Alerts("Powiadomienia"),
    Safety("Bezpieczeństwo"),
    Family("Rodzina"),
    History("Historia podróży"),
    Look("Wygląd"),
    App("Aplikacja"),
    Advanced("Zaawansowane"),
}

private class Ctl(private val settings: JSONObject, private val here: Page, val leave: () -> Unit) {
    fun bool(key: String, def: Boolean) = settings.optBoolean(key, def)
    fun text(key: String, def: String): String = settings.optString(key, def)
    fun int(key: String, def: Int) = settings.optInt(key, def)
    fun set(key: String, value: Any) = Engine.command("settings.set", JSONObject().put("key", key).put("value", value))

    // Back on the map, where the page shows what was asked for.
    fun page(name: String, args: JSONObject = JSONObject()) {
        Engine.command(name, args)
        leave()
    }

    // One group of the web settings; closing it comes back to this page.
    fun web(focus: String) {
        SettingsActivity.back = here.name
        page("settings.web", JSONObject().put("focus", focus))
    }
    fun tab(tab: String) = page("tab.open", JSONObject().put("tab", tab))
}

@Composable
private fun SettingsScreen(snap: JSONObject?, leave: () -> Unit) {
    var page by rememberSaveable {
        val from = SettingsActivity.back
        SettingsActivity.back = null
        mutableStateOf(Page.entries.firstOrNull { it.name == from } ?: Page.Menu)
    }
    val up = { page = if (page == Page.Advanced) Page.App else Page.Menu }
    val c = Ctl(snap?.optJSONObject("settings") ?: JSONObject(), page, leave)
    BackHandler(enabled = page != Page.Menu) { up() }
    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.glow()) {
            Box {
                // A fresh scroll for every page: a category never opens half way down.
                key(page) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .windowInsetsPadding(if (page == Page.Menu) WindowInsets.statusBars else WindowInsets.systemBars)
                            .padding(horizontal = 16.dp),
                    ) {
                        if (page == Page.Menu) Spacer(Modifier.height(16.dp))
                        ScreenTitle(page.title, if (page == Page.Menu) null else up)
                        when (page) {
                            Page.Menu -> MenuPage(snap, c) { page = it }
                            Page.Profile -> ProfilePage(snap, up)
                            Page.Sharing -> SharingPage(snap, c)
                            Page.Protection -> ProtectionPage()
                            Page.Alerts -> AlertsPage(c)
                            Page.Safety -> SafetyPage(c)
                            Page.Family -> FamilyPage(snap, c)
                            Page.History -> HistoryPage(c)
                            Page.Look -> LookPage(c)
                            Page.App -> AppPage { page = it }
                            Page.Advanced -> AdvancedPage(c)
                        }
                        // The last card clears the floating bar.
                        if (page == Page.Menu) Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(92.dp))
                    }
                }
            }
            if (page == Page.Menu) {
                Box(Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(10.dp)) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 10.dp) {
                        BottomTabs(Tab.Settings, snap?.optInt("unread", 0) ?: 0, Modifier.padding(6.dp)) { tab ->
                            when (tab) {
                                Tab.Map -> leave()
                                Tab.Chat -> c.tab("chat")
                                Tab.Places -> c.tab("places")
                                Tab.Settings -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuPage(snap: JSONObject?, c: Ctl, open: (Page) -> Unit) {
    val sharing = if (snap?.optBoolean("sharing") == true) "Włączone" else "Wyłączone"
    val how = if (c.text("precision", "precise") == "coarse") "tylko okolica" else "dokładna pozycja"
    val days = c.int("historyDays", 30)
    val theme = when (c.text("theme", "auto")) {
        "light" -> "Jasny motyw"
        "dark" -> "Ciemny motyw"
        else -> "Motyw jak w telefonie"
    }
    snap?.optJSONObject("profile")?.let { me ->
        Group {
            LinkRow(
                me.optString("name").ifEmpty { "Mój profil" },
                me.optString("st").ifEmpty { "Imię, emoji i status" },
                lead = { Face(me.optString("emoji"), me.optString("name"), me.optInt("hue", 160), 54.dp) },
            ) { open(Page.Profile) }
        }
    }
    Group {
        LinkRow("Udostępnianie", "$sharing, $how", Icons.Share, Look.green) { open(Page.Sharing) }
        Divider()
        LinkRow("Ochrona przed zamknięciem", protectionLeft(), Icons.Lock, Look.blue) { open(Page.Protection) }
        Divider()
        LinkRow("Powiadomienia", "Miejsca, bateria, szybka jazda", Icons.Bell, Look.orange) { open(Page.Alerts) }
        Divider()
        LinkRow("Bezpieczeństwo", "Wypadek, blokada, zrzuty ekranu", Icons.Shield, Look.red) { open(Page.Safety) }
    }
    Group {
        LinkRow("Rodzina", "Osoby, stan telefonów, zaproszenia", Icons.People, Look.pink) { open(Page.Family) }
        Divider()
        LinkRow("Historia podróży", if (days == 1) "1 dzień na tym telefonie" else "$days dni na tym telefonie", Icons.Route, Look.violet) { open(Page.History) }
    }
    Group {
        LinkRow("Wygląd", "$theme, mapa", Icons.Sun, Look.blue) { open(Page.Look) }
        Divider()
        LinkRow("Aplikacja", "Wersja, aktualizacja, zaawansowane", Icons.Phone, Look.slate) { open(Page.App) }
    }
}

// Counted again after every visit to the system settings.
@Composable
private fun protectionLeft(): String {
    val ctx = LocalContext.current
    var left by remember { mutableStateOf(0) }
    OnResume { left = Protection.steps(ctx).count { it.ok != true } }
    return if (left == 0) "Wszystko ustawione" else "Do ustawienia: $left"
}

@Composable
private fun SharingPage(snap: JSONObject?, c: Ctl) {
    Group {
        // Turning it off is confirmed on the map, so this goes back there.
        SwitchRow("Udostępniaj moją lokalizację", snap?.optBoolean("sharing") == true, "Rodzina widzi, gdzie jesteś") { c.page("share.toggle") }
    }
    Group("Co widzi rodzina") {
        ChoiceRow("Dokładność", listOf("precise" to "Dokładna", "coarse" to "Okolica"), c.text("precision", "precise")) { c.set("precision", it) }
        Divider()
        SwitchRow("Pokazuj, co robię", c.bool("showActivity", false), "Idę, jadę rowerem, jadę autem") { c.set("showActivity", it) }
    }
    Group("Jak często") {
        ChoiceRow("Wysyłaj pozycję", listOf("15" to "Na żywo", "60" to "Co minutę", "300" to "Co 5 minut"), c.int("cadence", 15).toString()) {
            c.set("cadence", it.toInt())
        }
        Divider()
        SwitchRow("Równe odstępy", c.bool("steady", false), "Nie wysyła szybciej, gdy się ruszasz") { c.set("steady", it) }
    }
    Note("„Na żywo” wysyła od razu, gdy się ruszasz. Wolniej to dłuższa bateria, ale rodzina widzi Cię z opóźnieniem i mniej dokładnie. SOS zawsze idzie co 15 sekund.")
    Group("Działanie") {
        SwitchRow("Oszczędzaj baterię w bezruchu", c.bool("stillSave", true), "Gdy telefon leży, wysyła rzadziej") { c.set("stillSave", it) }
        Divider()
        LinkRow("Praca w tle", "Po zamknięciu aplikacji i po restarcie telefonu") { c.web("share") }
    }
}

private val SPEEDS = listOf(0 to "Wył.", 50 to "50", 70 to "70", 90 to "90", 120 to "120")

@Composable
private fun AlertsPage(c: Ctl) {
    Group("Powiadamiaj mnie") {
        SwitchRow("Miejsca", c.bool("placeAlerts", true), "Ktoś dotarł albo wyszedł") { c.set("placeAlerts", it) }
        Divider()
        SwitchRow("Słaba bateria", c.bool("batAlerts", true)) { c.set("batAlerts", it) }
        Divider()
        ChoiceRow("Szybka jazda, km/h", SPEEDS.map { it.first.toString() to it.second }, c.int("speedAlertKmh", 0).toString()) {
            c.set("speedAlertKmh", it.toInt())
        }
    }
    Group("Co widać w powiadomieniu") {
        SwitchRow("Pokazuj, kto i gdzie", c.bool("detailAlerts", true)) { c.set("detailAlerts", it) }
        Divider()
        SwitchRow("Także na zablokowanym ekranie", c.bool("detailOnLock", true)) { c.set("detailOnLock", it) }
        Divider()
        SwitchRow("Treść wiadomości czatu", c.bool("chatPreview", true)) { c.set("chatPreview", it) }
    }
    Group {
        SwitchRow("Cisza nocna, 22:00 do 7:00", c.bool("quietHours", false), "SOS dzwoni zawsze") { c.set("quietHours", it) }
    }
}

@Composable
private fun SafetyPage(c: Ctl) {
    val ctx = LocalContext.current
    Group("Wypadek i upadek") { DangerRows() }
    Note("Telefon najpierw pyta przez 30 s, czy wszystko w porządku. Bez odpowiedzi wysyła SOS do rodziny. Działa, gdy udostępniasz lokalizację.")
    Group("Prywatność na tym telefonie") {
        LinkRow("Blokada aplikacji", "Kod i odcisk palca") { c.web("lock") }
        Divider()
        NativeSwitch(Screens.PREF, false, "Zezwalaj na zrzuty ekranu", "Mapa będzie też widoczna na liście ostatnich aplikacji") {
            (ctx as? ComponentActivity)?.let(Screens::apply)
        }
    }
}

// A setting of this phone alone, kept by the wrapper; the page never sees it.
@Composable
internal fun NativeSwitch(key: String, def: Boolean, title: String, note: String?, changed: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE) }
    var on by remember { mutableStateOf(prefs.getBoolean(key, def)) }
    SwitchRow(title, on, note) {
        on = it
        prefs.edit().putBoolean(key, it).apply()
        changed()
    }
}

// R2-6: on this phone, only while it shares its location.
@Composable
private fun DangerRows() {
    val ctx = LocalContext.current
    val changed = {
        Danger.configure(ctx)
        if (LocationService.running) Danger.armSensor(ctx.applicationContext)
    }
    NativeSwitch(Danger.PREFS_CRASH, true, "Wykrywaj wypadek w aucie", "Mocne uderzenie i nagłe zatrzymanie", changed)
    Divider()
    NativeSwitch(Danger.PREFS_FALL, false, "Wykrywaj upadek", "Zużywa więcej baterii", changed)
}

@Composable
private fun FamilyPage(snap: JSONObject?, c: Ctl) {
    val ctx = LocalContext.current
    val people = people(snap)
    if (people.isNotEmpty()) {
        Group("Osoby") {
            people.forEachIndexed { i, p ->
                if (i > 0) Divider()
                LinkRow(p.name, if (p.verified) "Numer sprawdzony" else "Sprawdź numer bezpieczeństwa", lead = { Avatar(p, 46.dp) }) { c.web("keys") }
            }
        }
    }
    if (people.isNotEmpty()) {
        Group("Telefony rodziny") {
            people.forEachIndexed { i, p ->
                if (i > 0) Divider()
                val state = when {
                    p.phone?.lost == "on" || p.phone?.lost == "sent" -> "Oznaczony jako zgubiony"
                    else -> trouble(p)?.title ?: if (p.phone?.can == true) "Wszystko działa" else "Brak informacji"
                }
                LinkRow(p.name, state, lead = { Avatar(p, 46.dp) }) {
                    ctx.startActivity(Intent(ctx, PhoneActivity::class.java).putExtra(PhoneActivity.EXTRA_MEMBER, p.id))
                }
            }
        }
    }
    Group("Krąg") {
        LinkRow("Zaproś osobę", "Kod QR albo link") { c.tab("circle") }
        Divider()
        LinkRow("Nazwa i zarządzanie kręgiem", snap?.optString("circleName")?.ifEmpty { null }) { c.tab("circle") }
        Divider()
        LinkRow("Klucze i numery bezpieczeństwa") { c.web("keys") }
    }
}

@Composable
private fun HistoryPage(c: Ctl) {
    val ctx = LocalContext.current
    Group {
        LinkRow("Pokaż historię", "Dni, postoje i trasy") { ctx.startActivity(Intent(ctx, HistoryActivity::class.java)) }
    }
    Group {
        ChoiceRow("Pamiętaj przez", listOf("1" to "1 dzień", "7" to "7 dni", "30" to "30 dni"), c.int("historyDays", 30).toString()) {
            c.set("historyDays", it.toInt())
        }
    }
    Note("Historia jest tylko na tym telefonie i nigdzie jej nie wysyłamy.")
    Group { ClearHistoryRow { Engine.command("history.clear") } }
}

@Composable
private fun LookPage(c: Ctl) {
    Group {
        ChoiceRow("Motyw", listOf("auto" to "Jak telefon", "light" to "Jasny", "dark" to "Ciemny"), c.text("theme", "auto")) { c.set("theme", it) }
    }
    Group("Mapa") {
        LinkRow("Styl mapy", "Zwykła, ciemna albo jak motyw") { c.page("map.style") }
        Divider()
        SwitchRow("Ślad ruchu na mapie", c.bool("trail", true)) { c.set("trail", it) }
    }
    val ctx = LocalContext.current
    val mgr = AppWidgetManager.getInstance(ctx)
    if (mgr?.isRequestPinAppWidgetSupported == true) {
        Group("Ekran telefonu") {
            LinkRow("Dodaj widżet z rodziną", "Kto gdzie jest, bez otwierania aplikacji") {
                runCatching { mgr.requestPinAppWidget(ComponentName(ctx, FamilyWidget::class.java), null, null) }
            }
        }
        Note("Widżet pokazuje imiona i miejsca każdemu, kto widzi ekran telefonu.")
    }
}

@Composable
private fun AppPage(open: (Page) -> Unit) {
    Group { UpdateRow() }
    Group { LinkRow("Zaawansowane", "Praca w tle, klucze, serwer, Twoje dane") { open(Page.Advanced) } }
    Note("Blisko bazuje na otwartym projekcie Starling (munzzyy/starling). Licencja GPL-3.0-or-later.")
}

@Composable
private fun AdvancedPage(c: Ctl) {
    Group("Gdy coś nie działa") {
        LinkRow("Praca w tle i raport", "Udostępnianie po zamknięciu aplikacji, bateria") { c.web("share") }
    }
    Group("Szyfrowanie i serwer") {
        LinkRow("Klucze i historia wiadomości", "Numery bezpieczeństwa, nowe klucze") { c.web("keys") }
        Divider()
        LinkRow("Serwer rodziny", "Adres, przez który idą zaszyfrowane dane") { c.web("advanced") }
    }
    Group("Dane na tym telefonie") {
        LinkRow("Co Blisko o Tobie wie", "Jeden czytelny plik") { c.web("data") }
        Divider()
        LinkRow("Opuść krąg albo wyczyść telefon", "Tego nie da się cofnąć") { c.web("danger") }
    }
    Group { LinkRow("O Blisko", "Wersja, licencja, kod źródłowy") { c.web("about") } }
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
            UpdateUi.Idle -> "Wersja ${BuildConfig.VERSION_NAME}" to "Sprawdza GitHub, nic nie wysyła o rodzinie"
            UpdateUi.Checking -> "Sprawdzam..." to null
            UpdateUi.Current -> "Wersja ${BuildConfig.VERSION_NAME}" to "Masz najnowszą"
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
                is UpdateUi.Offer -> MainButton("Pobierz i zainstaluj", Modifier.fillMaxWidth()) { installNow(u.offer) }
                UpdateUi.NeedsPermission -> MainButton(
                    "Otwórz ustawienia",
                    Modifier.fillMaxWidth(),
                    onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)),
                        )
                        ui = UpdateUi.Idle
                    },
                )
                UpdateUi.Checking, is UpdateUi.Downloading -> Unit
                else -> MainButton(
                    "Sprawdź aktualizację",
                    Modifier.fillMaxWidth(),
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
                )
            }
        }
    }
}

// Two taps: the first asks, the second deletes. Nothing to undo afterwards.
@Composable
private fun ClearHistoryRow(onClear: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    Text(
        when {
            done -> "Historia usunięta"
            armed -> "Dotknij jeszcze raz, żeby usunąć bez cofania"
            else -> "Wyczyść historię"
        },
        style = MaterialTheme.typography.labelLarge,
        color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !done, role = Role.Button) {
                if (armed) {
                    onClear()
                    done = true
                }
                armed = !armed
            }
            .padding(horizontal = 16.dp, vertical = 20.dp),
    )
}
