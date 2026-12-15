package app.kestrel.core

/** Constantes partagées entre la logique de décision et l'app Android. */
object Kestrel {
    /** Tag utilisé pour tous les logs (`adb logcat -s Kestrel`). */
    const val LOG_TAG = "Kestrel"

    /** Paquet de l'app Instagram officielle, seule app surveillée. */
    const val INSTAGRAM_PACKAGE = "com.instagram.android"
}
