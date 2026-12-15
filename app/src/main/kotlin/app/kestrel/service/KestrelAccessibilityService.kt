package app.kestrel.service

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import app.kestrel.core.Kestrel
import app.kestrel.core.ScreenNode
import app.kestrel.core.ScreenSummary
import app.kestrel.debug.DumpWriter

/**
 * Étape 1 : le service observe Instagram et journalise ce qu'il voit, sans rien bloquer.
 *
 * Les événements « contenu modifié » sont déjà regroupés par Android toutes les 100 ms
 * (`notificationTimeout` dans `accessibility_service_config.xml`).
 */
class KestrelAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastWindowClass: String? = null
    private var lastSummary: ScreenSummary? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Service connecté")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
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
        if (event.packageName?.toString() != Kestrel.INSTAGRAM_PACKAGE) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                lastWindowClass = event.className?.toString()
                Log.d(TAG, "fenêtre ${lastWindowClass.short()}")
                logScreen(force = true)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> logScreen(force = false)
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> Log.d(
                TAG,
                "défilement ${event.source?.viewIdResourceName.shortId() ?: event.className.short()} " +
                    "dy=${event.scrollDeltaYOrNull()} index=${event.fromIndex}..${event.toIndex}/${event.itemCount}",
            )
            AccessibilityEvent.TYPE_VIEW_CLICKED -> Log.d(TAG, "clic ${event.describeSource()}")
            AccessibilityEvent.TYPE_VIEW_SELECTED -> Log.d(TAG, "sélection ${event.describeSource()}")
        }
    }

    /** Écrit un résumé de l'écran courant, seulement s'il a changé (ou si [force]). */
    private fun logScreen(force: Boolean) {
        val start = SystemClock.uptimeMillis()
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != Kestrel.INSTAGRAM_PACKAGE) return
        val summary = ScreenSummary.of(NodeSnapshot.capture(root))
        if (!force && summary == lastSummary) return
        lastSummary = summary
        val elapsed = SystemClock.uptimeMillis() - start
        Log.d(TAG, "écran ${lastWindowClass.short()} ${summary.toLogString()} (${elapsed} ms)")
    }

    // --- Mode debug -------------------------------------------------------------------------

    /** Programme une capture de l'écran Instagram dans [delayMs] millisecondes. */
    fun scheduleDump(delayMs: Long, label: String?) {
        handler.postDelayed({ dumpNow(label) }, delayMs)
    }

    /** Enregistre l'arbre de l'écran Instagram visible dans un fichier texte. */
    fun dumpNow(label: String?) {
        val root = findInstagramRoot()
        if (root == null) {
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

    /** Racine de la fenêtre Instagram, même si une autre fenêtre (clavier, système) a le focus. */
    private fun findInstagramRoot(): AccessibilityNodeInfo? {
        rootInActiveWindow?.takeIf { it.packageName?.toString() == Kestrel.INSTAGRAM_PACKAGE }?.let { return it }
        return windows.asSequence()
            .mapNotNull { it.root }
            .firstOrNull { it.packageName?.toString() == Kestrel.INSTAGRAM_PACKAGE }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val TAG = Kestrel.LOG_TAG

        /** Instance active, ou `null` si le service n'est pas activé dans les réglages. */
        @Volatile
        var instance: KestrelAccessibilityService? = null
            private set
    }
}

private fun String?.short(): String = this?.substringAfterLast('.') ?: "?"
private fun CharSequence?.short(): String = this?.toString().short()
private fun String?.shortId(): String? = this?.substringAfter(":id/")

private fun AccessibilityEvent.scrollDeltaYOrNull(): Int? =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) scrollDeltaY else null

private fun AccessibilityEvent.describeSource(): String {
    val src = source
    val id = src?.viewIdResourceName.shortId()
    val label = (src?.contentDescription ?: src?.text ?: text.firstOrNull())?.toString()?.take(40)
    return listOfNotNull(className.short(), id, label?.let { "\"$it\"" }).joinToString(" ")
}
