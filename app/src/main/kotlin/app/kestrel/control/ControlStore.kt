package app.kestrel.control

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.kestrel.Notifier
import app.kestrel.core.Kestrel
import app.kestrel.core.control.Change
import app.kestrel.core.control.Control
import app.kestrel.core.control.ControlCodec
import app.kestrel.core.control.ControlState
import app.kestrel.core.control.Mode
import app.kestrel.core.control.RequestResult
import app.kestrel.service.KestrelAccessibilityService

/**
 * État du contrôle (A1, A2, A5, F10), partagé par l'app, le service et les alarmes, stocké sur
 * le téléphone uniquement. Chaque lecture fait avancer les comptes à rebours ; l'état est
 * sauvegardé à chaque changement et au plus tard toutes les minutes d'activité (A3), sans
 * tâche périodique.
 */
class ControlStore private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("kestrel_control", Context.MODE_PRIVATE)
    val clock = TrustedClock(context)

    private var state: ControlState = ControlCodec.decode(prefs.getString(KEY_STATE, null))
    private var lastSaveElapsed = 0L

    /** État à jour (comptes à rebours avancés). */
    @Synchronized
    fun state(): ControlState {
        val ticked = Control.tick(state, clock.monotonic())
        if (ticked.shape() != state.shape()) {
            commit(ticked)
        } else {
            // Simple avancée d'un compte à rebours : en mémoire, sauvegardée de temps en temps.
            state = ticked
            if (SystemClock.elapsedRealtime() - lastSaveElapsed > SAVE_EVERY_MS) save()
        }
        return state
    }

    /** Sauvegarde immédiate (écran éteint, extinction). */
    @Synchronized
    fun checkpoint() {
        state()
        save()
    }

    @Synchronized
    fun request(change: Change): RequestResult {
        val result = Control.request(state(), change, clock.monotonic())
        commit(result.state)
        Log.i(TAG, "Demande « ${change.label} » : ${result::class.simpleName}")
        return result
    }

    /** Applique une transformation de l'état (annulation, choix A2, code d'un proche…). */
    @Synchronized
    fun update(transform: (ControlState) -> ControlState?): Boolean {
        val next = transform(state()) ?: return false
        commit(next)
        return true
    }

    fun blockingActive(): Boolean = Control.blockingActive(state(), clock.wallNow())

    /** Reprogramme les alarmes (après un redémarrage, par exemple). */
    fun reschedule() = Alarms.schedule(context, state(), clock)

    private fun commit(next: ControlState) {
        val previous = state
        state = next
        save()
        if (next.shape() == previous.shape()) return
        if (previous.mode != Mode.AwaitingChoice && next.mode == Mode.AwaitingChoice) {
            Notifier.delayElapsed(context)
        }
        if (next.mode != Mode.AwaitingChoice) Notifier.cancelDelayElapsed(context)
        if (previous.mode != next.mode || previous.pending != next.pending) {
            Log.i(TAG, "Contrôle : ${next.mode::class.simpleName}, demande : ${next.pending?.change?.label ?: "aucune"}")
        }
        Alarms.schedule(context, next, clock)
        KestrelAccessibilityService.instance?.reevaluate()
    }

    private fun save() {
        prefs.edit().putString(KEY_STATE, ControlCodec.encode(state)).apply()
        lastSaveElapsed = SystemClock.elapsedRealtime()
    }

    companion object {
        private const val TAG = Kestrel.LOG_TAG
        private const val KEY_STATE = "state"
        private const val SAVE_EVERY_MS = 60_000L

        @Volatile
        private var instance: ControlStore? = null

        fun get(context: Context): ControlStore =
            instance ?: synchronized(this) {
                instance ?: ControlStore(context.applicationContext).also { instance = it }
            }
    }
}
