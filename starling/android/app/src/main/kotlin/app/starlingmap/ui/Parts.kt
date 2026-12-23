package app.starlingmap.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// The pieces every native screen is built from, as in the approved mockups (2026-12-23).

@Composable
internal fun ScreenTitle(title: String, back: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (back != null) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClickLabel = "Wróć", role = Role.Button, onClick = back),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Back, contentDescription = "Wróć") }
        }
        Text(title, style = if (back == null) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
    }
}

@Composable
internal fun Group(title: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        Surface(
            shape = RoundedCornerShape(28.dp),
            shadowElevation = 2.dp,
            color = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
    }
}

@Composable
internal fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
internal fun Note(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 14.dp),
)

@Composable
internal fun Label(title: String, note: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun SwitchRow(title: String, value: Boolean, note: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = value, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Label(title, note, Modifier.weight(1f))
        Toggle(value)
    }
}

// The switch drawing only: the whole row around it is what one taps.
@Composable
internal fun Toggle(on: Boolean) {
    val x by animateDpAsState(if (on) 24.dp else 4.dp, label = "switch")
    val knob = if (on) (if (Look.dark) MaterialTheme.colorScheme.onPrimary else Color.White) else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(52.dp, 32.dp)
            .clip(CircleShape)
            .then(
                if (on) Modifier.background(Look.accent)
                else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
            ),
        contentAlignment = Alignment.CenterStart,
    ) { Box(Modifier.offset(x = x).size(24.dp).clip(CircleShape).background(knob)) }
}

// icon: a category in the settings menu; avatar: a person.
@Composable
internal fun LinkRow(
    title: String,
    note: String? = null,
    icon: ImageVector? = null,
    tint: Brush = Look.green,
    lead: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = if (icon != null) 70.dp else 60.dp)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(tint),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(23.dp)) }
        }
        lead?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = if (icon != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Next, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

// One of a few: all choices in sight, the picked one filled.
@Composable
internal fun ChoiceRow(title: String, choices: List<Pair<String, String>>, value: String, onPick: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
        ) {
            for ((id, label) in choices) {
                val on = id == value
                Box(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .then(if (on) Modifier.background(Look.accent) else Modifier)
                        .selectable(selected = on, role = Role.RadioButton) { onPick(id) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

internal enum class Tab { Map, Chat, Places, Settings }

// The one main action of a screen.
@Composable
internal fun MainButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(CircleShape)
            .background(Look.accent)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 22.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimary, textAlign = TextAlign.Center) }
}

// The bottom bar of the home panel and the settings menu, the same four
// everywhere: only the open one is written out, the rest keep their names for TalkBack.
@Composable
internal fun BottomTabs(on: Tab, unread: Int, modifier: Modifier = Modifier, open: (Tab) -> Unit) {
    Row(modifier.fillMaxWidth()) {
        for ((tab, icon, label) in listOf(
            Triple(Tab.Map, Icons.Map, "Mapa"),
            Triple(Tab.Chat, Icons.Chat, "Czat"),
            Triple(Tab.Places, Icons.Pin, "Miejsca"),
            Triple(Tab.Settings, Icons.Settings, "Ustawienia"),
        )) {
            val sel = tab == on
            val color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                Modifier
                    .weight(if (sel) 1.9f else 1f)
                    .clip(CircleShape)
                    .then(if (sel) Modifier.background(Look.accent) else Modifier)
                    .selectable(selected = sel, role = Role.Tab) { open(tab) }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            ) {
                // Unread is news, not an alarm: the accent, never the red of SOS.
                BadgedBox(badge = { if (tab == Tab.Chat && unread > 0) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text(if (unread > 99) "99+" else "$unread") } }) {
                    Icon(icon, contentDescription = if (sel) null else label, tint = color, modifier = Modifier.size(23.dp))
                }
                if (sel) Text(label, style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1, softWrap = false)
            }
        }
    }
}
