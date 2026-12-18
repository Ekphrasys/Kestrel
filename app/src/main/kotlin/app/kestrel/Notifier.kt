package app.kestrel

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Notifications de Kestrel (F10, A2, A6, alerte de mise à jour d'Instagram). */
object Notifier {
    private const val CH_CONTROL = "controle"
    private const val CH_ALERT = "alerte"
    private const val CH_UPDATE = "mise_a_jour"

    private const val ID_DELAY = 1
    private const val ID_SLOT = 2
    private const val ID_SERVICE_OFF = 3
    private const val ID_UPDATE = 4

    fun delayElapsed(context: Context) = post(
        context, ID_DELAY, CH_CONTROL,
        "Délai écoulé",
        "Ouvre Kestrel pour choisir : pause de 15 min ou désactivation. Le blocage reste actif d'ici là.",
    )

    fun cancelDelayElapsed(context: Context) = cancel(context, ID_DELAY)

    fun slotStarted(context: Context, until: String?) = post(
        context, ID_SLOT, CH_CONTROL,
        "Plage libre",
        if (until != null) "Instagram sans restriction jusqu'à $until." else "Instagram sans restriction.",
    )

    fun slotEnded(context: Context, next: String?) = post(
        context, ID_SLOT, CH_CONTROL,
        "Fin de la plage libre",
        "Le blocage des reels a repris." + (next?.let { " Prochaine plage à $it." } ?: ""),
    )

    /** A6 : notification persistante tant que le service est coupé. */
    fun serviceOff(context: Context) = post(
        context, ID_SERVICE_OFF, CH_ALERT,
        "Kestrel est coupé",
        "Le service d'accessibilité est désactivé : les reels ne sont plus bloqués.",
        ongoing = true,
    )

    fun cancelServiceOff(context: Context) = cancel(context, ID_SERVICE_OFF)

    fun instagramUpdated(context: Context, from: String, to: String) = post(
        context, ID_UPDATE, CH_UPDATE,
        "Instagram mis à jour",
        "Version $from → $to : vérifie que les blocages fonctionnent toujours (scénarios T1 à T9).",
    )

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun post(context: Context, id: Int, channel: String, title: String, text: String, ongoing: Boolean = false) {
        if (!canPost(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        ensureChannels(manager)
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .build()
        manager.notify(id, notification)
    }

    private fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java).cancel(id)
    }

    private fun ensureChannels(manager: NotificationManager) {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CH_CONTROL, "Délai et plages libres", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_ALERT, "Service coupé", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_UPDATE, "Mises à jour d'Instagram", NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }
}
