package app.kestrel

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.kestrel.control.ControlStore
import app.kestrel.core.Kestrel
import app.kestrel.core.control.Change
import app.kestrel.core.control.Control
import app.kestrel.core.control.Passcode
import app.kestrel.core.control.RequestResult
import app.kestrel.debug.DumpWriter
import app.kestrel.service.KestrelAccessibilityService
import app.kestrel.ui.KestrelApp
import app.kestrel.ui.Nav
import app.kestrel.ui.UiActions
import app.kestrel.ui.UiState

class MainActivity : ComponentActivity(), UiActions {
    private val store by lazy { ControlStore.get(this) }
    private val stats by lazy { BlockStats(this) }

    private var ui by mutableStateOf<UiState?>(null)
    private var nav by mutableStateOf(Nav.HOME)
    private var message by mutableStateOf<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                ui?.let { KestrelApp(it, nav, message, this) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /** Relit l'état (appelé au retour sur l'app et chaque seconde tant qu'elle est visible). */
    override fun refresh() {
        val state = store.state()
        val wallNow = store.clock.wallNow()
        if (state.pending == null && nav == Nav.DELAY) nav = Nav.HOME
        ui = UiState(
            control = state,
            wallNow = wallNow,
            blockingActive = Control.blockingActive(state, wallNow),
            networkTime = store.clock.usesNetworkTime(),
            serviceEnabled = AccessibilityStatus.isEnabled(this),
            serviceRunning = AccessibilityStatus.isRunning(this),
            batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            notificationsAllowed = Notifier.canPost(this),
            blocksToday = stats.todayCount(),
            instagramVersion = DumpWriter.instagramVersion(this),
            dumpCount = DumpWriter.count(this),
            dumpDir = DumpWriter.directory(this)?.absolutePath ?: "indisponible",
        )
    }

    // --- Navigation et messages ---------------------------------------------------------------

    override fun navigate(to: Nav) {
        nav = to
        message = null
    }

    override fun dismissMessage() {
        message = null
    }

    // --- Premier lancement ------------------------------------------------------------------

    override fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    @SuppressLint("BatteryLife") // Usage personnel : l'exclusion est indispensable sur Samsung.
    override fun requestBatteryExemption() {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
        )
    }

    override fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun finishOnboarding() {
        store.update(Control::finishOnboarding)
        refresh()
    }

    // --- Demandes (A1) ----------------------------------------------------------------------

    override fun request(change: Change) {
        val result = store.request(change)
        message = when (result) {
            is RequestResult.Applied -> "${change.label} : appliqué."
            is RequestResult.Delayed -> {
                nav = Nav.DELAY
                null
            }
            is RequestResult.Rejected -> result.reason
        }
        refresh()
    }

    override fun cancelPending() {
        store.update(Control::cancelPending)
        nav = Nav.HOME
        message = "Demande annulée."
        refresh()
    }

    override fun unlockWithCode(code: String): Boolean {
        val ok = store.update { Control.unlockWithCode(it, code) }
        if (ok) {
            nav = Nav.HOME
            message = "Code accepté : demande appliquée."
        }
        refresh()
        return ok
    }

    override fun setCode(code: String?) {
        request(Change.SetCode(code?.let(Passcode::hash)))
    }

    // --- Fin du délai (A2) ------------------------------------------------------------------

    override fun choosePause() {
        store.update { Control.choosePause(it, store.clock.monotonic()) }
        refresh()
    }

    override fun chooseDisable() {
        store.update(Control::chooseDisable)
        refresh()
    }

    override fun reactivate() {
        store.update(Control::reactivate)
        refresh()
    }

    override fun setToast(enabled: Boolean) {
        store.update { Control.setToast(it, enabled) }
        refresh()
    }

    // --- Mode debug -------------------------------------------------------------------------

    /** Ramène Instagram au premier plan (sur l'écran quitté) et le capture après un court délai. */
    override fun captureInstagram() {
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
