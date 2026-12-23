package app.starlingmap.ui

import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.starlingmap.Find

// What a lost or called phone shows over its lock screen (manifest: showWhenLocked).
// It holds only what the family typed for the finder: no map, no names, no way into the app.
class FindActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { BliskoTheme("auto", bars = true) { FindScreen(::giveBack, ::finish) } }
    }

    // Only someone who can unlock the phone may take the message down.
    private fun giveBack() {
        val km = getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isKeyguardLocked) return Find.found(this)
        km.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = Find.found(this@FindActivity)
            },
        )
    }
}

@Composable
private fun FindScreen(found: () -> Unit, close: () -> Unit) {
    val ctx = LocalContext.current
    val who = Find.ringing
    val lost = Find.lost
    LaunchedEffect(who, lost) { if (who == null && lost == null) close() }
    Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().glow().verticalScroll(rememberScrollState()).windowInsetsPadding(WindowInsets.systemBars).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        ) {
            if (who != null) {
                Badge(Icons.Bell, Look.orange)
                Text("$who szuka tego telefonu", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                MainButton("Mam go, wycisz", Modifier.fillMaxWidth()) { Find.quiet(ctx) }
            }
            if (lost != null) {
                if (who == null) Badge(Icons.Phone, Look.red)
                Text("Ten telefon się zgubił", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text("Jeśli go masz, zadzwoń, proszę, pod numer", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Text(lost.tel, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                if (lost.text.isNotEmpty()) Text(lost.text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Text(
                    "Mam już swój telefon",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = found).padding(20.dp, 14.dp),
                )
            }
        }
    }
}

@Composable
private fun Badge(icon: ImageVector, tint: Brush) {
    Box(Modifier.size(104.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(52.dp))
    }
}
