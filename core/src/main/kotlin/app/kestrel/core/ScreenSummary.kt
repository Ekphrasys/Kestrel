package app.kestrel.core

/**
 * Résumé compact d'un écran, écrit dans logcat à chaque changement.
 * Sert à repérer à l'œil les écrans d'Instagram pendant la phase d'observation.
 */
data class ScreenSummary(
    val nodeCount: Int,
    /** Libellés des nœuds sélectionnés (onglet actif de la barre du bas, notamment). */
    val selected: List<String>,
    /** Identifiants de vues les plus caractéristiques (conteneurs défilants). */
    val scrollables: List<String>,
) {
    fun toLogString(): String =
        "nœuds=$nodeCount sélection=${selected.joinToString(prefix = "[", postfix = "]")} " +
            "défilants=${scrollables.joinToString(prefix = "[", postfix = "]")}"

    companion object {
        private const val MAX_LABEL = 40
        private const val MAX_ITEMS = 6

        fun of(root: ScreenNode): ScreenSummary {
            var count = 0
            val selected = mutableListOf<String>()
            val scrollables = linkedSetOf<String>()
            for (node in root.walk()) {
                count++
                if (node.has(NodeFlag.SELECTED) && selected.size < MAX_ITEMS) {
                    node.label?.let { selected += it.take(MAX_LABEL) }
                }
                if (node.has(NodeFlag.SCROLLABLE) && scrollables.size < MAX_ITEMS) {
                    scrollables += node.viewId?.substringAfter(":id/") ?: node.className.shortName()
                }
            }
            return ScreenSummary(count, selected, scrollables.toList())
        }

        private fun String?.shortName(): String = this?.substringAfterLast('.') ?: "?"
    }
}
