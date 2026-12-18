package app.kestrel.core

/**
 * Écrans Instagram enregistrés avec le mode debug puis anonymisés
 * (`src/test/resources/screens/`).
 */
object Fixtures {
    val config: SelectorConfig by lazy { SelectorConfig.loadEmbedded() }

    fun dump(name: String): ScreenDump {
        val stream = requireNotNull(Fixtures::class.java.getResourceAsStream("/screens/$name.txt")) {
            "Écran enregistré introuvable : $name"
        }
        return DumpFormat.parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
    }

    fun screen(name: String): Screen = TreeScreen(dump(name).root)

    /** Nœud isolé, tel que le service le reçoit avec un événement de clic ou de défilement. */
    fun node(id: String, visible: Boolean = true) = ScreenNode(
        viewId = if (':' in id) id else "${Kestrel.INSTAGRAM_PACKAGE}:id/$id",
        flags = if (visible) setOf(NodeFlag.VISIBLE) else emptySet(),
    )

    val ALL = listOf(
        "onglet_reels", "fil_haut", "explorer_grille", "recherche_saisie", "mp_conversation",
        "mp_reel_ouvert", "fil_reel_suivi", "fil_reel_ouvert", "profil_reel_ouvert",
        "fil_carrousel_suggeres", "carrousel_reel_ouvert", "menu_titre_fil", "fil_suivis_haut",
    )
}
