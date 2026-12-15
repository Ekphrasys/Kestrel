package app.kestrel.core

/** Un dump : des métadonnées (version d'Instagram, langue…) et l'arbre de l'écran. */
data class ScreenDump(val header: Map<String, String>, val root: ScreenNode)

/**
 * Format texte des dumps d'écran, lisible à l'œil et relu par les tests unitaires.
 *
 * ```
 * # kestrel-dump 1
 * # instagram: 412.0.0.35.87
 * cls=android.widget.FrameLayout bounds=0,0,1080,2400 flags=visible
 *   cls=android.widget.ImageView id="com.instagram.android:id/tab_icon" desc="Reels" flags=clickable,selected,visible
 * ```
 *
 * Une ligne par nœud ; deux espaces d'indentation par niveau. Les valeurs entre guillemets
 * échappent `\`, `"`, les retours à la ligne et les tabulations.
 */
object DumpFormat {
    const val VERSION = "1"
    private const val INDENT = "  "

    fun write(dump: ScreenDump): String = buildString {
        append("# kestrel-dump ").append(VERSION).append('\n')
        for ((key, value) in dump.header) {
            append("# ").append(key).append(": ").append(value.replace('\n', ' ')).append('\n')
        }
        writeNode(dump.root, 0)
    }

    private fun StringBuilder.writeNode(node: ScreenNode, depth: Int) {
        repeat(depth) { append(INDENT) }
        append("cls=").append(node.className ?: "?")
        node.viewId?.let { append(" id=").append(quote(it)) }
        node.text?.let { append(" text=").append(quote(it)) }
        node.contentDescription?.let { append(" desc=").append(quote(it)) }
        node.hint?.let { append(" hint=").append(quote(it)) }
        with(node.bounds) { append(" bounds=").append("$left,$top,$right,$bottom") }
        if (node.flags.isNotEmpty()) {
            append(" flags=").append(NodeFlag.entries.filter { it in node.flags }.joinToString(",") { it.token })
        }
        append('\n')
        for (child in node.children) writeNode(child, depth + 1)
    }

    fun parse(text: String): ScreenDump {
        val header = linkedMapOf<String, String>()
        // Pile des nœuds en cours de construction, indexée par profondeur.
        val stack = ArrayList<Builder>()
        var root: Builder? = null

        for ((index, rawLine) in text.lineSequence().withIndex()) {
            if (rawLine.isBlank()) continue
            if (rawLine.startsWith("#")) {
                val content = rawLine.removePrefix("#").trim()
                val sep = content.indexOf(": ")
                if (sep > 0) header[content.substring(0, sep)] = content.substring(sep + 2)
                continue
            }
            val spaces = rawLine.length - rawLine.trimStart(' ').length
            require(spaces % INDENT.length == 0) { "Ligne ${index + 1} : indentation impaire" }
            val depth = spaces / INDENT.length
            val node = parseNode(rawLine.substring(spaces), index + 1)

            if (depth == 0) {
                require(root == null) { "Ligne ${index + 1} : deuxième racine" }
                root = node
            } else {
                require(depth <= stack.size) { "Ligne ${index + 1} : saut d'indentation" }
                stack[depth - 1].children += node
            }
            while (stack.size > depth) stack.removeAt(stack.size - 1)
            stack += node
        }
        return ScreenDump(header, requireNotNull(root) { "Dump vide" }.build())
    }

    private class Builder(
        val className: String?,
        val viewId: String?,
        val text: String?,
        val contentDescription: String?,
        val hint: String?,
        val bounds: Bounds,
        val flags: Set<NodeFlag>,
    ) {
        val children = mutableListOf<Builder>()
        fun build(): ScreenNode =
            ScreenNode(className, viewId, text, contentDescription, hint, bounds, flags, children.map { it.build() })
    }

    private fun parseNode(line: String, lineNumber: Int): Builder {
        val fields = HashMap<String, String>()
        var i = 0
        while (i < line.length) {
            while (i < line.length && line[i] == ' ') i++
            if (i >= line.length) break
            val eq = line.indexOf('=', i)
            require(eq > i) { "Ligne $lineNumber : champ invalide à la colonne ${i + 1}" }
            val key = line.substring(i, eq)
            i = eq + 1
            if (i < line.length && line[i] == '"') {
                val value = StringBuilder()
                i++
                while (true) {
                    require(i < line.length) { "Ligne $lineNumber : guillemet non fermé" }
                    val c = line[i++]
                    when (c) {
                        '"' -> break
                        '\\' -> {
                            require(i < line.length) { "Ligne $lineNumber : échappement incomplet" }
                            when (val e = line[i++]) {
                                'n' -> value.append('\n')
                                't' -> value.append('\t')
                                'r' -> value.append('\r')
                                else -> value.append(e)
                            }
                        }
                        else -> value.append(c)
                    }
                }
                fields[key] = value.toString()
            } else {
                val end = line.indexOf(' ', i).let { if (it < 0) line.length else it }
                fields[key] = line.substring(i, end)
                i = end
            }
        }
        val bounds = fields["bounds"]?.split(',')?.map { it.trim().toInt() }?.let {
            require(it.size == 4) { "Ligne $lineNumber : bounds invalides" }
            Bounds(it[0], it[1], it[2], it[3])
        } ?: Bounds.EMPTY
        val flags = fields["flags"]?.split(',')?.mapNotNull { NodeFlag.fromToken(it.trim()) }?.toSet() ?: emptySet()
        return Builder(
            className = fields["cls"]?.takeIf { it != "?" },
            viewId = fields["id"],
            text = fields["text"],
            contentDescription = fields["desc"],
            hint = fields["hint"],
            bounds = bounds,
            flags = flags,
        )
    }

    private fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (c in value) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\t' -> append("\\t")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
        append('"')
    }
}
