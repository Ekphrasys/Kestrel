package app.kestrel.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.kestrel.core.Kestrel
import app.kestrel.service.KestrelAccessibilityService

/**
 * Déclenche une capture depuis le PC, sans toucher au téléphone :
 *
 * ```
 * adb shell am broadcast -a app.kestrel.action.DUMP -n app.kestrel/.debug.DumpReceiver --es label reels_tab
 * ```
 *
 * Protégé par la permission système DUMP : seul `adb shell` (ou le système) peut l'appeler.
 */
class DumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val service = KestrelAccessibilityService.instance
        if (service == null) {
            Log.w(Kestrel.LOG_TAG, "Capture impossible : service d'accessibilité inactif")
            return
        }
        service.dumpNow(intent.getStringExtra("label"))
    }

    companion object {
        const val ACTION = "app.kestrel.action.DUMP"
    }
}
