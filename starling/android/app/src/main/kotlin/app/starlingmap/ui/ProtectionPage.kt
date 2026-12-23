package app.starlingmap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.starlingmap.Protection
import app.starlingmap.SystemKill

// Everything a phone needs to leave Blisko running, each with its state and the
// button to the right system screen. Read again on every return from there.

private class Words(val title: String, val how: String, val button: String? = "Ustaw")

private fun words(id: String, vendor: String): Words = when (id) {
    "location" -> Words("Lokalizacja zawsze", "Uprawnienia, Lokalizacja, „Zezwalaj zawsze”. Bez tego Blisko nie wstanie samo po zamknięciu.")
    "battery" -> Words("Bateria bez ograniczeń", "Zezwól Blisko na działanie w tle.")
    "notifications" -> Words("Powiadomienia włączone", "Stałe powiadomienie trzyma Blisko przy życiu.")
    "autostart" -> when (vendor) {
        "xiaomi" -> Words("Autostart", "Włącz przełącznik przy Blisko.")
        "huawei" -> Words("Uruchamianie aplikacji", "Przy Blisko wyłącz zarządzanie automatyczne i zezwól na wszystkie trzy opcje.")
        "vivo" -> Words("Autostart", "Zezwól Blisko na uruchamianie w tle.")
        else -> Words("Automatyczne uruchamianie", "Bateria, Blisko: zezwól na automatyczne uruchamianie i działanie w tle.")
    }
    "vendor-battery" -> when (vendor) {
        "xiaomi" -> Words("Oszczędzanie baterii Xiaomi", "Przy Blisko wybierz „Brak ograniczeń”.")
        "samsung" -> Words("Aplikacje nigdy nieusypiane", "Bateria, Limity użycia w tle: dodaj Blisko do „Aplikacje nigdy nieusypiane”.")
        else -> Words("Zarządzanie baterią", "Blisko: zezwól na działanie w tle. W ustawieniach baterii wyłącz optymalizację czuwania podczas snu.")
    }
    "recents-lock" -> Words("Kłódka na liście ostatnich", "Otwórz listę ostatnich aplikacji, przytrzymaj Blisko i kliknij kłódkę, jeśli ją widać. Czyszczenie pamięci pominie wtedy Blisko.", null)
    "unused" -> Words("Nieużywana aplikacja", "Wyłącz „Wstrzymuj aktywność, jeśli aplikacja nie jest używana”. Inaczej po kilku miesiącach telefon odbierze Blisko uprawnienia.")
    else -> Words("Okno na zablokowanym ekranie", if (vendor == "xiaomi") "Zezwól na „Wyświetlanie na ekranie blokady” i „Otwieranie nowych okien podczas działania w tle”. Potrzebne do wezwania i wiadomości dla znalazcy." else "Potrzebne do wezwania i wiadomości dla znalazcy.")
}

private val VENDOR_NAMES = mapOf(
    "xiaomi" to "Xiaomi, Redmi i POCO",
    "realme" to "realme, OPPO i OnePlus",
    "samsung" to "Samsung",
    "huawei" to "Huawei i Honor",
    "vivo" to "vivo i iQOO",
)

// Now, and on every return from another screen.
@Composable
internal fun OnResume(run: () -> Unit) {
    val owner = LocalContext.current as? LifecycleOwner ?: return
    DisposableEffect(owner) {
        val seen = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) run() }
        owner.lifecycle.addObserver(seen)
        onDispose { owner.lifecycle.removeObserver(seen) }
    }
}

@Composable
internal fun ProtectionPage() {
    val ctx = LocalContext.current
    var steps by remember { mutableStateOf(Protection.steps(ctx)) }
    OnResume { steps = Protection.steps(ctx) }
    val vendor = remember { SystemKill.vendor() }
    val left = steps.count { it.ok != true }
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp, 13.dp)) {
            Text(
                if (left == 0) "Wszystko ustawione" else "Do ustawienia: $left z ${steps.size}",
                style = MaterialTheme.typography.titleMedium,
                color = if (left == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
            )
            Text(
                VENDOR_NAMES[vendor]?.let { "Kroki dla telefonów $it." } ?: "Kroki dla tego telefonu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
    Group {
        steps.sortedBy { it.ok == true }.forEachIndexed { i, s ->
            if (i > 0) Divider()
            StepRow(s, words(s.id, vendor), { Protection.open(ctx, s.id) }) {
                Protection.setDone(ctx, s.id, s.ok != true)
                steps = Protection.steps(ctx)
            }
        }
    }
    Group("Lista ostatnich aplikacji") {
        NativeSwitch(Protection.PREF_HIDE, false, "Ukryj Blisko na tej liście", "Nie da się go wtedy przypadkiem zamknąć przesunięciem palca ani czyszczeniem pamięci") {
            Protection.applyHide(ctx)
        }
    }
    Note("Kroków z „Gotowe” telefon nie pozwala sprawdzić, więc zaznaczasz je sam. Gdy telefon mimo to zamknie Blisko siłą, żadna aplikacja nie wstanie sama. Otwórz wtedy Blisko raz.")
}

@Composable
private fun StepRow(s: Protection.Step, w: Words, open: () -> Unit, tick: () -> Unit) {
    val ok = s.ok == true
    Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (ok) Look.green else Look.orange)
                .semantics { contentDescription = if (ok) "Ustawione" else "Do ustawienia" },
            contentAlignment = Alignment.Center,
        ) { Text(if (ok) "✓" else "!", style = MaterialTheme.typography.titleSmall, color = Color.White) }
        Column(Modifier.weight(1f)) {
            Text(w.title, style = MaterialTheme.typography.titleMedium)
            if (!ok) Text(w.how, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!ok || s.byHand) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!ok && w.button != null) TextButton(onClick = open) { Text(w.button) }
                    if (s.byHand) TextButton(onClick = tick) { Text(if (ok) "Cofnij" else "Gotowe") }
                }
            }
        }
    }
}
