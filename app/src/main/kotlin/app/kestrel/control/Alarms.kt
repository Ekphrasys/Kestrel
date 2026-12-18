package app.kestrel.control

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import app.kestrel.core.control.ControlState
import app.kestrel.core.control.Mode
import java.time.ZoneId

/**
 * Alarmes ponctuelles (pas de tâche périodique) :
 * - échéance : fin du délai A1 ou de la pause A2, sur l'horloge monotone ;
 * - plage : prochain début ou fin de plage libre (F10), pour la notification.
 * Une fenêtre d'une minute évite la permission des alarmes exactes.
 */
object Alarms {
    const val ACTION_DEADLINE = "app.kestrel.action.DEADLINE"
    const val ACTION_SLOT = "app.kestrel.action.SLOT"
    private const val WINDOW_MS = 60_000L

    fun schedule(context: Context, state: ControlState, clock: TrustedClock) {
        val alarms = context.getSystemService(AlarmManager::class.java)

        val deadline = listOfNotNull(
            state.pending?.countdown?.remainingMs,
            (state.mode as? Mode.Paused)?.countdown?.remainingMs,
        ).minOrNull()
        val deadlineIntent = intent(context, ACTION_DEADLINE)
        if (deadline == null) {
            alarms.cancel(deadlineIntent)
        } else {
            alarms.setWindow(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + deadline,
                WINDOW_MS,
                deadlineIntent,
            )
        }

        val slotIntent = intent(context, ACTION_SLOT)
        val next = state.settings.schedule.nextChange(clock.wallNow())
        if (next == null) {
            alarms.cancel(slotIntent)
        } else {
            // Heure de la plage (réseau) convertie en heure système, que suit AlarmManager.
            val atSystem = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - clock.systemOffsetMs()
            alarms.setWindow(AlarmManager.RTC_WAKEUP, atSystem, WINDOW_MS, slotIntent)
        }
    }

    private fun intent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        action.hashCode(),
        Intent(context, ControlReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
