package app.kestrel.core

import kotlin.math.abs

/** Règles de blocage (numérotation du cahier des charges). */
enum class Rule(val code: String, val toast: String?) {
    F1("F1", "Reels bloqués"),
    F2("F2", "Explorer bloqué"),
    F3("F3", "Un seul reel à la fois"),
    F6B("F6b", "Reel bloqué"),
}

/** Action demandée au service Android. */
sealed interface Action {
    /** Cliquer sur la première vue trouvée par le repère [group] de `selectors.json`. */
    data class Click(val group: String) : Action
    /** Bouton « Retour » global d'Android. */
    data object Back : Action
}

/**
 * Décision du moteur. [counted] : le blocage compte dans le compteur du jour (F9) et déclenche
 * le toast (F7) ; faux quand le moteur insiste sur un blocage déjà compté.
 */
data class Decision(val rule: Rule, val action: Action, val reason: String, val counted: Boolean = true)

/**
 * Logique de blocage, indépendante d'Android : le service lui transmet les événements
 * (clics, défilements, changements de fenêtre) et lui demande une décision à chaque
 * changement d'écran. Toutes les durées sont en millisecondes, sur une horloge monotone.
 */
class BlockingEngine(private val config: SelectorConfig) {

    private val tabHome = config.group("tab_home")
    private val tabReelsSelected = config.group("tab_reels_selected")
    private val tabHomeSelected = config.group("tab_home_selected")
    private val exploreGridItem = config.group("explore_grid_item")
    private val searchFieldEditing = config.group("search_field_editing")
    private val clipsViewer = config.group("clips_viewer")
    private val clipsAuthor = config.group("clips_author")
    private val suggestedCarousel = config.group("suggested_carousel")
    private val suggestedThumbnail = config.group("suggested_thumbnail")

    /** F6b activée (réglage ; la couper passe par le délai A1). Coupée, un reel suggéré suit F3. */
    var f6bEnabled = true

    /** Journal de diagnostic (logcat côté app) ; inutilisé en test. */
    var trace: (String) -> Unit = {}

    private var windowClass: String? = null
    private var cooldownUntil = Long.MIN_VALUE

    /** Moment où Kestrel a ouvert la recherche de comptes depuis la grille Explorer (F2). */
    private var searchOpenedAt = NEVER
    private var suggestedThumbnailTappedAt = NEVER
    /**
     * Le carrousel « Suggestions de reels » était-il visible sur le dernier écran à barre
     * d'onglets ? Un état plutôt qu'un horodatage : immobile devant le carrousel, Instagram
     * n'envoie plus d'événement, et le tap peut venir bien après le dernier écran observé.
     */
    private var carouselOnLastTabScreen = false
    private var lastTabScreenAt = NEVER

    /**
     * Une « entrée » dans le lecteur plein écran (F3) : de son ouverture à sa fermeture. Un seul
     * reel y est autorisé ; [violation] dit pourquoi ce n'est plus le cas.
     */
    private class ViewerEntry(val suggested: Boolean) {
        var author: String? = null
        var baselineIndex: Int? = null
        var violation: String? = null
        var blockAttempts = 0
    }

    private var entry: ViewerEntry? = null

    // --- Événements -------------------------------------------------------------------------

    /** Nouvelle fenêtre au premier plan ; [className] : nom de classe (court ou complet). */
    fun onWindowChanged(className: String?) {
        windowClass = className?.substringAfterLast('.')
    }

    /** Clic sur une vue : [nodes] = la vue cliquée puis ses parents. */
    fun onClicked(nodes: List<ScreenNode>, now: Long) {
        if (nodes.any { matches(it, suggestedThumbnail) }) suggestedThumbnailTappedAt = now
    }

    /**
     * Défilement d'une vue. Pour le lecteur de reels : [index] = position du reel affiché
     * (négatif si inconnue), [deltaY] = déplacement vertical en pixels (null si inconnu).
     */
    fun onScrolled(node: ScreenNode?, index: Int, deltaY: Int?, now: Long) {
        if (node == null || !matches(node, clipsViewer)) return
        val e = entry ?: openEntry(now)
        if (e.violation != null) return
        when {
            deltaY != null && abs(deltaY) >= SWIPE_MIN_PX -> e.violation = "défilement du lecteur ($deltaY px)"
            index < 0 -> Unit
            e.baselineIndex == null -> e.baselineIndex = index
            index != e.baselineIndex -> e.violation = "reel suivant (position ${e.baselineIndex} → $index)"
        }
    }

    // --- Décision ---------------------------------------------------------------------------

    fun evaluate(screen: Screen, now: Long): Decision? {
        // Le suivi des entrées dans le lecteur continue pendant le délai de garde : un 2e reel
        // ouvert juste après un blocage doit compter comme une nouvelle entrée.
        observeViewer(screen, now)
        if (now < cooldownUntil) return null
        val decision = decide(screen, now) ?: return null
        cooldownUntil = now + COOLDOWN_MS
        return decision
    }

    private fun observeViewer(screen: Screen, now: Long) {
        if (!screen.has(clipsViewer)) {
            entry = null
            // Seuls les écrans à barre d'onglets (fil, profil, recherche…) mettent à jour le
            // repère : les écrans de transition du lecteur ne doivent pas l'effacer.
            if (screen.has(tabHome)) {
                val carousel = screen.has(suggestedCarousel)
                if (carousel != carouselOnLastTabScreen) trace("F6b : carrousel ${if (carousel) "visible" else "hors écran"}")
                carouselOnLastTabScreen = carousel
                lastTabScreenAt = now
            }
            return
        }
        val e = entry ?: openEntry(now)
        if (e.suggested || e.violation != null) return
        val author = screen.findFirst(clipsAuthor).firstOrNull()?.label?.trim() ?: return
        when (e.author) {
            null -> e.author = author
            author -> Unit
            else -> e.violation = "changement de reel (auteur)"
        }
    }

    private fun decide(screen: Screen, now: Long): Decision? {
        // F1 : onglet Reels sélectionné dans la barre du bas.
        if (screen.has(tabReelsSelected)) {
            return Decision(Rule.F1, Action.Click("tab_home"), "onglet Reels sélectionné")
        }

        // Lecteur plein écran : F6b (reel suggéré) dès l'ouverture, F3 dès le 2e reel.
        entry?.let { e ->
            return when {
                e.suggested -> block(e, Rule.F6B, "lecteur ouvert depuis « Suggestions de reels »", screen)
                e.violation != null -> block(e, Rule.F3, e.violation!!, screen)
                else -> null
            }
        }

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
     * Ferme le lecteur : « Retour » vers l'écran d'origine. Si le lecteur est encore là au
     * tour suivant (après le délai de garde), le moteur insiste, en passant par l'onglet
     * Accueil s'il est visible ; ces relances ne sont pas recomptées.
     */
    private fun block(e: ViewerEntry, rule: Rule, reason: String, screen: Screen): Decision {
        val first = e.blockAttempts == 0
        e.blockAttempts++
        if (!first && screen.has(tabHome)) {
            return Decision(rule, Action.Click("tab_home"), "$reason (relance)", counted = false)
        }
        return Decision(rule, Action.Back, if (first) reason else "$reason (relance)", counted = first)
    }

    /**
     * Le lecteur vient de s'ouvrir : vient-il du carrousel « Suggestions de reels » ?
     * Signal principal : tap sur une vignette du carrousel juste avant. Signal de secours :
     * le carrousel était sur le dernier écran à onglets et le lecteur s'ouvre dans la fenêtre propre aux suggestions
     * (un reel du fil s'ouvre, lui, dans la fenêtre principale).
     */
    private fun openEntry(now: Long): ViewerEntry {
        val suggested = f6bEnabled && isSuggestedOpening(now)
        trace(
            "F6b : lecteur ouvert, suggéré=$suggested (vignette il y a ${age(now, suggestedThumbnailTappedAt)}, " +
                "carrousel=$carouselOnLastTabScreen il y a ${age(now, lastTabScreenAt)}, fenêtre=$windowClass)",
        )
        return ViewerEntry(suggested).also { entry = it }
    }

    private fun age(now: Long, at: Long) = if (at == NEVER) "jamais" else "${now - at} ms"

    private fun isSuggestedOpening(now: Long): Boolean {
        if (now - suggestedThumbnailTappedAt <= ORIGIN_WINDOW_MS) return true
        return carouselOnLastTabScreen && now - lastTabScreenAt <= CAROUSEL_MEMORY_MS &&
            windowClass != null && windowClass in config.suggestedViewerWindows
    }

    private fun matches(node: ScreenNode, group: List<Selector>) =
        group.any { it.matches(node, config.packageName) }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 2

        /** Après une action, laisse à Instagram le temps de changer d'écran. */
        const val COOLDOWN_MS = 700L
        const val ORIGIN_WINDOW_MS = 4_000L

        /** Durée pendant laquelle on peut rester devant le carrousel avant de taper (F6b). */
        const val CAROUSEL_MEMORY_MS = 60_000L

        /** Au-delà, une grille Explorer qui réapparaît après l'ouverture de la recherche est un retour. */
        const val SEARCH_RETURN_MS = 1_500L

        /**
         * Déplacement vertical du lecteur à partir duquel on considère un swipe vers un autre
         * reel (un vrai swipe : 800 à 1600 px relevés ; un frémissement : une dizaine).
         */
        const val SWIPE_MIN_PX = 300
    }
}
