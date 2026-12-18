package app.kestrel.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A4 sur les pages des Réglages capturées sur le téléphone (Samsung, One UI, Android 17). */
class SettingsGuardTest {
    private val guard = SettingsGuard(Fixtures.config)

    @Test
    fun `page d'accessibilité de Kestrel protégée`() {
        assertEquals("page d'accessibilité de Kestrel", guard.check(Fixtures.screen("reglages_kestrel_accessibilite")))
    }

    @Test
    fun `page Infos de l'appli de Kestrel protégée`() {
        assertEquals("page « Infos de l'appli » de Kestrel", guard.check(Fixtures.screen("reglages_kestrel_infos")))
    }

    @Test
    fun `la liste des applications d'accessibilité reste libre`() {
        assertNull(guard.check(Fixtures.screen("reglages_liste_accessibilite")))
    }

    @Test
    fun `aucun écran Instagram n'est pris pour une page des Réglages`() {
        for (name in Fixtures.ALL) assertNull(guard.check(Fixtures.screen(name)), name)
    }

    @Test
    fun `secours - page d'accessibilité reconnue par son raccourci si la description est hors écran`() {
        val root = Fixtures.dump("reglages_kestrel_accessibilite").root
        fun strip(n: ScreenNode): ScreenNode = n.copy(
            children = n.children.filterNot { it.text?.startsWith("Kestrel observe") == true }.map(::strip),
        )
        assertNotNull(guard.check(TreeScreen(strip(root))))
    }
}
