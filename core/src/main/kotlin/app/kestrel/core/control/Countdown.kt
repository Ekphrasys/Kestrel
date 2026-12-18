package app.kestrel.core.control

import kotlin.math.max

/**
 * Lecture de l'horloge monotone du téléphone : numéro de démarrage et temps écoulé depuis ce
 * démarrage (`SystemClock.elapsedRealtime`). Changer l'heure du téléphone ne la modifie pas.
 */
data class ClockReading(val bootCount: Int, val elapsedMs: Long)

/**
 * Compte à rebours infalsifiable (A3) : il ne décompte que le temps où le téléphone est allumé,
 * mesuré par l'horloge monotone, jamais par l'heure système.
 *
 * L'état est figé à chaque [advance] (reste, démarrage et instant de référence) puis sauvegardé :
 * après un redémarrage, seul le temps écoulé depuis le nouveau démarrage est décompté.
 * Le temps entre la dernière sauvegarde et l'extinction est perdu : le délai s'allonge
 * légèrement, jamais il ne raccourcit.
 */
data class Countdown(val remainingMs: Long, val bootCount: Int, val anchorElapsedMs: Long) {
    val done: Boolean get() = remainingMs <= 0

    fun advance(now: ClockReading): Countdown {
        val sameBoot = now.bootCount == bootCount && now.elapsedMs >= anchorElapsedMs
        val spent = if (sameBoot) now.elapsedMs - anchorElapsedMs else now.elapsedMs
        return Countdown(max(0, remainingMs - spent), now.bootCount, now.elapsedMs)
    }

    companion object {
        fun start(durationMs: Long, now: ClockReading) = Countdown(durationMs, now.bootCount, now.elapsedMs)
    }
}
