package app.kestrel.core

/**
 * A4 : protection des réglages. Repère les deux pages des Réglages d'Android qui permettent de
 * couper Kestrel : sa page d'accessibilité et sa page « Infos de l'appli » (forcer l'arrêt).
 * Les autres pages des Réglages, y compris les listes où Kestrel apparaît, restent libres.
 */
class SettingsGuard(config: SelectorConfig) {
    private val appName = config.group("settings_app_name")
    private val forceStop = config.group("settings_force_stop")
    private val serviceDescription = config.group("settings_service_description")

    /** Raison du blocage, ou null si la page est libre. */
    fun check(screen: Screen): String? = when {
        screen.has(serviceDescription) -> "page d'accessibilité de Kestrel"
        screen.has(appName) && screen.has(forceStop) -> "page « Infos de l'appli » de Kestrel"
        else -> null
    }
}
