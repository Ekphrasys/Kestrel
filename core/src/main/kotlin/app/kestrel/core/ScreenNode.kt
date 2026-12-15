package app.kestrel.core

/** Rectangle à l'écran, en pixels. */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top

    companion object {
        val EMPTY = Bounds(0, 0, 0, 0)
    }
}

/** Propriétés booléennes d'un nœud ; [token] est le mot utilisé dans les fichiers de dump. */
enum class NodeFlag(val token: String) {
    CLICKABLE("clickable"),
    LONG_CLICKABLE("longClickable"),
    SCROLLABLE("scrollable"),
    SELECTED("selected"),
    CHECKED("checked"),
    FOCUSED("focused"),
    EDITABLE("editable"),
    VISIBLE("visible");

    companion object {
        private val byToken = entries.associateBy { it.token }
        fun fromToken(token: String): NodeFlag? = byToken[token]
    }
}

/**
 * Copie figée d'un nœud de l'arbre d'accessibilité, indépendante d'Android.
 *
 * Le service convertit l'arbre réel en [ScreenNode] ; la logique de décision et les tests
 * unitaires ne manipulent que cette forme, ce qui permet de rejouer des écrans enregistrés.
 */
data class ScreenNode(
    val className: String? = null,
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val hint: String? = null,
    val bounds: Bounds = Bounds.EMPTY,
    val flags: Set<NodeFlag> = emptySet(),
    val children: List<ScreenNode> = emptyList(),
) {
    fun has(flag: NodeFlag): Boolean = flag in flags

    /** Ce nœud puis tous ses descendants, en profondeur d'abord. */
    fun walk(): Sequence<ScreenNode> = sequence {
        val stack = ArrayDeque<ScreenNode>()
        stack.addLast(this@ScreenNode)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            yield(node)
            for (i in node.children.indices.reversed()) stack.addLast(node.children[i])
        }
    }

    /** Libellé lisible : description d'accessibilité, sinon texte. */
    val label: String?
        get() = contentDescription?.takeIf { it.isNotBlank() } ?: text?.takeIf { it.isNotBlank() }
}
