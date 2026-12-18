package app.kestrel.core

/** Règles de blocage (numérotation du cahier des charges). */
enum class Rule(val code: String, val toast: String?) {
    F1("F1", "Reels bloqués"),
    F2("F2", "Explorer bloqué"),
    F6B("F6b", "Reel bloqué"),
}

/** Action demandée au service Android. */
sealed interface Action {
    /** Cliquer sur la première vue trouvée par le repère [group] de `selectors.json`. */
    data class Click(val group: String) : Action
    /** Bouton « Retour » global d'Android. */
    data object Back : Action
}

/** Décision du moteur : chaque décision compte dans le compteur du jour (F9) et déclenche le toast (F7). */
data class Decision(val rule: Rule, val action: Action, val reason: String)

/**
 * Logique de blocage, indépendante d'Android : le service lui transmet les événements
 * (clics, sélections, changements de fenêtre) et lui demande une décision à chaque
 * changement d'écran. Toutes les durées sont en millisecondes, sur une horloge monotone.
 */
class BlockingEngine(private val config: SelectorConfig) {

    private val tabHome = config.group("tab_home")
    private val tabReelsSelected = config.group("tab_reels_selected")
    private val tabHomeSelected = config.group("tab_home_selected")
    private val exploreGridItem = config.group("explore_grid_item")
    private val searchFieldEditing = config.group("search_field_editing")
    private val clipsViewer = config.group("clips_viewer")
    private val suggestedCarousel = config.group("suggested_carousel")
    private val suggestedThumbnail = config.group("suggested_thumbnail")

    private var windowClass: String? = null
    private var cooldownUntil = Long.MIN_VALUE

    /** Moment où Kestrel a ouvert la recherche de comptes depuis la grille Explorer (F2). */
    private var searchOpenedAt = NEVER
    private var suggestedThumbnailTappedAt = NEVER
    private var suggestedCarouselSeenAt = NEVER

    /** Lecteur plein écran affiché lors de la dernière évaluation, et son verdict F6b. */
    private var viewerOpen = false
    private var viewerIsSuggested = false

    // --- Événements -------------------------------------------------------------------------

    /** Nouvelle fenêtre au premier plan ; [className] : nom de classe (court ou complet). */
    fun onWindowChanged(className: String?) {
        windowClass = className?.substringAfterLast('.')
    }

    /** Clic sur une vue : [nodes] = la vue cliquée puis ses parents. */
    fun onClicked(nodes: List<ScreenNode>, now: Long) {
        if (nodes.any { matches(it, suggestedThumbnail) }) suggestedThumbnailTappedAt = now
    }

    // --- Décision ---------------------------------------------------------------------------

    fun evaluate(screen: Screen, now: Long): Decision? {
        val decision = decide(screen, now) ?: return null
        cooldownUntil = now + COOLDOWN_MS
        return decision
    }

    private fun decide(screen: Screen, now: Long): Decision? {
        if (now < cooldownUntil) return null

        // F1 : onglet Reels sélectionné dans la barre du bas.
        if (screen.has(tabReelsSelected)) {
            return Decision(Rule.F1, Action.Click("tab_home"), "onglet Reels sélectionné")
        }

        // Lecteur plein écran : F6b décide une fois, à l'ouverture.
        val viewerNow = screen.has(clipsViewer)
        if (viewerNow && !viewerOpen) {
            viewerIsSuggested = isSuggestedOpening(now)
        }
        viewerOpen = viewerNow
        if (viewerNow) {
            return if (viewerIsSuggested) {
                Decision(Rule.F6B, Action.Back, "lecteur ouvert depuis « Suggestions de reels »")
            } else {
                null
            }
        }

        // Mémorise le passage devant le carrousel de reels suggérés (origine pour F6b).
        if (screen.has(suggestedCarousel)) suggestedCarouselSeenAt = now

        // F2 : grille Explorer sans saisie de recherche.
        // - Arrivée par la loupe : Kestrel ouvre directement la recherche de comptes.
        // - Grille revenue plus tard (l'utilisateur a quitté la recherche par « Retour ») :
        //   direction l'accueil.
        // Le repère est le clic de Kestrel lui-même : ni le tap sur la loupe (signalé parfois
        // après l'affichage de la grille) ni l'écran de recherche (statique, rarement évalué)
        // ne sont fiables.
        if (screen.has(tabHomeSelected)) {
            searchOpenedAt = NEVER
            return null
        }
        if (screen.has(exploreGridItem) && !screen.has(searchFieldEditing)) {
            return if (now - searchOpenedAt > SEARCH_RETURN_MS && searchOpenedAt != NEVER) {
                searchOpenedAt = NEVER
                Decision(Rule.F2, Action.Click("tab_home"), "grille Explorer au retour de la recherche")
            } else {
                // Arrivée, ou recherche pas encore ouverte après notre clic : on (r)ouvre.
                searchOpenedAt = now
                Decision(Rule.F2, Action.Click("search_bar"), "grille Explorer, ouverture de la recherche")
            }
        }
        return null
    }

    /**
     * Le lecteur vient de s'ouvrir : vient-il du carrousel « Suggestions de reels » ?
     * Signal principal : tap sur une vignette du carrousel juste avant. Signal de secours :
     * le carrousel était à l'écran et le lecteur s'ouvre dans la fenêtre propre aux suggestions
     * (un reel du fil s'ouvre, lui, dans la fenêtre principale).
     */
    private fun isSuggestedOpening(now: Long): Boolean {
        if (now - suggestedThumbnailTappedAt <= ORIGIN_WINDOW_MS) return true
        return now - suggestedCarouselSeenAt <= ORIGIN_WINDOW_MS &&
            windowClass != null && windowClass in config.suggestedViewerWindows
    }

    private fun matches(node: ScreenNode, group: List<Selector>) =
        group.any { it.matches(node, config.packageName) }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 2

        /** Après une action, laisse à Instagram le temps de changer d'écran. */
        const val COOLDOWN_MS = 700L
        const val ORIGIN_WINDOW_MS = 4_000L

        /** Au-delà, une grille Explorer qui réapparaît après l'ouverture de la recherche est un retour. */
        const val SEARCH_RETURN_MS = 1_500L
    }
}
