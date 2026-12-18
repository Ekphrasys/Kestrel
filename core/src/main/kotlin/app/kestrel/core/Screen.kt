package app.kestrel.core

/**
 * Accès en lecture à l'écran courant, par sélecteur.
 *
 * Sur le téléphone, chaque recherche interroge directement Instagram (rapide) au lieu de copier
 * tout l'arbre ; en test, on cherche dans un arbre enregistré ([TreeScreen]).
 * Les nœuds renvoyés n'ont pas d'enfants : seules leurs propriétés comptent.
 */
interface Screen {
    fun find(selector: Selector): List<ScreenNode>

    /**
     * Vrai si une vue porte l'identifiant du sélecteur, quels que soient ses autres critères
     * (visibilité, état, libellé). Faux pour un sélecteur sans identifiant.
     */
    fun idPresent(selector: Selector): Boolean
}

/**
 * Premier résultat non vide parmi les sélecteurs de secours d'un groupe.
 *
 * Si un sélecteur par identifiant trouve sa vue sans que les autres critères correspondent
 * (onglet présent mais pas sélectionné, par exemple), le repère principal est valide : la réponse
 * est « non » et les secours ne sont pas essayés. Ils ne servent que si Instagram a renommé la vue.
 */
fun Screen.findFirst(group: List<Selector>): List<ScreenNode> {
    for (selector in group) {
        val found = find(selector)
        if (found.isNotEmpty()) return found
        if (idPresent(selector)) return emptyList()
    }
    return emptyList()
}

fun Screen.has(group: List<Selector>): Boolean = findFirst(group).isNotEmpty()

/** Écran rejoué à partir d'un arbre enregistré (tests unitaires). */
class TreeScreen(
    private val root: ScreenNode,
    private val packageName: String = Kestrel.INSTAGRAM_PACKAGE,
) : Screen {
    override fun find(selector: Selector): List<ScreenNode> =
        root.walk().filter { selector.matches(it, packageName) }.map { it.copy(children = emptyList()) }.toList()

    override fun idPresent(selector: Selector): Boolean {
        val id = selector.fullId(packageName) ?: return false
        return root.walk().any { it.viewId == id }
    }
}
