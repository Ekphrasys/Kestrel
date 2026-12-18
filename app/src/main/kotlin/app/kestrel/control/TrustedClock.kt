package app.kestrel.control

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import app.kestrel.core.control.ClockReading
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Horloges utilisées par le contrôle (A3).
 *
 * - [monotonic] : temps écoulé depuis le démarrage, pour les comptes à rebours. L'heure système
 *   n'y intervient pas.
 * - [wallNow] : heure pour les plages libres (F10). Heure réseau quand Android en a une
 *   (Android 13+, sans permission Internet : c'est le système qui la tient à jour), puis
 *   prolongée par l'horloge monotone ; heure système sinon. Changer l'heure du téléphone ne
 *   déclenche donc pas une plage libre.
 */
class TrustedClock(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    private var anchorInstant: Instant? = null
    private var anchorElapsed = 0L

    fun monotonic(): ClockReading = ClockReading(
        bootCount = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1),
        elapsedMs = SystemClock.elapsedRealtime(),
    )

    @Synchronized
    fun wallInstant(): Instant {
        val elapsed = SystemClock.elapsedRealtime()
        val anchor = anchorInstant
        if (anchor == null || elapsed - anchorElapsed > REFRESH_MS || elapsed < anchorElapsed) {
            val network = networkInstant()
            anchorInstant = network
            anchorElapsed = elapsed
            if (network == null) return Instant.now()
            return network
        }
        return anchor.plusMillis(elapsed - anchorElapsed)
    }

    fun wallNow(): LocalDateTime = LocalDateTime.ofInstant(wallInstant(), ZoneId.systemDefault())

    /** Vrai si l'heure des plages libres vient du réseau. */
    fun usesNetworkTime(): Boolean = networkInstant() != null

    /** Décalage à ajouter à l'heure système pour obtenir [wallInstant] (pour programmer les alarmes). */
    fun systemOffsetMs(): Long = wallInstant().toEpochMilli() - System.currentTimeMillis()

    private fun networkInstant(): Instant? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return try {
            SystemClock.currentNetworkTimeClock().instant()
        } catch (e: DateTimeException) {
            null
        }
    }

    private companion object {
        /** L'heure réseau n'est relue qu'à l'occasion, sans tâche périodique. */
        const val REFRESH_MS = 10 * 60_000L
    }
}
