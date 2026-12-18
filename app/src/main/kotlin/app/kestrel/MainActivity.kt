package app.kestrel

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.kestrel.core.Kestrel
import app.kestrel.debug.DumpWriter
import app.kestrel.service.KestrelAccessibilityService

/** État affiché par l'écran, relu à chaque retour sur l'app. */
private data class UiState(
    val serviceEnabled: Boolean = false,
    val serviceRunning: Boolean = false,
    val instagramVersion: String = "?",
    val dumpCount: Int = 0,
    val dumpDir: String = "",
    val blocksToday: Int = 0,
    val toastEnabled: Boolean = true,
)

class MainActivity : ComponentActivity() {
    private var state by mutableStateOf(UiState())
    private val stats by lazy { BlockStats(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                MainScreen(
                    state = state,
                    onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    onCapture = ::captureInstagram,
                    onToastChange = { enabled ->
                        stats.toastEnabled = enabled
                        refresh()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        state = UiState(
            serviceEnabled = AccessibilityStatus.isEnabled(this),
            serviceRunning = AccessibilityStatus.isRunning(this),
            instagramVersion = DumpWriter.instagramVersion(this),
            dumpCount = DumpWriter.count(this),
            dumpDir = DumpWriter.directory(this)?.absolutePath ?: "indisponible",
            blocksToday = stats.todayCount(),
            toastEnabled = stats.toastEnabled,
        )
    }

    /** Ramène Instagram au premier plan (sur l'écran quitté) et le capture après un court délai. */
    private fun captureInstagram() {
        val service = KestrelAccessibilityService.instance
        val launch = packageManager.getLaunchIntentForPackage(Kestrel.INSTAGRAM_PACKAGE)
        if (service == null || launch == null) {
            Toast.makeText(this, "Service inactif ou Instagram absent", Toast.LENGTH_SHORT).show()
            return
        }
        service.scheduleDump(CAPTURE_DELAY_MS, label = null)
        startActivity(launch)
    }

    private companion object {
        const val CAPTURE_DELAY_MS = 3_000L
    }
}

@Composable
private fun MainScreen(
    state: UiState,
    onOpenAccessibility: () -> Unit,
    onCapture: () -> Unit,
    onToastChange: (Boolean) -> Unit,
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Kestrel", style = MaterialTheme.typography.displaySmall)
            Text(
                "Étape 3 : onglet Reels, Explorer et reels suggérés bloqués ; un seul reel par ouverture.",
                style = MaterialTheme.typography.bodyMedium,
            )

            ServiceCard(state, onOpenAccessibility)
            BlocksCard(state, onToastChange)
            DebugCard(state, onCapture)
        }
    }
}

@Composable
private fun ServiceCard(state: UiState, onOpenAccessibility: () -> Unit) {
    val ok = state.serviceRunning
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = when {
                    ok -> "✓ Service d'accessibilité actif"
                    state.serviceEnabled -> "Service activé mais pas encore connecté"
                    else -> "✗ Service d'accessibilité inactif"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text("Instagram : ${state.instagramVersion}", style = MaterialTheme.typography.bodyMedium)
            if (!ok) {
                Text(
                    "Réglages → Accessibilité → Applications installées → Kestrel → activer.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(onClick = onOpenAccessibility) { Text("Ouvrir les réglages d'accessibilité") }
        }
    }
}

@Composable
private fun BlocksCard(state: UiState, onToastChange: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Blocages aujourd'hui : ${state.blocksToday}", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Message « Reel bloqué »", modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Switch(checked = state.toastEnabled, onCheckedChange = onToastChange)
            }
        }
    }
}

@Composable
private fun DebugCard(state: UiState, onCapture: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mode debug", style = MaterialTheme.typography.titleMedium)
            Text(
                "Le bouton rouvre Instagram sur l'écran que tu viens de quitter et enregistre son " +
                    "arbre d'accessibilité 3 secondes plus tard.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = onCapture, enabled = state.serviceRunning) {
                Text("Capturer l'écran Instagram")
            }
            Text("Captures enregistrées : ${state.dumpCount}", style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Text(
                    "adb pull ${state.dumpDir.replace("/storage/emulated/0", "/sdcard")}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}
