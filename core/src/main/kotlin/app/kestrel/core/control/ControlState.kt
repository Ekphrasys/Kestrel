package app.kestrel.core.control

import java.time.LocalDateTime

/** Réglages de protection. */
data class ControlSettings(
    /** Délai A1 (1 h à 72 h, 24 h par défaut). */
    val delayMs: Long = DEFAULT_DELAY_MS,
    val schedule: FreeSchedule = FreeSchedule(),
    /** F6b : reels du carrousel « Suggestions de reels » bloqués. */
    val f6bEnabled: Boolean = true,
    /** F7 : toast à chaque blocage. */
    val toastEnabled: Boolean = true,
    /** A5 : empreinte du code d'un proche, ou null. */
    val codeHash: String? = null,
    /** Premier lancement terminé : avant, les réglages s'appliquent sans délai. */
    val onboardingDone: Boolean = false,
) {
    companion object {
        const val HOUR_MS = 3_600_000L
        const val DEFAULT_DELAY_MS = 24 * HOUR_MS
        const val MIN_DELAY_MS = 1 * HOUR_MS
        const val MAX_DELAY_MS = 72 * HOUR_MS
    }
}

/** Modification demandée par l'utilisateur. */
sealed interface Change {
    val label: String

    /** Couper le blocage (A1, puis choix A2). */
    data object Disable : Change {
        override val label = "Désactivation du blocage"
    }

    /**
     * Plages libres (F10) : remplace [old] par [new]. `old == null` : ajout ; `new == null` :
     * suppression. Calculée sur les plages en vigueur au moment de l'appliquer, pour qu'une
     * plage supprimée pendant le délai ne revienne pas.
     */
    data class ReplaceSlot(val old: WeeklySlot?, val new: WeeklySlot?) : Change {
        init {
            require(old != null || new != null)
        }

        override val label = when {
            old == null -> "Ajout de la plage libre ${new!!.describe()}"
            new == null -> "Suppression de la plage libre ${old.describe()}"
            else -> "Plage libre ${old.describe()} → ${new.describe()}"
        }

        fun applyTo(schedule: FreeSchedule): FreeSchedule {
            val kept = schedule.slots.filter { it != old && (new == null || !new.contains(it)) }
            return FreeSchedule(kept + listOfNotNull(new))
        }
    }

    data class SetF6b(val enabled: Boolean) : Change {
        override val label = if (enabled) "Blocage des reels suggérés" else "Arrêt du blocage des reels suggérés"
    }

    /** Activer, changer ou retirer ([hash] null) le code d'un proche. */
    data class SetCode(val hash: String?) : Change {
        override val label = if (hash == null) "Retrait du code d'un proche" else "Nouveau code d'un proche"
    }

    data class SetDelay(val delayMs: Long) : Change {
        override val label = "Délai ramené à ${delayMs / ControlSettings.HOUR_MS} h"
    }
}

/** État de la protection. */
sealed interface Mode {
    /** Blocage actif (sauf pendant une plage libre). */
    data object Active : Mode

    /** A2 : délai de désactivation écoulé, en attente du choix « pause » ou « désactivation ». */
    data object AwaitingChoice : Mode

    /** A2 : pause courte, qui se termine seule. */
    data class Paused(val countdown: Countdown) : Mode

    /** A2 : désactivation complète, jusqu'à réactivation. */
    data object Disabled : Mode
}

/** Demande soumise au délai A1. */
data class PendingRequest(val change: Change, val countdown: Countdown)

data class ControlState(
    val settings: ControlSettings = ControlSettings(),
    val mode: Mode = Mode.Active,
    val pending: PendingRequest? = null,
) {
    /**
     * L'état sans l'avancée des comptes à rebours : deux états de même forme ne diffèrent que
     * par le temps restant. Seul un changement de forme (échéance, demande, réglage) appelle une
     * réaction (alarmes, notifications, nouvelle évaluation).
     */
    fun shape(): ControlState = copy(
        mode = if (mode is Mode.Paused) Mode.Paused(FROZEN) else mode,
        pending = pending?.copy(countdown = FROZEN),
    )

    private companion object {
        val FROZEN = Countdown(0, 0, 0)
    }
}

/** Résultat d'une demande de modification. */
sealed interface RequestResult {
    val state: ControlState

    /** Appliquée tout de suite (elle ne fait pas baisser la protection). */
    data class Applied(override val state: ControlState) : RequestResult

    /** Soumise au délai A1. */
    data class Delayed(override val state: ControlState) : RequestResult

    data class Rejected(override val state: ControlState, val reason: String) : RequestResult
}

/**
 * Règles de contrôle et d'anti-contournement (F10, A1, A2, A5), sans Android : chaque fonction
 * renvoie le nouvel état. Principe : **aucune modification qui affaiblit la protection ne
 * s'applique sans passer par le délai A1**, sauf pendant le premier lancement, quand la
 * protection est déjà désactivée, ou avec le code d'un proche.
 */
object Control {
    val PAUSE_MS = 15 * 60_000L

    /** Fait avancer les comptes à rebours et applique ce qui arrive à échéance. */
    fun tick(state: ControlState, now: ClockReading): ControlState {
        var s = state
        val mode = s.mode
        if (mode is Mode.Paused) {
            val c = mode.countdown.advance(now)
            s = s.copy(mode = if (c.done) Mode.Active else Mode.Paused(c))
        }
        val pending = s.pending
        if (pending != null) {
            val c = pending.countdown.advance(now)
            s = if (c.done) apply(s.copy(pending = null), pending.change) else s.copy(pending = pending.copy(countdown = c))
        }
        return s
    }

    fun isWeakening(state: ControlState, change: Change): Boolean {
        val settings = state.settings
        return when (change) {
            Change.Disable -> true
            is Change.ReplaceSlot -> settings.schedule.isWeakenedBy(change.applyTo(settings.schedule))
            is Change.SetF6b -> settings.f6bEnabled && !change.enabled
            is Change.SetCode -> settings.codeHash != null || change.hash != null
            is Change.SetDelay -> change.delayMs < settings.delayMs
        }
    }

    fun request(state: ControlState, change: Change, now: ClockReading): RequestResult {
        if (change is Change.SetDelay &&
            change.delayMs !in ControlSettings.MIN_DELAY_MS..ControlSettings.MAX_DELAY_MS
        ) {
            return RequestResult.Rejected(state, "Le délai doit être compris entre 1 h et 72 h")
        }
        val immediate = !isWeakening(state, change) || state.mode == Mode.Disabled || !state.settings.onboardingDone
        if (immediate) return RequestResult.Applied(apply(state, change))
        if (state.pending != null) {
            return RequestResult.Rejected(state, "Une demande est déjà en cours : annule-la d'abord")
        }
        val pending = PendingRequest(change, Countdown.start(state.settings.delayMs, now))
        return RequestResult.Delayed(state.copy(pending = pending))
    }

    fun cancelPending(state: ControlState): ControlState = state.copy(pending = null)

    /** A5 : le code d'un proche applique la demande en cours sans attendre. */
    fun unlockWithCode(state: ControlState, code: String): ControlState? {
        val hash = state.settings.codeHash ?: return null
        val pending = state.pending ?: return null
        if (!Passcode.verify(code, hash)) return null
        return apply(state.copy(pending = null), pending.change)
    }

    fun choosePause(state: ControlState, now: ClockReading): ControlState =
        if (state.mode == Mode.AwaitingChoice) state.copy(mode = Mode.Paused(Countdown.start(PAUSE_MS, now))) else state

    fun chooseDisable(state: ControlState): ControlState =
        if (state.mode == Mode.AwaitingChoice) state.copy(mode = Mode.Disabled) else state

    /** Réactivation instantanée, à tout moment (A2). */
    fun reactivate(state: ControlState): ControlState = state.copy(mode = Mode.Active)

    fun finishOnboarding(state: ControlState): ControlState =
        state.copy(settings = state.settings.copy(onboardingDone = true))

    /** Toast F7 : sans effet sur la protection, appliqué tout de suite. */
    fun setToast(state: ControlState, enabled: Boolean): ControlState =
        state.copy(settings = state.settings.copy(toastEnabled = enabled))

    /** Les règles de blocage d'Instagram s'appliquent-elles à cet instant ? */
    fun blockingActive(state: ControlState, wallTime: LocalDateTime): Boolean =
        protectionActive(state) && !state.settings.schedule.isFree(wallTime)

    /** Protection des réglages (A4) : active tant que le blocage n'est ni en pause ni désactivé. */
    fun protectionActive(state: ControlState): Boolean =
        state.mode == Mode.Active || state.mode == Mode.AwaitingChoice

    private fun apply(state: ControlState, change: Change): ControlState {
        val st = state.settings
        return when (change) {
            Change.Disable -> if (state.mode == Mode.Disabled) state else state.copy(mode = Mode.AwaitingChoice)
            is Change.ReplaceSlot -> state.copy(settings = st.copy(schedule = change.applyTo(st.schedule)))
            is Change.SetF6b -> state.copy(settings = st.copy(f6bEnabled = change.enabled))
            is Change.SetCode -> state.copy(settings = st.copy(codeHash = change.hash))
            is Change.SetDelay -> state.copy(settings = st.copy(delayMs = change.delayMs))
        }
    }
}
