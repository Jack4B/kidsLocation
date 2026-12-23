package app.starlingmap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.starlingmap.Engine
import org.json.JSONObject

private val EMOJI = listOf(
    "👩", "👨", "👧", "👦", "👵", "👴",
    "👩‍🦰", "🧔", "👱‍♀️", "👶", "🥷", "🦸",
    "🐶", "🐱", "🦊", "🐻", "🐼", "🐰",
    "🦁", "🐯", "🦄", "🐸", "🐢", "🦉",
    "🐝", "🦋", "🐬", "🦕", "🐦", "🐙",
    "⚽", "🎧", "🎮", "🚲", "🚗", "🎒",
    "🌸", "🌵", "🌙", "⚡", "🔥", "⭐",
)

private val HUES = listOf(
    0 to "Czerwony", 28 to "Pomarańczowy", 48 to "Żółty", 90 to "Limonkowy", 135 to "Zielony", 165 to "Miętowy",
    190 to "Błękitny", 215 to "Niebieski", 245 to "Granatowy", 270 to "Fioletowy", 300 to "Purpurowy", 332 to "Różowy",
)

// How the family sees this phone's owner. Saved with the button, so a name half typed goes nowhere.
@Composable
internal fun ProfilePage(snap: JSONObject?, done: () -> Unit) {
    val me = snap?.optJSONObject("profile")
    if (me == null) {
        Note("Profil pojawi się po odblokowaniu aplikacji i dołączeniu do rodziny.")
        return
    }
    var name by rememberSaveable { mutableStateOf(me.optString("name")) }
    var emoji by rememberSaveable { mutableStateOf(me.optString("emoji")) }
    var st by rememberSaveable { mutableStateOf(me.optString("st")) }
    var hue by rememberSaveable { mutableStateOf(me.optInt("hue", 160)) }
    var bad by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Face(emoji, name, hue, 104.dp)
    }
    Group("Imię i status") {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(24)
                    bad = false
                },
                label = { Text("Imię") },
                isError = bad,
                supportingText = if (bad) ({ Text("Wpisz imię") }) else null,
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = st,
                onValueChange = { st = it.take(24) },
                label = { Text("Status, na przykład „W pracy”") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
    Group("Emoji na mapie") {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            for (row in EMOJI.chunked(6)) {
                Row(Modifier.fillMaxWidth()) {
                    for (e in row) {
                        val on = e == emoji
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .then(if (on) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
                                .selectable(selected = on, role = Role.RadioButton) { emoji = e }
                                .heightIn(min = 52.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 27.sp) }
                    }
                }
            }
        }
    }
    Group("Kolor") {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            for (row in HUES.chunked(6)) {
                Row(Modifier.fillMaxWidth()) {
                    for ((h, label) in row) {
                        val on = h == hue
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .selectable(selected = on, role = Role.RadioButton) { hue = h }
                                .heightIn(min = 56.dp)
                                .semantics { contentDescription = label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(42.dp).clip(CircleShape).background(Look.face(h)), contentAlignment = Alignment.Center) {
                                if (on) Icon(Icons.Check, contentDescription = null, tint = Color(0xFF14201C), modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    MainButton("Zapisz", Modifier.fillMaxWidth()) {
        if (name.isBlank()) {
            bad = true
        } else {
            Engine.command("profile.set", JSONObject().put("name", name.trim()).put("emoji", emoji.ifEmpty { "🧭" }).put("st", st.trim()).put("hue", hue))
            done()
        }
    }
    Note("Rodzina zobaczy zmianę przy następnym sygnale z tego telefonu.")
}
