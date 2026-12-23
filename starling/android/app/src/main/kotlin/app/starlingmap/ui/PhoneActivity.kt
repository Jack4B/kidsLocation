package app.starlingmap.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.starlingmap.Engine
import app.starlingmap.MainActivity
import app.starlingmap.Screens
import org.json.JSONObject

// One person's phone (R4): why it may be quiet, how to make it ring, and the
// message for whoever finds it.
class PhoneActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MEMBER = "member"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Screens.apply(this)
        val id = intent.getStringExtra(EXTRA_MEMBER)
        setContent {
            var snap by remember { mutableStateOf(runCatching { JSONObject(Engine.latest) }.getOrNull()) }
            DisposableEffect(Unit) {
                val stop = Engine.listen { json -> runOnUiThread { snap = runCatching { JSONObject(json) }.getOrNull() } }
                onDispose { stop() }
            }
            BliskoTheme(snap?.optJSONObject("settings")?.optString("theme") ?: "auto", bars = true) {
                PhoneScreen(people(snap).firstOrNull { it.id == id }, ::finish)
            }
        }
    }
}

// What is wrong, in a few words, and what to do about it on that phone.
internal class Trouble(val title: String, val fix: String?)

private fun autostart(vendor: String) = when (vendor) {
    "xiaomi" -> "Na tym telefonie: Ustawienia, Aplikacje, Blisko. Włącz „Autostart”, a w „Oszczędzanie baterii” wybierz „Brak ograniczeń”. Na liście ostatnich aplikacji przytrzymaj Blisko i kliknij kłódkę, jeśli ją widać."
    "samsung" -> "Na tym telefonie: Ustawienia, Bateria, Limity użycia w tle. Dodaj Blisko do aplikacji, które nigdy nie są usypiane."
    "huawei" -> "Na tym telefonie: Ustawienia, Bateria, Uruchamianie aplikacji. Przy Blisko wyłącz zarządzanie automatyczne i zezwól na wszystko."
    "realme" -> "Na tym telefonie: Ustawienia, Bateria, Blisko. Zezwól na działanie w tle i automatyczne uruchamianie."
    "vivo" -> "Na tym telefonie: Ustawienia, Bateria, Zużycie w tle. Zezwól Blisko na działanie w tle."
    else -> "Na tym telefonie: Ustawienia, Aplikacje, Blisko, Bateria. Wybierz „Bez ograniczeń”."
}

internal fun trouble(p: Person): Trouble? = when (p.phone?.why) {
    "battery" -> Trouble("Telefon pewnie się rozładował", "Przy ostatnim sygnale bateria była prawie pusta.")
    "location-off" -> Trouble("Lokalizacja jest wyłączona", "Na tym telefonie włącz „Lokalizacja” w szybkich ustawieniach, po przesunięciu palcem z góry ekranu.")
    "restricted" -> Trouble("Telefon ogranicza Blisko w tle", autostart(p.phone?.vendor ?: "other"))
    "killed" -> Trouble("Telefon niedawno zamknął Blisko", autostart(p.phone?.vendor ?: "other"))
    "saver" -> Trouble("Oszczędzanie baterii wyłącza lokalizację", "Na tym telefonie wyłącz tryb oszczędzania baterii.")
    "coarse" -> Trouble("Widać tylko przybliżoną pozycję", "Na tym telefonie: Ustawienia, Aplikacje, Blisko, Uprawnienia, Lokalizacja. Włącz „Użyj dokładnej lokalizacji”.")
    "autostart" -> Trouble("Blisko nie wstanie samo po zamknięciu", autostart(p.phone?.vendor ?: "other"))
    "optimized" -> Trouble("Telefon może usypiać Blisko", autostart(p.phone?.vendor ?: "other"))
    "silent" -> Trouble("Telefon milczy", "Może nie mieć zasięgu, być wyłączony albo zamknąć Blisko. Najprościej otworzyć na nim Blisko.")
    else -> null
}

@Composable
private fun PhoneScreen(p: Person?, back: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .glow()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.ime))
                .padding(horizontal = 16.dp),
        ) {
            ScreenTitle(p?.name ?: "Telefon", back)
            if (p == null) {
                Note("Nie widać teraz tej osoby.")
                return@Column
            }
            StateCard(p)
            val phone = p.phone
            if (phone?.can != true) {
                Note("Głośne wezwanie i wiadomość dla znalazcy działają, gdy na tym telefonie jest Blisko 2.2 lub nowsze, a aplikacja działa.")
                return@Column
            }
            RingCard(p.id, phone, p.ts)
            LostCard(p.id, phone)
            if (phone.pin != null) PinCard(p.id, phone.pin)
        }
    }
}

@Composable
private fun StateCard(p: Person) {
    val t = trouble(p)
    Group("Stan telefonu") {
        Column(Modifier.fillMaxWidth().padding(16.dp, 13.dp)) {
            Text(
                t?.title ?: if (p.phone?.can == true) "Wszystko działa" else "Brak informacji o telefonie",
                style = MaterialTheme.typography.titleMedium,
                color = if (t != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            )
            t?.fix?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

private fun order(name: String, id: String, args: JSONObject = JSONObject()) = Engine.command(name, args.put("id", id))

@Composable
private fun RingCard(id: String, phone: PhoneInfo, ts: Long) {
    Group("Głośne wezwanie") {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                when (phone.ring) {
                    "on" -> "Telefon teraz dzwoni."
                    "sending" -> "Wysyłam. Sprawdź internet w swoim telefonie, jeśli to trwa."
                    "sent" -> "Wysłane. Zwykle dzwoni w ciągu 2 minut. Ostatni sygnał z tego telefonu: ${ago(System.currentTimeMillis(), ts)}."
                    "missed" -> "Telefon nie odebrał wezwania przez 30 minut. Pewnie jest wyłączony, bez internetu albo zamknął Blisko."
                    else -> "Zadzwoni na cały głos przez 3 minuty, nawet gdy jest wyciszony."
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            when (phone.ring) {
                null -> MainButton("Zadzwoń głośno", Modifier.fillMaxWidth()) { order("phone.ring", id) }
                "missed" -> MainButton("Zadzwoń jeszcze raz", Modifier.fillMaxWidth()) { order("phone.ring", id) }
                "on" -> MainButton("Przestań dzwonić", Modifier.fillMaxWidth()) { order("phone.quiet", id) }
                else -> MainButton("Anuluj wezwanie", Modifier.fillMaxWidth()) { order("phone.quiet", id) }
            }
        }
    }
}

// For a parent who forgot the PIN of a phone in child mode. That phone stays guarded all along.
@Composable
private fun PinCard(id: String, state: String) {
    var pin by remember { mutableStateOf("") }
    var bad by remember { mutableStateOf(false) }
    var asked by rememberSaveable { mutableStateOf(false) }
    Group("PIN rodzica") {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                when {
                    state == "sending" -> "Wysyłam. Sprawdź internet w swoim telefonie, jeśli to trwa."
                    state == "sent" -> "Wysłane. Zwykle działa w ciągu 2 minut."
                    asked -> "Gotowe. Na tamtym telefonie działa już nowy PIN."
                    else -> "Nie pamiętasz PIN-u trybu dziecka? Ustaw nowy, stary przestanie działać."
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            if (state == "ready") {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter(Char::isDigit).take(8)
                        bad = false
                    },
                    label = { Text("Nowy PIN") },
                    isError = bad,
                    supportingText = { Text("Od 4 do 8 cyfr") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                )
                MainButton("Ustaw nowy PIN", Modifier.fillMaxWidth()) {
                    if (pin.length < 4) {
                        bad = true
                    } else {
                        order("phone.pin", id, JSONObject().put("pin", pin))
                        asked = true
                        pin = ""
                    }
                }
            }
        }
    }
}

private const val PREF_TEL = "find_my_tel"

@Composable
private fun LostCard(id: String, phone: PhoneInfo) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE) }
    // Kept on this phone only, so it is there when someone is in a hurry.
    var tel by rememberSaveable { mutableStateOf(prefs.getString(PREF_TEL, "") ?: "") }
    var text by rememberSaveable { mutableStateOf("Proszę o kontakt, dziękuję!") }
    var bad by remember { mutableStateOf(false) }
    Group("Telefon się zgubił") {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            val on = phone.lost == "on" || phone.lost == "sent" || phone.lost == "sending"
            Text(
                when (phone.lost) {
                    "on" -> "Wiadomość jest na zablokowanym ekranie tego telefonu."
                    "sending" -> "Wysyłam. Sprawdź internet w swoim telefonie, jeśli to trwa."
                    "sent" -> "Wysłane. Pokaże się, gdy telefon będzie miał internet."
                    "ending" -> "Zdejmuję wiadomość z tamtego ekranu."
                    else -> "Pokaż znalazcy numer i prośbę o kontakt na zablokowanym ekranie."
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 14.dp),
            )
            if (on) {
                MainButton(if (phone.lost == "on") "Znalazł się, zdejmij wiadomość" else "Anuluj wiadomość", Modifier.fillMaxWidth()) { order("phone.found", id) }
            } else {
                OutlinedTextField(
                    value = tel,
                    onValueChange = {
                        tel = it.take(20)
                        bad = false
                    },
                    label = { Text("Numer do Ciebie") },
                    isError = bad,
                    supportingText = if (bad) ({ Text("Wpisz numer telefonu, na przykład 600 100 200") }) else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(140) },
                    label = { Text("Wiadomość") },
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
                )
                MainButton("Pokaż na tamtym telefonie", Modifier.fillMaxWidth()) {
                    if (!Regex("^\\+?[0-9 ()-]{5,20}$").matches(tel.trim()) || tel.count(Char::isDigit) < 5) {
                        bad = true
                    } else {
                        prefs.edit().putString(PREF_TEL, tel.trim()).apply()
                        order("phone.lost", id, JSONObject().put("tel", tel.trim()).put("x", text.trim()))
                    }
                }
            }
        }
    }
    Note("Każdy, kto weźmie ten telefon do ręki, przeczyta numer i wiadomość. Zdjąć ją może rodzina albo ktoś, kto umie odblokować telefon.")
}
