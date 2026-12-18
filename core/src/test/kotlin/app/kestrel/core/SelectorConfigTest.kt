package app.kestrel.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SelectorConfigTest {
    private val config = Fixtures.config

    @Test
    fun `le fichier embarqué se charge et le moteur y trouve tous ses repères`() {
        assertEquals(Kestrel.INSTAGRAM_PACKAGE, config.packageName)
        BlockingEngine(config) // échoue si un repère utilisé manque
        assertTrue("ModalActivity" in config.suggestedViewerWindows)
    }

    @Test
    fun `chaque repère utilisé pour cliquer trouve sa cible sur l'écran concerné`() {
        val cases = mapOf(
            "tab_home" to "onglet_reels",
            "search_bar" to "explorer_grille",
        )
        for ((group, screen) in cases) {
            assertTrue(Fixtures.screen(screen).has(config.group(group)), "$group introuvable sur $screen")
        }
    }

    @Test
    fun `l'onglet du haut « Reels » du lecteur n'est pas pris pour l'onglet du bas`() {
        // Le lecteur ouvert depuis le fil a un onglet « Reels » sélectionné en haut (LinearLayout).
        val fallback = config.group("tab_reels_selected").drop(1)
        assertTrue(!Fixtures.screen("fil_reel_ouvert").has(fallback))
        assertTrue(Fixtures.screen("onglet_reels").has(fallback))
    }

    @Test
    fun `les secours ne sont pas essayés quand le repère principal existe`() {
        // Sur le fil, clips_tab existe mais n'est pas sélectionné : réponse « non » sans secours.
        val screen = object : Screen by Fixtures.screen("fil_haut") {
            val tried = mutableListOf<Selector>()
            override fun find(selector: Selector) = Fixtures.screen("fil_haut").find(selector).also { tried += selector }
        }
        assertTrue(!screen.has(config.group("tab_reels_selected")))
        assertEquals(1, screen.tried.size)
    }

    @Test
    fun `un champ inconnu ou un sélecteur sans id ni libellé est refusé`() {
        assertFailsWith<IllegalArgumentException> {
            SelectorConfig.parse("""{"selectors": {"x": [{"idd": "a"}]}}""")
        }
        assertFailsWith<IllegalArgumentException> {
            SelectorConfig.parse("""{"selectors": {"x": [{"class": "Button"}]}}""")
        }
    }
}
