package app.kestrel.core

/**
 * Repère d'une vue à l'écran. Tous les critères renseignés doivent correspondre.
 *
 * - [id] : identifiant de vue ; sans « : », le paquet surveillé est ajouté
 *   (`clips_tab` → `com.instagram.android:id/clips_tab`).
 * - [text], [desc], [label] : libellés acceptés (FR, EN…) pour le texte, la description,
 *   ou l'un des deux ; comparaison sans casse, selon [match].
 * - [className] : fin du nom de classe (`FrameLayout` accepte `android.widget.FrameLayout`).
 * - [flags] : états exigés (sélectionné, modifiable…).
 * - [visible] : si vrai (par défaut), la vue doit être visible à l'écran.
 */
data class Selector(
    val id: String? = null,
    val text: List<String> = emptyList(),
    val desc: List<String> = emptyList(),
    val label: List<String> = emptyList(),
    val match: Match = Match.EXACT,
    val className: String? = null,
    val flags: Set<NodeFlag> = emptySet(),
    val visible: Boolean = true,
) {
    enum class Match { EXACT, PREFIX, CONTAINS }

    /** Libellés utilisables pour une recherche par texte (côté Android). */
    val searchLabels: List<String> get() = text + desc + label

    fun fullId(packageName: String): String? = id?.let { if (':' in it) it else "$packageName:id/$it" }

    fun matches(node: ScreenNode, packageName: String): Boolean {
        if (id != null && node.viewId != fullId(packageName)) return false
        if (visible && !node.has(NodeFlag.VISIBLE)) return false
        if (!node.flags.containsAll(flags)) return false
        if (className != null && node.className?.endsWith(className) != true) return false
        if (text.isNotEmpty() && !matchesAny(node.text, text)) return false
        if (desc.isNotEmpty() && !matchesAny(node.contentDescription, desc)) return false
        if (label.isNotEmpty() && !matchesAny(node.text, label) && !matchesAny(node.contentDescription, label)) {
            return false
        }
        return true
    }

    private fun matchesAny(value: String?, candidates: List<String>): Boolean {
        val v = value?.trim() ?: return false
        return candidates.any { c ->
            when (match) {
                Match.EXACT -> v.equals(c, ignoreCase = true)
                Match.PREFIX -> v.startsWith(c, ignoreCase = true)
                Match.CONTAINS -> v.contains(c, ignoreCase = true)
            }
        }
    }
}

/**
 * Contenu de `selectors.json` : pour chaque repère nommé, une liste de sélecteurs de secours
 * essayés dans l'ordre (le premier qui trouve quelque chose l'emporte).
 */
data class SelectorConfig(
    val packageName: String,
    val instagramVersion: String,
    val groups: Map<String, List<Selector>>,
    /** Noms courts des fenêtres où s'ouvre le lecteur d'un reel suggéré (F6b). */
    val suggestedViewerWindows: Set<String>,
) {
    fun group(name: String): List<Selector> =
        groups[name] ?: throw IllegalArgumentException("Repère inconnu dans selectors.json : $name")

    companion object {
        const val RESOURCE = "/selectors.json"

        /** Charge le fichier embarqué (ressource Java, lisible sur Android comme en test). */
        fun loadEmbedded(): SelectorConfig {
            val stream = requireNotNull(SelectorConfig::class.java.getResourceAsStream(RESOURCE)) {
                "$RESOURCE introuvable"
            }
            return parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }

        fun parse(json: String): SelectorConfig {
            val root = Json.parse(json) as? Map<*, *> ?: error("selectors.json : objet attendu")
            val groups = (root["selectors"] as? Map<*, *> ?: error("selectors.json : « selectors » manquant"))
                .map { (name, list) ->
                    val selectors = (list as? List<*> ?: error("$name : liste attendue")).map { item ->
                        parseSelector(name.toString(), item as? Map<*, *> ?: error("$name : objet attendu"))
                    }
                    require(selectors.isNotEmpty()) { "$name : aucun sélecteur" }
                    name.toString() to selectors
                }.toMap()
            val windows = (root["windows"] as? Map<*, *>)?.get("suggested_viewer") as? List<*> ?: emptyList<Any>()
            return SelectorConfig(
                packageName = root["package"] as? String ?: Kestrel.INSTAGRAM_PACKAGE,
                instagramVersion = root["instagram_version"] as? String ?: "?",
                groups = groups,
                suggestedViewerWindows = windows.map { it.toString() }.toSet(),
            )
        }

        private fun parseSelector(group: String, m: Map<*, *>): Selector {
            val known = setOf("id", "text", "desc", "label", "match", "class", "flags", "visible", "note")
            val unknown = m.keys.map { it.toString() }.filter { it !in known }
            require(unknown.isEmpty()) { "$group : champ(s) inconnu(s) $unknown" }
            fun strings(key: String): List<String> = when (val v = m[key]) {
                null -> emptyList()
                is String -> listOf(v)
                is List<*> -> v.map { it.toString() }
                else -> error("$group.$key : texte ou liste attendu")
            }
            val selector = Selector(
                id = m["id"] as? String,
                text = strings("text"),
                desc = strings("desc"),
                label = strings("label"),
                match = (m["match"] as? String)?.let { Selector.Match.valueOf(it.uppercase()) } ?: Selector.Match.EXACT,
                className = m["class"] as? String,
                flags = strings("flags").map {
                    NodeFlag.fromToken(it) ?: error("$group : état inconnu « $it »")
                }.toSet(),
                visible = m["visible"] as? Boolean ?: true,
            )
            // Côté Android, une vue se cherche par identifiant ou par libellé : il en faut au moins un.
            require(selector.id != null || selector.searchLabels.isNotEmpty()) {
                "$group : chaque sélecteur doit avoir un « id » ou un libellé"
            }
            return selector
        }
    }
}
