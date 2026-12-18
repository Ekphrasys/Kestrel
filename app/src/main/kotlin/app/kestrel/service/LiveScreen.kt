package app.kestrel.service

import android.view.accessibility.AccessibilityNodeInfo
import app.kestrel.core.Screen
import app.kestrel.core.ScreenNode
import app.kestrel.core.Selector

/**
 * Écran Instagram interrogé en direct : chaque sélecteur se traduit par une recherche par
 * identifiant ou par libellé, exécutée par Instagram lui-même (quelques millisecondes), au
 * lieu d'une copie complète de l'arbre (jusqu'à 350 ms). Les résultats sont gardés le temps
 * d'une évaluation.
 */
class LiveScreen(
    private val roots: List<AccessibilityNodeInfo>,
    private val packageName: String,
) : Screen {
    /** Résultats bruts de la recherche Android (avant filtrage par le sélecteur). */
    private val cache = HashMap<Selector, List<Pair<ScreenNode, AccessibilityNodeInfo>>>()

    /** Nombre de recherches réellement envoyées à Instagram (journal des décisions). */
    var queries = 0
        private set

    override fun find(selector: Selector): List<ScreenNode> = lookup(selector).map { it.first }

    override fun idPresent(selector: Selector): Boolean = selector.id != null && raw(selector).isNotEmpty()

    /** Vue cliquable correspondant au premier sélecteur fructueux du groupe. */
    fun clickTarget(group: List<Selector>): AccessibilityNodeInfo? {
        for (selector in group) {
            val node = lookup(selector).firstOrNull()?.second ?: continue
            return clickableAncestor(node)
        }
        return null
    }

    private fun lookup(selector: Selector): List<Pair<ScreenNode, AccessibilityNodeInfo>> =
        raw(selector).filter { (node, _) -> selector.matches(node, packageName) }

    private fun raw(selector: Selector): List<Pair<ScreenNode, AccessibilityNodeInfo>> =
        cache.getOrPut(selector) {
            val raw = ArrayList<AccessibilityNodeInfo>()
            for (root in roots) {
                val id = selector.fullId(packageName)
                if (id != null) {
                    queries++
                    raw += root.findAccessibilityNodeInfosByViewId(id)
                } else {
                    for (label in selector.searchLabels) {
                        queries++
                        raw += root.findAccessibilityNodeInfosByText(label)
                    }
                }
            }
            raw.map { NodeSnapshot.shallow(it) to it }
        }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var current: AccessibilityNodeInfo? = node
        repeat(MAX_CLIMB) {
            val c = current ?: return node
            if (c.isClickable) return c
            current = c.parent
        }
        return node
    }

    private companion object {
        const val MAX_CLIMB = 5
    }
}
