package app.kestrel.service

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import app.kestrel.core.Bounds
import app.kestrel.core.NodeFlag
import app.kestrel.core.ScreenNode

/** Convertit l'arbre d'accessibilité Android en [ScreenNode] (copie figée, sans Android). */
object NodeSnapshot {
    /** Garde-fous contre un arbre anormalement profond ou gros. */
    private const val MAX_DEPTH = 80
    private const val MAX_NODES = 4000

    /** Le nœud seul, sans ses enfants : une seule lecture, pour les événements et les recherches. */
    fun shallow(node: AccessibilityNodeInfo): ScreenNode {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return ScreenNode(
            className = node.className?.toString(),
            viewId = node.viewIdResourceName,
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            flags = flagsOf(node),
        )
    }

    /** Le nœud et [levels] parents au plus, du plus proche au plus lointain. */
    fun withParents(node: AccessibilityNodeInfo, levels: Int): List<ScreenNode> {
        val result = ArrayList<ScreenNode>(levels + 1)
        var current: AccessibilityNodeInfo? = node
        while (current != null && result.size <= levels) {
            result += shallow(current)
            current = current.parent
        }
        return result
    }

    fun capture(root: AccessibilityNodeInfo): ScreenNode {
        val budget = intArrayOf(MAX_NODES)
        return convert(root, 0, budget, Rect())
    }

    private fun convert(node: AccessibilityNodeInfo, depth: Int, budget: IntArray, rect: Rect): ScreenNode {
        budget[0]--
        val children = ArrayList<ScreenNode>(node.childCount)
        if (depth < MAX_DEPTH) {
            for (i in 0 until node.childCount) {
                if (budget[0] <= 0) break
                val child = node.getChild(i) ?: continue
                children += convert(child, depth + 1, budget, rect)
            }
        }
        // Le Rect est partagé : on lit les bornes après avoir parcouru les enfants.
        node.getBoundsInScreen(rect)
        return ScreenNode(
            className = node.className?.toString(),
            viewId = node.viewIdResourceName,
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            hint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) node.hintText?.toString() else null,
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            flags = flagsOf(node),
            children = children,
        )
    }

    private fun flagsOf(node: AccessibilityNodeInfo): Set<NodeFlag> {
        val flags = HashSet<NodeFlag>()
        if (node.isClickable) flags += NodeFlag.CLICKABLE
        if (node.isLongClickable) flags += NodeFlag.LONG_CLICKABLE
        if (node.isScrollable) flags += NodeFlag.SCROLLABLE
        if (node.isSelected) flags += NodeFlag.SELECTED
        if (node.isChecked) flags += NodeFlag.CHECKED
        if (node.isFocused) flags += NodeFlag.FOCUSED
        if (node.isEditable) flags += NodeFlag.EDITABLE
        if (node.isVisibleToUser) flags += NodeFlag.VISIBLE
        return flags
    }
}
