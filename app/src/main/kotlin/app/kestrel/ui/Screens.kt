package app.kestrel.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.kestrel.core.control.Change
import app.kestrel.core.control.ControlSettings
import app.kestrel.core.control.ControlState
import app.kestrel.core.control.Mode
import app.kestrel.core.control.WeeklySlot
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalDateTime

enum class Nav { HOME, DELAY, SETTINGS }

/** Ce que l'écran affiche, relu chaque seconde. */
data class UiState(
    val control: ControlState,
    val wallNow: LocalDateTime,
    val blockingActive: Boolean,
    val networkTime: Boolean,
    val serviceEnabled: Boolean,
    val serviceRunning: Boolean,
    val batteryExempt: Boolean,
    val notificationsAllowed: Boolean,
    val blocksToday: Int,
    val instagramVersion: String,
    val dumpCount: Int,
    val dumpDir: String,
) {
    val settings: ControlSettings get() = control.settings
}

interface UiActions {
    fun refresh()
    fun navigate(to: Nav)
    fun dismissMessage()
    fun openAccessibilitySettings()
    fun requestBatteryExemption()
    fun requestNotifications()
    fun finishOnboarding()
    fun request(change: Change)
    fun cancelPending()
    fun unlockWithCode(code: String): Boolean
    fun setCode(code: String?)
    fun choosePause()
    fun chooseDisable()
    fun reactivate()
    fun setToast(enabled: Boolean)
    fun captureInstagram()
}

@Composable
fun KestrelApp(ui: UiState, nav: Nav, message: String?, actions: UiActions) {
    // Rafraîchissement du compte à rebours, seulement tant que l'app est à l'écran.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            actions.refresh()
        }
    }
    BackHandler(enabled = ui.settings.onboardingDone && nav != Nav.HOME) { actions.navigate(Nav.HOME) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (message != null) MessageCard(message, actions::dismissMessage)
            when {
                !ui.settings.onboardingDone -> OnboardingScreen(ui, actions)
                nav == Nav.DELAY && ui.control.pending != null -> DelayScreen(ui, actions)
                nav == Nav.SETTINGS -> SettingsScreen(ui, actions)
                else -> HomeScreen(ui, actions)
            }
        }
    }
}

// --- 1. Premier lancement ---------------------------------------------------------------------

@Composable
private fun OnboardingScreen(ui: UiState, actions: UiActions) {
    Text("Bienvenue dans Kestrel", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Kestrel bloque l'onglet Reels, Explorer et l'enchaînement des reels dans Instagram. " +
            "Tu peux toujours regarder le reel que tu ouvres, jamais le suivant. Pour couper le " +
            "blocage, il faudra attendre un délai (24 h par défaut).",
        style = MaterialTheme.typography.bodyMedium,
    )
    Step(
        done = ui.serviceEnabled,
        title = "1. Activer le service d'accessibilité",
        detail = "Accessibilité → Applications installées → Kestrel → activer.",
        button = "Ouvrir l'accessibilité",
        onClick = actions::openAccessibilitySettings,
    )
    Step(
        done = ui.batteryExempt,
        title = "2. Exclure Kestrel de l'optimisation de batterie",
        detail = "Évite qu'Android coupe le service en arrière-plan.",
        button = "Autoriser",
        onClick = actions::requestBatteryExemption,
    )
    Step(
        done = ui.notificationsAllowed,
        title = "3. Autoriser les notifications",
        detail = "Fin du délai, plages libres, alerte si le service est coupé.",
        button = "Autoriser",
        onClick = actions::requestNotifications,
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                (if (ui.settings.codeHash != null) "✓ " else "") + "4. Code d'un proche (facultatif)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "Un proche choisit un code qu'il garde pour lui. Il permet de couper le blocage sans " +
                    "attendre le délai. Le changer ou le retirer plus tard passera par le délai.",
                style = MaterialTheme.typography.bodySmall,
            )
            CodeEditor(confirmLabel = "Enregistrer le code", onSave = actions::setCode)
        }
    }
    Button(
        onClick = actions::finishOnboarding,
        enabled = ui.serviceEnabled,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Terminer et activer la protection") }
    if (!ui.serviceEnabled) {
        Text("L'étape 1 est obligatoire.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Step(done: Boolean, title: String, detail: String, button: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text((if (done) "✓ " else "☐ ") + title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodySmall)
            if (!done) OutlinedButton(onClick = onClick) { Text(button) }
        }
    }
}

// --- 2. Accueil ---------------------------------------------------------------------------------

@Composable
private fun HomeScreen(ui: UiState, actions: UiActions) {
    Text("Kestrel", style = MaterialTheme.typography.displaySmall)

    if (!ui.serviceRunning) ServiceOffAlert(ui, actions)

    val control = ui.control
    val (headline, detail) = when (val mode = control.mode) {
        Mode.AwaitingChoice -> "Délai écoulé" to "Choisis une pause courte ou la désactivation. Le blocage reste actif d'ici là."
        is Mode.Paused -> "Pause" to "Reprise automatique dans ${formatClock(mode.countdown.remainingMs)}."
        Mode.Disabled -> "Blocage désactivé" to "Réactivation possible à tout moment."
        Mode.Active -> if (!ui.blockingActive) {
            val end = ui.settings.schedule.nextChange(ui.wallNow)
            "Plage libre en cours" to (end?.let { "Jusqu'à ${hhmm(it)}." } ?: "")
        } else {
            "Blocage actif" to "Onglet Reels, Explorer et reels en chaîne bloqués."
        }
    }
    val active = control.mode == Mode.Active && ui.blockingActive || control.mode == Mode.AwaitingChoice
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(headline, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium)
            control.pending?.let {
                Text(
                    "Délai en cours : ${it.change.label}, ${formatDuration(it.countdown.remainingMs)} restantes.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    when (control.mode) {
        Mode.AwaitingChoice -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = actions::choosePause) { Text("Pause de 15 min") }
            OutlinedButton(onClick = actions::chooseDisable) { Text("Désactiver") }
        }
        is Mode.Paused, Mode.Disabled -> Button(onClick = actions::reactivate, modifier = Modifier.fillMaxWidth()) {
            Text("Réactiver le blocage")
        }
        Mode.Active -> if (control.pending == null) {
            OutlinedButton(onClick = { actions.request(Change.Disable) }, modifier = Modifier.fillMaxWidth()) {
                Text("Demander la désactivation")
            }
        }
    }
    if (control.pending != null) {
        Button(onClick = { actions.navigate(Nav.DELAY) }, modifier = Modifier.fillMaxWidth()) {
            Text("Voir le délai en cours")
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val next = ui.settings.schedule.nextFreeStart(ui.wallNow)
            Text(
                when {
                    next == null -> "Aucune plage libre"
                    !ui.blockingActive && control.mode == Mode.Active -> "Plage libre en cours"
                    else -> "Prochaine plage libre : ${WeeklySlot.dayName(next.dayOfWeek)} ${hhmm(next)}"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text("Blocages aujourd'hui : ${ui.blocksToday}", style = MaterialTheme.typography.titleMedium)
        }
    }

    OutlinedButton(onClick = { actions.navigate(Nav.SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
        Text("Réglages")
    }
}

/** A6 : alerte rouge quand le service est coupé. */
@Composable
private fun ServiceOffAlert(ui: UiState, actions: UiActions) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFC62828), contentColor = Color.White),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Kestrel est coupé", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                if (ui.serviceEnabled) "Le service est activé mais ne tourne pas : redémarre le téléphone."
                else "Le service d'accessibilité est désactivé : les reels ne sont plus bloqués.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = actions::openAccessibilitySettings,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFC62828)),
            ) { Text("Réactiver le service") }
        }
    }
}

// --- 3. Délai en cours --------------------------------------------------------------------------

@Composable
private fun DelayScreen(ui: UiState, actions: UiActions) {
    val pending = ui.control.pending ?: return
    Text("Délai en cours", style = MaterialTheme.typography.headlineMedium)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(pending.change.label, style = MaterialTheme.typography.titleMedium)
            Text(
                formatClock(pending.countdown.remainingMs),
                style = MaterialTheme.typography.displayMedium.copy(fontFamily = FontFamily.Monospace),
            )
            Text(
                "Le blocage reste actif pendant le délai. Le compte à rebours ne tient pas compte de " +
                    "l'heure du téléphone et s'arrête quand il est éteint.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    OutlinedButton(onClick = actions::cancelPending, modifier = Modifier.fillMaxWidth()) {
        Text("Annuler la demande")
    }
    // T13 : le champ n'existe que si un code est configuré.
    if (ui.settings.codeHash != null) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Code d'un proche", style = MaterialTheme.typography.titleMedium)
                var code by remember { mutableStateOf("") }
                var error by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it; error = false },
                    label = { Text("Code") },
                    singleLine = true,
                    isError = error,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                if (error) Text("Code incorrect", color = MaterialTheme.colorScheme.error)
                Button(onClick = { error = !actions.unlockWithCode(code) }, enabled = code.isNotEmpty()) {
                    Text("Appliquer sans attendre")
                }
            }
        }
    }
    TextButton(onClick = { actions.navigate(Nav.HOME) }) { Text("← Accueil") }
}

// --- 4. Réglages --------------------------------------------------------------------------------

@Composable
private fun SettingsScreen(ui: UiState, actions: UiActions) {
    val settings = ui.settings
    TextButton(onClick = { actions.navigate(Nav.HOME) }) { Text("← Accueil") }
    Text("Réglages", style = MaterialTheme.typography.headlineMedium)
    Text(
        "Ce qui affaiblit la protection passe par le délai de ${settings.delayMs / ControlSettings.HOUR_MS} h ; " +
            "ce qui la renforce s'applique tout de suite.",
        style = MaterialTheme.typography.bodySmall,
    )

    SlotsCard(ui, actions)

    // Délai A1.
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val current = (settings.delayMs / ControlSettings.HOUR_MS).toInt()
            var hours by remember(current) { mutableStateOf(current) }
            Text("Délai de désactivation : $current h", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { hours = (hours - 1).coerceAtLeast(1) }) { Text("−") }
                Text("$hours h", style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = { hours = (hours + 1).coerceAtMost(72) }) { Text("+") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { actions.request(Change.SetDelay(hours * ControlSettings.HOUR_MS)) }, enabled = hours != current) {
                    Text("Appliquer")
                }
            }
            Text("De 1 h à 72 h. L'allonger est immédiat, le raccourcir passe par le délai.", style = MaterialTheme.typography.bodySmall)
        }
    }

    // F6b et F7.
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(
                label = "Bloquer les reels « Suggestions de reels » (F6b)",
                checked = settings.f6bEnabled,
                onChange = { actions.request(Change.SetF6b(it)) },
            )
            Text("La couper passe par le délai.", style = MaterialTheme.typography.bodySmall)
            SwitchRow(label = "Message à chaque blocage (F7)", checked = settings.toastEnabled, onChange = actions::setToast)
        }
    }

    // A5.
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Code d'un proche", style = MaterialTheme.typography.titleMedium)
            Text(
                if (settings.codeHash == null) "Aucun code. En activer un passe par le délai."
                else "Un code est configuré. Le changer ou le retirer passe par le délai.",
                style = MaterialTheme.typography.bodySmall,
            )
            CodeEditor(
                confirmLabel = if (settings.codeHash == null) "Activer le code" else "Changer le code",
                onSave = actions::setCode,
            )
            if (settings.codeHash != null) {
                OutlinedButton(onClick = { actions.setCode(null) }) { Text("Retirer le code") }
            }
        }
    }

    DebugCard(ui, actions)
}

@Composable
private fun SlotsCard(ui: UiState, actions: UiActions) {
    var editing by remember { mutableStateOf<SlotEdit?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Plages libres (F10)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Aucune règle ne s'applique pendant ces créneaux. Ajouter ou allonger passe par le délai ; " +
                    "supprimer ou raccourcir est immédiat." +
                    if (ui.networkTime) " Heure réseau." else " Heure du téléphone (heure réseau indisponible).",
                style = MaterialTheme.typography.bodySmall,
            )
            val slots = ui.settings.schedule.sorted()
            if (slots.isEmpty()) Text("Aucune plage.", style = MaterialTheme.typography.bodyMedium)
            for (slot in slots) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(slot.describe(), modifier = Modifier.weight(1f))
                    TextButton(onClick = { editing = SlotEdit(slot) }) { Text("Modifier") }
                    TextButton(onClick = { actions.request(Change.ReplaceSlot(slot, null)) }) { Text("Supprimer") }
                }
            }
            OutlinedButton(onClick = { editing = SlotEdit(null) }) { Text("Ajouter une plage") }
        }
    }
    editing?.let { edit ->
        SlotDialog(
            initial = edit.old,
            onDismiss = { editing = null },
            onConfirm = { new ->
                editing = null
                actions.request(Change.ReplaceSlot(edit.old, new))
            },
        )
    }
}

private data class SlotEdit(val old: WeeklySlot?)

@Composable
private fun SlotDialog(initial: WeeklySlot?, onDismiss: () -> Unit, onConfirm: (WeeklySlot) -> Unit) {
    var day by remember { mutableStateOf(initial?.day ?: DayOfWeek.SUNDAY) }
    var start by remember { mutableStateOf(initial?.let { WeeklySlot.fmt(it.startMinute) } ?: "20:00") }
    var end by remember { mutableStateOf(initial?.let { WeeklySlot.fmt(it.endMinute) } ?: "22:00") }
    val startMin = parseTime(start)
    val endMin = parseTime(end)
    val valid = startMin != null && endMin != null && startMin < WeeklySlot.MINUTES_PER_DAY && endMin > startMin

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouvelle plage libre" else "Modifier la plage") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Sept puces ne tiennent pas sur une ligne dans la boîte de dialogue : elles passent à la ligne.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    for (d in DayOfWeek.entries) {
                        FilterChip(
                            selected = d == day,
                            onClick = { day = d },
                            label = { Text(WeeklySlot.dayName(d).take(2)) },
                        )
                    }
                }
                Text(WeeklySlot.dayName(day), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(start, { start = it }, label = { Text("Début") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(end, { end = it }, label = { Text("Fin") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Text("Format HH:MM ; 24:00 pour minuit.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(WeeklySlot(day, startMin!!, endMin!!)) }, enabled = valid) {
                Text("Valider")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun CodeEditor(confirmLabel: String, onSave: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val valid = code.length >= 4 && code == confirm
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Code" to code, "Confirmation" to confirm).forEachIndexed { i, (label, value) ->
            OutlinedTextField(
                value = value,
                onValueChange = { if (i == 0) code = it else confirm = it },
                label = { Text(label) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.weight(1f),
            )
        }
    }
    if (code.isNotEmpty() && code.length < 4) Text("4 chiffres minimum.", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(
        onClick = {
            onSave(code)
            code = ""
            confirm = ""
        },
        enabled = valid,
    ) { Text(confirmLabel) }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MessageCard(message: String, onDismiss: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}

@Composable
private fun DebugCard(ui: UiState, actions: UiActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mode debug", style = MaterialTheme.typography.titleMedium)
            Text(
                "Instagram ${ui.instagramVersion}. Le bouton rouvre Instagram sur l'écran que tu viens de " +
                    "quitter et enregistre son arbre d'accessibilité 3 secondes plus tard.",
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedButton(onClick = actions::captureInstagram, enabled = ui.serviceRunning) {
                Text("Capturer l'écran Instagram")
            }
            Text("Captures enregistrées : ${ui.dumpCount}", style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Text(
                    "adb pull ${ui.dumpDir.replace("/storage/emulated/0", "/sdcard")}",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
    }
}

// --- Formats ------------------------------------------------------------------------------------

private fun hhmm(t: LocalDateTime) = WeeklySlot.fmt(t.hour * 60 + t.minute)

/** « 23:59:58 » ou « 14:58 ». */
private fun formatClock(ms: Long): String {
    val s = (ms + 999) / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

/** « 23 h 59 min » ou « 12 min ». */
private fun formatDuration(ms: Long): String {
    val min = (ms + 59_999) / 60_000
    return if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"
}

/** « 20:00 » ou « 20h » → minutes depuis minuit (24:00 accepté). */
private fun parseTime(text: String): Int? {
    val m = Regex("""^\s*(\d{1,2})\s*[:hH]\s*(\d{0,2})\s*$""").find(text) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].ifEmpty { "0" }.toInt()
    if (h > 24 || min > 59 || (h == 24 && min != 0)) return null
    return h * 60 + min
}
