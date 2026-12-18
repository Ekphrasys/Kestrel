package app.kestrel

import android.content.Context
import java.time.LocalDate

/** Compteur de blocages du jour (F9), stocké sur le téléphone uniquement. */
class BlockStats(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("kestrel", Context.MODE_PRIVATE)

    /** F9 : nombre de blocages aujourd'hui. */
    fun todayCount(): Int =
        if (prefs.getString(KEY_DAY, null) == today()) prefs.getInt(KEY_COUNT, 0) else 0

    fun increment() {
        prefs.edit().putString(KEY_DAY, today()).putInt(KEY_COUNT, todayCount() + 1).apply()
    }

    private fun today(): String = LocalDate.now().toString()

    private companion object {
        const val KEY_DAY = "stats_day"
        const val KEY_COUNT = "stats_count"
    }
}
