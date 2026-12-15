package app.kestrel

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import app.kestrel.service.KestrelAccessibilityService

object AccessibilityStatus {
    /** Vrai si le service Kestrel est coché dans les réglages d'accessibilité d'Android. */
    fun isEnabled(context: Context): Boolean {
        val expected = ComponentName(context, KestrelAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    /** Vrai si le service est activé et effectivement connecté. */
    fun isRunning(context: Context): Boolean =
        isEnabled(context) && KestrelAccessibilityService.instance != null
}
