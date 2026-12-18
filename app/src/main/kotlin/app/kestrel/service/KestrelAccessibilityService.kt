package app.kestrel.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import app.kestrel.BlockStats
import app.kestrel.core.Action
import app.kestrel.core.BlockingEngine
import app.kestrel.core.Decision
import app.kestrel.core.Kestrel
import app.kestrel.core.ScreenNode
import app.kestrel.core.SelectorConfig
import app.kestrel.debug.DumpWriter

/**
 * Service d'accessibilité : transmet les événements d'Instagram au [BlockingEngine] et
 * exécute ses décisions (clic sur une vue, « Retour »).
 *
 * Les événements « contenu modifié » sont regroupés par Android toutes les 100 ms
 * (`notificationTimeout` dans `accessibility_service_config.xml`).
 */
class KestrelAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var config: SelectorConfig
    private lateinit var engine: BlockingEngine
    private lateinit var stats: BlockStats

    override fun onServiceConnected() {
        super.onServiceConnected()
        config = SelectorConfig.loadEmbedded()
        engine = BlockingEngine(config)
        stats = BlockStats(this)
        instance = this
        Log.i(TAG, "Service connecté, sélecteurs prévus pour Instagram ${config.instagramVersion}")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "Service déconnecté")
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != config.packageName) return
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

    /** Interroge l'écran, demande une décision au moteur et l'exécute. */
    private fun evaluate(now: Long) {
        val start = SystemClock.uptimeMillis()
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
            if (stats.toastEnabled) decision.rule.toast?.let { toast("Kestrel : $it") }
        }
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

    /** Programme une capture de l'écran Instagram dans [delayMs] millisecondes. */
    fun scheduleDump(delayMs: Long, label: String?) {
        handler.postDelayed({ dumpNow(label) }, delayMs)
    }

    /** Enregistre l'arbre de l'écran Instagram visible ; réessaie une fois pendant une transition. */
    fun dumpNow(label: String?, retry: Boolean = true) {
        val root = instagramRoots(all = true).firstOrNull()
        if (root == null) {
            if (retry) {
                handler.postDelayed({ dumpNow(label, retry = false) }, DUMP_RETRY_MS)
                return
            }
            Log.w(TAG, "Capture impossible : Instagram n'est pas à l'écran")
            toast("Kestrel : Instagram n'est pas à l'écran")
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

        /** Instance active, ou `null` si le service n'est pas activé dans les réglages. */
        @Volatile
        var instance: KestrelAccessibilityService? = null
            private set
    }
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
