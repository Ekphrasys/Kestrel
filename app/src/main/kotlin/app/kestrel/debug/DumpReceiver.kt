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
 * Pour capturer les pages Réglages protégées par A4, `--el guard_off_ms 120000` suspend A4 :
 *
 * ```
 * adb shell am broadcast -a app.kestrel.action.DUMP -n app.kestrel/.debug.DumpReceiver --el guard_off_ms 120000
 * ```
 *
 * Protégé par la permission système DUMP : seul `adb shell` (ou le système) peut l'appeler.
 * Cela n'affaiblit pas A4 : qui a adb peut de toute façon couper le service.
 */
class DumpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val service = KestrelAccessibilityService.instance
        if (service == null) {
            Log.w(Kestrel.LOG_TAG, "Capture impossible : service d'accessibilité inactif")
            return
        }
        val guardOff = intent.getLongExtra("guard_off_ms", 0)
        if (guardOff > 0) {
            service.suspendGuard(guardOff)
            return
        }
        service.dumpNow(intent.getStringExtra("label"))
    }

    companion object {
        const val ACTION = "app.kestrel.action.DUMP"
    }
}
