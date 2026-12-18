package app.kestrel

import android.content.Context
import android.util.Log
import app.kestrel.core.Kestrel
import app.kestrel.debug.DumpWriter

/** Alerte de mise à jour : notification quand la version d'Instagram installée change. */
object InstagramWatch {
    private const val KEY = "instagram_version_seen"

    fun check(context: Context) {
        val prefs = context.getSharedPreferences("kestrel", Context.MODE_PRIVATE)
        val current = DumpWriter.instagramVersion(context)
        val seen = prefs.getString(KEY, null)
        if (current == seen) return
        prefs.edit().putString(KEY, current).apply()
        if (seen != null) {
            Log.i(Kestrel.LOG_TAG, "Instagram mis à jour : $seen → $current")
            Notifier.instagramUpdated(context, seen, current)
        }
    }
}
