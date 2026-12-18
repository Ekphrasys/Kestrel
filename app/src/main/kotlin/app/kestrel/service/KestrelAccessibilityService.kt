package app.kestrel.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import app.kestrel.BlockStats
import app.kestrel.InstagramWatch
import app.kestrel.Notifier
import app.kestrel.control.ControlStore
import app.kestrel.core.Action
import app.kestrel.core.BlockingEngine
import app.kestrel.core.Decision
import app.kestrel.core.Kestrel
import app.kestrel.core.ScreenNode
import app.kestrel.core.SelectorConfig
import app.kestrel.core.SettingsGuard
import app.kestrel.core.control.Control
import app.kestrel.core.control.Mode
import app.kestrel.debug.DumpWriter

/**
 * Service d'accessibilité :
 * - Instagram : transmet les événements au [BlockingEngine] et exécute ses décisions (clic sur
 *   une vue, « Retour »), sauf pendant une plage libre, une pause ou une désactivation ;
 * - Réglages d'Android : A4, retour à l'écran d'accueil sur les pages qui couperaient Kestrel.
 *
 * Les événements « contenu modifié » sont regroupés par Android toutes les 100 ms
 * (`notificationTimeout` dans `accessibility_service_config.xml`).
 */
class KestrelAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var config: SelectorConfig
    private lateinit var engine: BlockingEngine
    private lateinit var guard: SettingsGuard
    private lateinit var stats: BlockStats
    private lateinit var store: ControlStore
    private var blockingWasActive = true
    private var lastGuardAt = Long.MIN_VALUE / 2
    private var guardSuspendedUntil = Long.MIN_VALUE

    /** Écran éteint, extinction (sauvegarde A3), mise à jour d'Instagram. */
    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_SHUTDOWN -> store.checkpoint()
                Intent.ACTION_PACKAGE_REPLACED -> InstagramWatch.check(context)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        config = SelectorConfig.loadEmbedded()
        engine = BlockingEngine(config)
        engine.trace = { Log.d(TAG, it) }
        guard = SettingsGuard(config)
        stats = BlockStats(this)
        store = ControlStore.get(this)
        instance = this
        Notifier.cancelServiceOff(this)
        store.reschedule()
        InstagramWatch.check(this)
        listen(IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SHUTDOWN)
        })
        listen(IntentFilter(Intent.ACTION_PACKAGE_REPLACED).apply {
            addDataScheme("package")
            addDataSchemeSpecificPart(Kestrel.INSTAGRAM_PACKAGE, 0)
        })
        Log.i(TAG, "Service connecté, sélecteurs prévus pour Instagram ${config.instagramVersion}")
    }

    /** Diffusions du système uniquement : aucune autre app ne peut nous les envoyer. */
    private fun listen(filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(systemReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemReceiver, filter)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "Service déconnecté")
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** A6 : service coupé sans être passé par la désactivation (A1, A2) : alerte persistante. */
    private fun disconnect() {
        if (instance == null) return
        instance = null
        runCatching { unregisterReceiver(systemReceiver) }
        val state = store.state()
        if (state.settings.onboardingDone && state.mode != Mode.Disabled) Notifier.serviceOff(this)
        store.checkpoint()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg != config.packageName) {
            if (pkg in SETTINGS_PACKAGES) guardSettings(pkg)
            return
        }
        val now = SystemClock.uptimeMillis()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                engine.onWindowChanged(event.className?.toString())
                Log.d(TAG, "fenêtre ${event.className.short()}")
                evaluate(now)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> evaluate(now)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val node = event.source?.let(NodeSnapshot::shallow)
                val deltaY = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) event.scrollDeltaY else null
                engine.onScrolled(node, event.fromIndex, deltaY, now)
                Log.v(TAG, "défilement ${node.describe()} index=${event.fromIndex}/${event.itemCount} dy=$deltaY")
                evaluate(now)
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val nodes = event.source?.let { NodeSnapshot.withParents(it, PARENT_LEVELS) }.orEmpty()
                engine.onClicked(nodes, now)
                Log.d(TAG, "clic ${nodes.joinToString(" < ") { it.describe() }}")
            }
            AccessibilityEvent.TYPE_VIEW_SELECTED -> {
                Log.d(TAG, "sélection ${event.source?.let(NodeSnapshot::shallow).describe()}")
            }
        }
    }

    /** Nouvelle évaluation demandée hors événement (fin de plage libre, de pause…). */
    fun reevaluate() {
        handler.post { if (instance != null) evaluate(SystemClock.uptimeMillis()) }
    }

    /** Interroge l'écran, demande une décision au moteur et l'exécute. */
    private fun evaluate(now: Long) {
        val start = SystemClock.uptimeMillis()
        val state = store.state()
        val active = Control.blockingActive(state, store.clock.wallNow())
        if (active != blockingWasActive) {
            blockingWasActive = active
            Log.i(TAG, if (active) "Blocage actif" else "Blocage suspendu (${describeMode(state.mode)})")
        }
        if (!active) return
        engine.f6bEnabled = state.settings.f6bEnabled
        val roots = instagramRoots(all = false)
        if (roots.isEmpty()) return
        val screen = LiveScreen(roots, config.packageName)
        val decision = engine.evaluate(screen, now) ?: return
        val done = perform(decision, screen)
        val elapsed = SystemClock.uptimeMillis() - start
        Log.i(
            TAG,
            "BLOCAGE ${decision.rule.code} : ${decision.reason} → ${decision.action.describe()} " +
                "${if (done) "ok" else "ÉCHEC"} (${elapsed} ms, ${screen.queries} requêtes)",
        )
        if (done && decision.counted) {
            stats.increment()
            if (state.settings.toastEnabled) decision.rule.toast?.let { toast("Kestrel : $it") }
        }
    }

    /** A4 : page des Réglages qui permettrait de couper Kestrel → écran d'accueil d'Android. */
    private fun guardSettings(pkg: String) {
        val state = store.state()
        if (!state.settings.onboardingDone || !Control.protectionActive(state)) return
        val start = SystemClock.uptimeMillis()
        if (start - lastGuardAt < GUARD_COOLDOWN_MS || start < guardSuspendedUntil) return
        val root = rootInActiveWindow?.takeIf { it.packageName?.toString() == pkg } ?: return
        val screen = LiveScreen(listOf(root), pkg)
        val reason = guard.check(screen) ?: return
        lastGuardAt = start
        val done = performGlobalAction(GLOBAL_ACTION_HOME)
        Log.i(
            TAG,
            "BLOCAGE A4 : $reason → écran d'accueil ${if (done) "ok" else "ÉCHEC"} " +
                "(${SystemClock.uptimeMillis() - start} ms, ${screen.queries} requêtes)",
        )
        if (done) toast("Kestrel : réglage protégé. Passe par « Demander la désactivation ».")
    }

    private fun perform(decision: Decision, screen: LiveScreen): Boolean = when (val action = decision.action) {
        Action.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
        is Action.Click -> screen.clickTarget(config.group(action.group))
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    /** Fenêtre active d'Instagram, ou toutes ses fenêtres (menus, pop-ups) si [all]. */
    private fun instagramRoots(all: Boolean): List<AccessibilityNodeInfo> {
        val active = rootInActiveWindow?.takeIf { it.packageName?.toString() == config.packageName }
        if (!all) return listOfNotNull(active)
        val others = windows.mapNotNull { it.root }.filter { it.packageName?.toString() == config.packageName }
        return (listOfNotNull(active) + others).distinct()
    }

    // --- Mode debug -------------------------------------------------------------------------

    /** Mode debug (adb uniquement) : suspend A4 pour capturer les pages Réglages. */
    fun suspendGuard(durationMs: Long) {
        guardSuspendedUntil = SystemClock.uptimeMillis() + durationMs
        Log.i(TAG, "A4 suspendu ${durationMs / 1000} s (mode debug)")
    }

    /** Programme une capture de l'écran Instagram dans [delayMs] millisecondes. */
    fun scheduleDump(delayMs: Long, label: String?) {
        handler.postDelayed({ dumpNow(label) }, delayMs)
    }

    /**
     * Enregistre l'arbre de l'écran Instagram visible (à défaut, de la fenêtre active, par
     * exemple une page des Réglages) ; réessaie une fois pendant une transition.
     */
    fun dumpNow(label: String?, retry: Boolean = true) {
        val root = instagramRoots(all = true).firstOrNull() ?: rootInActiveWindow
        if (root == null) {
            if (retry) {
                handler.postDelayed({ dumpNow(label, retry = false) }, DUMP_RETRY_MS)
                return
            }
            Log.w(TAG, "Capture impossible : aucune fenêtre lisible")
            toast("Kestrel : aucune fenêtre lisible")
            return
        }
        val tree: ScreenNode = NodeSnapshot.capture(root)
        Thread {
            val file = DumpWriter.write(this, tree, label)
            handler.post {
                if (file != null) {
                    Log.i(TAG, "Capture enregistrée : ${file.absolutePath}")
                    toast("Capture enregistrée : ${file.name}")
                } else {
                    toast("Kestrel : échec de la capture")
                }
            }
        }.start()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = Kestrel.LOG_TAG
        private const val PARENT_LEVELS = 3
        private const val DUMP_RETRY_MS = 400L
        private const val GUARD_COOLDOWN_MS = 700L

        /** Paquets des Réglages d'Android (Samsung : pages d'accessibilité à part). */
        val SETTINGS_PACKAGES = setOf("com.android.settings", "com.samsung.accessibility")

        /** Instance active, ou `null` si le service n'est pas activé dans les réglages. */
        @Volatile
        var instance: KestrelAccessibilityService? = null
            private set
    }
}

private fun describeMode(mode: Mode): String = when (mode) {
    Mode.Active, Mode.AwaitingChoice -> "plage libre"
    is Mode.Paused -> "pause"
    Mode.Disabled -> "désactivé"
}

private fun CharSequence?.short(): String = this?.toString()?.substringAfterLast('.') ?: "?"

private fun ScreenNode?.describe(): String {
    if (this == null) return "?"
    val id = viewId?.substringAfter(":id/")
    val text = label?.take(30)?.let { "\"$it\"" }
    return listOfNotNull(className.short(), id, text).joinToString(" ")
}

private fun Action.describe(): String = when (this) {
    Action.Back -> "Retour"
    is Action.Click -> "clic $group"
}
