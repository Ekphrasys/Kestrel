package app.kestrel.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.kestrel.AccessibilityStatus
import app.kestrel.InstagramWatch
import app.kestrel.Notifier
import app.kestrel.core.Kestrel
import app.kestrel.core.control.WeeklySlot
import app.kestrel.service.KestrelAccessibilityService

/** Alarmes du contrôle (échéances, plages libres). */
class ControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ControlStore.get(context)
        when (intent.action) {
            Alarms.ACTION_DEADLINE -> store.state()
            Alarms.ACTION_SLOT -> {
                val state = store.state()
                val now = store.clock.wallNow()
                val schedule = state.settings.schedule
                val next = schedule.nextChange(now)
                val until = next?.let { WeeklySlot.fmt(it.hour * 60 + it.minute) }
                if (schedule.isFree(now)) Notifier.slotStarted(context, until) else Notifier.slotEnded(context, until)
                Log.i(Kestrel.LOG_TAG, "Plage libre : ${if (schedule.isFree(now)) "début" else "fin"}")
                store.reschedule()
            }
        }
        KestrelAccessibilityService.instance?.reevaluate()
    }
}

/** Démarrage du téléphone : reprogramme les alarmes et vérifie que le service tourne (A6). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val store = ControlStore.get(context)
        store.reschedule()
        if (store.state().settings.onboardingDone && !AccessibilityStatus.isEnabled(context)) {
            Notifier.serviceOff(context)
        }
        InstagramWatch.check(context)
    }
}
