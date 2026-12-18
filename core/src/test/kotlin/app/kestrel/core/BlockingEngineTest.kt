package app.kestrel.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BlockingEngineTest {
    private fun engine() = BlockingEngine(Fixtures.config)

    private fun BlockingEngine.on(screen: String, now: Long, window: String = "InstagramMainActivity"): Decision? {
        onWindowChanged(window)
        return evaluate(Fixtures.screen(screen), now)
    }

    // --- Écrans autorisés : aucune action -----------------------------------------------------

    @Test
    fun `aucun blocage sur les écrans autorisés`() {
        val allowed = mapOf(
            "fil_haut" to "InstagramMainActivity",
            "recherche_saisie" to "InstagramMainActivity",
            "mp_conversation" to "ModalActivity",
            "mp_reel_ouvert" to "TransparentModalActivity",
            "fil_reel_suivi" to "InstagramMainActivity",
            "fil_reel_ouvert" to "InstagramMainActivity",
            "profil_reel_ouvert" to "InstagramMainActivity",
            "fil_carrousel_suggeres" to "InstagramMainActivity",
            "menu_titre_fil" to "InstagramMainActivity",
            "fil_suivis_haut" to "InstagramMainActivity",
            "fil_carrousel_suggeres_en" to "InstagramMainActivity",
        )
        for ((screen, window) in allowed) {
            assertNull(engine().on(screen, 10_000, window), "blocage inattendu sur $screen")
        }
    }

    // --- F1 -------------------------------------------------------------------------------------

    @Test
    fun `F1 - l'onglet Reels renvoie vers l'accueil`() {
        val d = engine().on("onglet_reels", 10_000)
        assertEquals(Rule.F1, d?.rule)
        assertEquals(Action.Click("tab_home"), d?.action)
    }

    // --- F2 -------------------------------------------------------------------------------------

    @Test
    fun `F2 - en arrivant sur la grille Explorer, la recherche de comptes s'ouvre`() {
        val e = engine()
        assertNull(e.on("fil_haut", 9_000))
        val d = e.on("explorer_grille", 10_000)
        assertEquals(Rule.F2, d?.rule)
        assertEquals(Action.Click("search_bar"), d?.action)
    }

    @Test
    fun `F2 - en revenant de la recherche vers la grille, direction l'accueil`() {
        val e = engine()
        assertEquals(Action.Click("search_bar"), e.on("explorer_grille", 10_000)?.action)
        // L'écran de recherche, statique, peut ne jamais être évalué : seul compte le délai.
        val d = e.on("explorer_grille", 15_000)
        assertEquals(Rule.F2, d?.rule)
        assertEquals(Action.Click("tab_home"), d?.action)
    }

    @Test
    fun `F2 - la loupe rouvre la recherche à chaque fois, et le retour mène toujours à l'accueil`() {
        val e = engine()
        repeat(3) { round ->
            val t = 10_000L + round * 10_000
            assertEquals(Action.Click("search_bar"), e.on("explorer_grille", t)?.action, "tour $round : loupe")
            assertNull(e.on("recherche_saisie", t + 2_000))
            assertEquals(Action.Click("tab_home"), e.on("explorer_grille", t + 5_000)?.action, "tour $round : retour")
        }
    }

    @Test
    fun `F2 - si la recherche ne s'est pas ouverte, le clic est retenté au lieu de renvoyer à l'accueil`() {
        val e = engine()
        e.on("explorer_grille", 10_000)
        assertEquals(Action.Click("search_bar"), e.on("explorer_grille", 10_800)?.action)
    }

    @Test
    fun `F2 - passer par le fil d'accueil efface l'ouverture précédente`() {
        val e = engine()
        e.on("explorer_grille", 10_000)
        assertNull(e.on("fil_haut", 15_000))
        assertEquals(Action.Click("search_bar"), e.on("explorer_grille", 20_000)?.action)
    }

    // --- F6b ------------------------------------------------------------------------------------

    @Test
    fun `F6b - un reel ouvert depuis le carrousel est refermé avant lecture`() {
        val e = engine()
        assertNull(e.on("fil_carrousel_suggeres", 10_000))
        e.onClicked(listOf(Fixtures.node("preview_container")), now = 10_500)
        val d = e.on("carrousel_reel_ouvert", 10_900, window = "ModalActivity")
        assertEquals(Rule.F6B, d?.rule)
        assertEquals(Action.Back, d?.action)
    }

    @Test
    fun `F6b - signal de secours, sans clic reçu - carrousel vu puis fenêtre des suggestions`() {
        val e = engine()
        e.on("fil_carrousel_suggeres", 10_000)
        assertEquals(Rule.F6B, e.on("carrousel_reel_ouvert", 11_000, window = "ModalActivity")?.rule)
    }

    @Test
    fun `F6b - signal de secours après une longue pause devant le carrousel (T9 en anglais)`() {
        val e = engine()
        e.on("fil_carrousel_suggeres", 10_000)
        // Aucun événement pendant 30 s, puis tap non identifié par Android.
        assertEquals(Rule.F6B, e.on("carrousel_reel_ouvert", 40_000, window = "ModalActivity")?.rule)
    }

    @Test
    fun `F6b - carrousel Suggested reels d'Instagram en anglais (F8)`() {
        val e = engine()
        assertNull(e.on("fil_carrousel_suggeres_en", 10_000))
        assertEquals(Rule.F6B, e.on("carrousel_reel_ouvert", 25_000, window = "ModalActivity")?.rule)
    }

    @Test
    fun `F6b - le carrousel quitté pour un autre écran à onglets ne compte plus`() {
        val e = engine()
        e.on("fil_carrousel_suggeres", 10_000)
        e.on("fil_haut", 11_000)
        assertNull(e.on("carrousel_reel_ouvert", 12_000, window = "ModalActivity"))
    }

    @Test
    fun `F6b - un reel du fil ouvert après être passé devant le carrousel reste autorisé`() {
        val e = engine()
        e.on("fil_carrousel_suggeres", 10_000)
        // Le reel d'un compte suivi s'ouvre dans la fenêtre principale.
        assertNull(e.on("fil_reel_ouvert", 11_000, window = "InstagramMainActivity"))
    }

    @Test
    fun `F6b - un reel de MP reste autorisé`() {
        val e = engine()
        e.on("mp_conversation", 10_000, window = "ModalActivity")
        assertNull(e.on("mp_reel_ouvert", 11_000, window = "ModalActivity"))
    }

    @Test
    fun `F6b - si Retour n'a pas suffi, le moteur réessaie après le délai de garde`() {
        val e = engine()
        e.onClicked(listOf(Fixtures.node("preview_container")), now = 10_000)
        assertEquals(Action.Back, e.on("carrousel_reel_ouvert", 10_100, window = "ModalActivity")?.action)
        assertNull(e.on("carrousel_reel_ouvert", 10_300, window = "ModalActivity"))
        assertEquals(Action.Back, e.on("carrousel_reel_ouvert", 10_900, window = "ModalActivity")?.action)
    }

    @Test
    fun `F6b coupée - un reel suggéré se lit, un seul`() {
        val e = engine().apply { f6bEnabled = false }
        e.onClicked(listOf(Fixtures.node("preview_container", visible = false)), 9_900)
        assertNull(e.on("carrousel_reel_ouvert", 10_000, window = "ModalActivity"))
        e.onScrolled(Fixtures.node("clips_viewer_view_pager"), index = 1, deltaY = 1_200, now = 12_000)
        assertEquals(Rule.F3, e.on("carrousel_reel_ouvert", 12_050, window = "ModalActivity")?.rule)
    }

    // --- F3 à F5 : un seul reel par entrée -----------------------------------------------------

    private val pager = Fixtures.node("clips_viewer_view_pager")

    @Test
    fun `F3 - le reel ouvert se lit, interactions comprises`() {
        val e = engine()
        assertNull(e.on("fil_reel_ouvert", 10_000))
        e.onScrolled(pager, index = 0, deltaY = 0, now = 10_100) // ouverture
        e.onScrolled(pager, index = 0, deltaY = 13, now = 12_000) // frémissement
        // Mettre en pause, liker, ouvrir les commentaires : le reel reste le même.
        for (t in 13_000L..20_000L step 1_000) assertNull(e.on("fil_reel_ouvert", t))
    }

    @Test
    fun `F3 - swiper vers le reel suivant ramène à l'écran d'origine`() {
        val e = engine()
        e.on("fil_reel_ouvert", 10_000)
        e.onScrolled(pager, index = 0, deltaY = 0, now = 10_100)
        e.onScrolled(pager, index = 0, deltaY = 1_101, now = 12_000)
        val d = e.on("fil_reel_ouvert", 12_050)
        assertEquals(Rule.F3, d?.rule)
        assertEquals(Action.Back, d?.action)
        assertEquals(true, d?.counted)
    }

    @Test
    fun `F3 - changement de position dans le lecteur, même sans déplacement connu`() {
        val e = engine()
        e.on("profil_reel_ouvert", 10_000)
        e.onScrolled(pager, index = 2, deltaY = null, now = 10_100)
        e.onScrolled(pager, index = 3, deltaY = null, now = 12_000)
        assertEquals(Rule.F3, e.on("profil_reel_ouvert", 12_050)?.rule)
    }

    @Test
    fun `F3 - changement d'auteur, même sans événement de défilement`() {
        val e = engine()
        assertNull(e.evaluate(Fixtures.screenWithAuthor("fil_reel_ouvert", "alice"), 10_000))
        val d = e.evaluate(Fixtures.screenWithAuthor("fil_reel_ouvert", "bob"), 11_000)
        assertEquals(Rule.F3, d?.rule)
    }

    @Test
    fun `F4 - un reel de MP se lit, le swipe ramène à la conversation`() {
        val e = engine()
        e.on("mp_conversation", 9_000, window = "ModalActivity")
        assertNull(e.on("mp_reel_ouvert", 10_000, window = "TransparentModalActivity"))
        e.onScrolled(pager, index = 0, deltaY = 0, now = 10_100)
        e.onScrolled(pager, index = 1, deltaY = 980, now = 15_000)
        assertEquals(Action.Back, e.on("mp_reel_ouvert", 15_050, window = "TransparentModalActivity")?.action)
    }

    @Test
    fun `F4 - deux reels du même MP se lisent l'un après l'autre en repassant par la conversation`() {
        val e = engine()
        assertNull(e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "alice"), 10_000))
        assertNull(e.on("mp_conversation", 20_000, window = "ModalActivity"))
        assertNull(e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "bob"), 21_000))
    }

    @Test
    fun `F4 - un 2e reel ouvert juste après un blocage est une nouvelle entrée`() {
        val e = engine()
        e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "alice"), 10_000)
        e.onScrolled(pager, index = 1, deltaY = 1_200, now = 11_000)
        assertEquals(Rule.F3, e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "bob"), 11_050)?.rule)
        // Pendant le délai de garde : retour à la conversation puis tap sur un autre reel.
        assertNull(e.on("mp_conversation", 11_300, window = "ModalActivity"))
        assertNull(e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "carol"), 11_500))
        assertNull(e.evaluate(Fixtures.screenWithAuthor("mp_reel_ouvert", "carol"), 13_000))
    }

    @Test
    fun `F5 - le profil de l'auteur s'ouvre, et revenir au reel reste autorisé`() {
        val e = engine()
        assertNull(e.evaluate(Fixtures.screenWithAuthor("fil_reel_ouvert", "alice"), 10_000))
        assertNull(e.on("fil_haut", 11_000)) // profil de l'auteur : hors du lecteur
        assertNull(e.evaluate(Fixtures.screenWithAuthor("fil_reel_ouvert", "alice"), 12_000))
    }

    @Test
    fun `F3 - si Retour ne ferme pas le lecteur, le moteur insiste sans recompter`() {
        val e = engine()
        e.on("fil_reel_ouvert", 10_000)
        e.onScrolled(pager, index = 1, deltaY = 1_500, now = 10_500)
        assertEquals(true, e.on("fil_reel_ouvert", 10_550)?.counted)
        val again = e.on("fil_reel_ouvert", 10_550 + BlockingEngine.COOLDOWN_MS)
        assertEquals(Rule.F3, again?.rule)
        assertEquals(false, again?.counted)
    }

    @Test
    fun `F1 garde la priorité dans l'onglet Reels`() {
        val e = engine()
        e.onScrolled(pager, index = 1, deltaY = 1_500, now = 9_000)
        assertEquals(Rule.F1, e.on("onglet_reels", 10_000)?.rule)
    }

    // --- Délai de garde ---------------------------------------------------------------------

    @Test
    fun `après une action, le moteur attend avant d'agir à nouveau`() {
        val e = engine()
        e.on("onglet_reels", 10_000)
        assertNull(e.on("onglet_reels", 10_000 + BlockingEngine.COOLDOWN_MS - 1))
        assertEquals(Rule.F1, e.on("onglet_reels", 10_000 + BlockingEngine.COOLDOWN_MS)?.rule)
    }

    @Test
    fun `tous les écrans enregistrés se relisent`() {
        for (name in Fixtures.ALL) Fixtures.dump(name)
    }
}
