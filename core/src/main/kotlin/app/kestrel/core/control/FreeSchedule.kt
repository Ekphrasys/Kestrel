package app.kestrel.core.control

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.BitSet

/**
 * Plage horaire libre (F10) : un jour de la semaine, de [startMinute] à [endMinute] (minutes
 * depuis minuit, fin exclue, 1440 = minuit suivant). Une plage ne franchit pas minuit.
 */
data class WeeklySlot(val day: DayOfWeek, val startMinute: Int, val endMinute: Int) {
    init {
        require(startMinute in 0 until MINUTES_PER_DAY) { "début hors de la journée" }
        require(endMinute in (startMinute + 1)..MINUTES_PER_DAY) { "la fin doit suivre le début" }
    }

    fun label(): String = "${fmt(startMinute)}–${fmt(endMinute)}"

    /** Exemple : « dimanche 20:00–22:00 ». */
    fun describe(): String = "${dayName(day)} ${label()}"

    fun contains(other: WeeklySlot): Boolean =
        other.day == day && other.startMinute >= startMinute && other.endMinute <= endMinute

    companion object {
        const val MINUTES_PER_DAY = 1440
        fun fmt(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

        fun dayName(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "lundi"
            DayOfWeek.TUESDAY -> "mardi"
            DayOfWeek.WEDNESDAY -> "mercredi"
            DayOfWeek.THURSDAY -> "jeudi"
            DayOfWeek.FRIDAY -> "vendredi"
            DayOfWeek.SATURDAY -> "samedi"
            DayOfWeek.SUNDAY -> "dimanche"
        }
    }
}

/** Ensemble des plages libres de la semaine. */
data class FreeSchedule(val slots: List<WeeklySlot> = emptyList()) {

    /** Minutes libres de la semaine (lundi 00:00 = 0). */
    private val freeMinutes: BitSet by lazy {
        BitSet(MINUTES_PER_WEEK).apply {
            for (s in slots) {
                val base = (s.day.value - 1) * WeeklySlot.MINUTES_PER_DAY
                set(base + s.startMinute, base + s.endMinute)
            }
        }
    }

    fun isFree(time: LocalDateTime): Boolean = freeMinutes[minuteOfWeek(time)]

    /**
     * Vrai si [other] libère au moins une minute qui ne l'est pas ici : ajouter ou allonger une
     * plage affaiblit la protection et passe par le délai A1 ; supprimer ou raccourcir, non.
     */
    fun isWeakenedBy(other: FreeSchedule): Boolean {
        val added = other.freeMinutes.clone() as BitSet
        added.andNot(freeMinutes)
        return !added.isEmpty
    }

    /** Prochain changement d'état (début ou fin de plage) strictement après [time], ou null. */
    fun nextChange(time: LocalDateTime): LocalDateTime? {
        if (slots.isEmpty()) return null
        val start = minuteOfWeek(time)
        val free = freeMinutes[start]
        for (offset in 1..MINUTES_PER_WEEK) {
            if (freeMinutes[(start + offset) % MINUTES_PER_WEEK] != free) {
                return time.withSecond(0).withNano(0).plusMinutes(offset.toLong())
            }
        }
        return null // libre toute la semaine
    }

    /** Début de la prochaine plage libre (maintenant inclus si on est déjà dans une plage). */
    fun nextFreeStart(time: LocalDateTime): LocalDateTime? {
        if (isFree(time)) return time
        return nextChange(time)
    }

    fun sorted(): List<WeeklySlot> = slots.sortedWith(compareBy({ it.day }, { it.startMinute }))

    companion object {
        const val MINUTES_PER_WEEK = 7 * WeeklySlot.MINUTES_PER_DAY

        private fun minuteOfWeek(t: LocalDateTime): Int =
            (t.dayOfWeek.value - 1) * WeeklySlot.MINUTES_PER_DAY + t.hour * 60 + t.minute
    }
}
