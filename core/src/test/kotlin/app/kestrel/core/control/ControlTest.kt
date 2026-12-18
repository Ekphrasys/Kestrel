package app.kestrel.core.control

import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CountdownTest {
    @Test
    fun `décompte le temps monotone écoulé`() {
        val c = Countdown.start(10_000, ClockReading(1, 1_000)).advance(ClockReading(1, 4_000))
        assertEquals(7_000, c.remainingMs)
        assertEquals(0, c.advance(ClockReading(1, 20_000)).remainingMs)
        assertTrue(c.advance(ClockReading(1, 20_000)).done)
    }

    @Test
    fun `après un redémarrage, seul le temps depuis le démarrage compte (téléphone éteint = pause)`() {
        val before = Countdown.start(3_600_000, ClockReading(1, 50_000)).advance(ClockReading(1, 650_000))
        assertEquals(3_000_000, before.remainingMs)
        // Redémarrage : nouveau numéro de démarrage, horloge repartie de zéro.
        val after = before.advance(ClockReading(2, 120_000))
        assertEquals(2_880_000, after.remainingMs)
    }

    @Test
    fun `une horloge qui recule est traitée comme un redémarrage, jamais comme un gain`() {
        val c = Countdown.start(100_000, ClockReading(-1, 500_000))
        assertEquals(90_000, c.advance(ClockReading(-1, 10_000)).remainingMs)
    }
}

class FreeScheduleTest {
    private val sunday20to22 = WeeklySlot(DayOfWeek.SUNDAY, 20 * 60, 22 * 60)
    private val schedule = FreeSchedule(listOf(sunday20to22))

    // Le 20/12/2026 est un dimanche.
    private fun sunday(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 20, h, m)

    @Test
    fun `une plage est libre de son début à sa fin exclue`() {
        assertFalse(schedule.isFree(sunday(19, 59)))
        assertTrue(schedule.isFree(sunday(20, 0)))
        assertTrue(schedule.isFree(sunday(21, 59)))
        assertFalse(schedule.isFree(sunday(22, 0)))
        assertFalse(schedule.isFree(sunday(20).minusDays(1)))
    }

    @Test
    fun `ajouter ou allonger affaiblit, supprimer ou raccourcir non`() {
        val longer = FreeSchedule(listOf(WeeklySlot(DayOfWeek.SUNDAY, 19 * 60, 22 * 60)))
        val shorter = FreeSchedule(listOf(WeeklySlot(DayOfWeek.SUNDAY, 20 * 60, 21 * 60)))
        val added = FreeSchedule(listOf(sunday20to22, WeeklySlot(DayOfWeek.MONDAY, 0, 60)))
        assertTrue(schedule.isWeakenedBy(longer))
        assertTrue(schedule.isWeakenedBy(added))
        assertFalse(schedule.isWeakenedBy(shorter))
        assertFalse(schedule.isWeakenedBy(FreeSchedule()))
        assertFalse(schedule.isWeakenedBy(schedule))
    }

    @Test
    fun `prochain changement - début puis fin de plage`() {
        assertEquals(sunday(20), schedule.nextChange(sunday(18, 30)))
        assertEquals(sunday(22), schedule.nextChange(sunday(20, 10)))
        assertEquals(sunday(20).plusDays(7), schedule.nextChange(sunday(23)))
        assertNull(FreeSchedule().nextChange(sunday(12)))
    }
}

class ControlTest {
    private val t0 = ClockReading(1, 0)
    private fun at(ms: Long) = ClockReading(1, ms)
    private val hour = ControlSettings.HOUR_MS
    private val active = ControlState(ControlSettings(onboardingDone = true))

    @Test
    fun `A1 - demander la désactivation lance le délai, le blocage reste actif`() {
        val r = Control.request(active, Change.Disable, t0)
        assertIs<RequestResult.Delayed>(r)
        val s = Control.tick(r.state, at(23 * hour))
        assertEquals(Mode.Active, s.mode)
        assertTrue(Control.blockingActive(s, LocalDateTime.of(2026, 12, 21, 12, 0)))
        assertNotNull(s.pending)
    }

    @Test
    fun `A1 et A2 - à l'échéance, choix entre pause de 15 min et désactivation`() {
        val delayed = Control.request(active, Change.Disable, t0).state
        val due = Control.tick(delayed, at(24 * hour))
        assertEquals(Mode.AwaitingChoice, due.mode)
        assertNull(due.pending)

        val paused = Control.choosePause(due, at(24 * hour))
        assertIs<Mode.Paused>(paused.mode)
        assertFalse(Control.blockingActive(paused, LocalDateTime.now()))
        assertEquals(Mode.Active, Control.tick(paused, at(24 * hour + Control.PAUSE_MS)).mode)

        val disabled = Control.chooseDisable(due)
        assertEquals(Mode.Disabled, disabled.mode)
        assertEquals(Mode.Active, Control.reactivate(disabled).mode)
    }

    @Test
    fun `A1 - la demande peut être annulée`() {
        val delayed = Control.request(active, Change.Disable, t0).state
        val cancelled = Control.cancelPending(delayed)
        assertNull(cancelled.pending)
        assertEquals(Mode.Active, Control.tick(cancelled, at(48 * hour)).mode)
    }

    @Test
    fun `A3 - changer l'heure du téléphone ne raccourcit pas le délai`() {
        // Le compte à rebours ne lit que l'horloge monotone : l'heure murale n'intervient pas.
        val delayed = Control.request(active, Change.Disable, t0).state
        val s = Control.tick(delayed, at(hour))
        assertEquals(23 * hour, s.pending!!.countdown.remainingMs)
    }

    private val sun20to22 = WeeklySlot(DayOfWeek.SUNDAY, 20 * 60, 22 * 60)
    private fun withSlots(vararg slots: WeeklySlot) =
        active.copy(settings = active.settings.copy(schedule = FreeSchedule(slots.toList())))

    @Test
    fun `F10 - ajouter une plage passe par le délai, en supprimer une est immédiat`() {
        val add = Control.request(active, Change.ReplaceSlot(null, sun20to22), t0)
        assertIs<RequestResult.Delayed>(add)
        val withSlot = Control.tick(add.state, at(24 * hour))
        assertEquals(listOf(sun20to22), withSlot.settings.schedule.slots)

        val remove = Control.request(withSlot, Change.ReplaceSlot(sun20to22, null), at(25 * hour))
        assertIs<RequestResult.Applied>(remove)
        assertTrue(remove.state.settings.schedule.slots.isEmpty())
    }

    @Test
    fun `F10 - allonger passe par le délai, raccourcir est immédiat`() {
        val s = withSlots(sun20to22)
        val longer = WeeklySlot(DayOfWeek.SUNDAY, 19 * 60, 22 * 60)
        val lengthen = Control.request(s, Change.ReplaceSlot(sun20to22, longer), t0)
        assertIs<RequestResult.Delayed>(lengthen)
        assertEquals(listOf(longer), Control.tick(lengthen.state, at(24 * hour)).settings.schedule.slots)

        val shorter = WeeklySlot(DayOfWeek.SUNDAY, 20 * 60, 21 * 60)
        val shorten = Control.request(s, Change.ReplaceSlot(sun20to22, shorter), t0)
        assertIs<RequestResult.Applied>(shorten)
        assertEquals(listOf(shorter), shorten.state.settings.schedule.slots)
    }

    @Test
    fun `F10 - une plage supprimée pendant le délai ne revient pas à l'échéance`() {
        val monday = WeeklySlot(DayOfWeek.MONDAY, 12 * 60, 13 * 60)
        val pending = Control.request(withSlots(sun20to22), Change.ReplaceSlot(null, monday), t0).state
        val removed = Control.request(pending, Change.ReplaceSlot(sun20to22, null), at(hour))
        assertIs<RequestResult.Applied>(removed)
        assertNotNull(removed.state.pending, "la demande d'ajout reste en cours")
        assertEquals(listOf(monday), Control.tick(removed.state, at(25 * hour)).settings.schedule.slots)
    }

    @Test
    fun `F10 - aucune règle ne s'applique pendant une plage libre`() {
        val slot = WeeklySlot(DayOfWeek.SUNDAY, 20 * 60, 22 * 60)
        val s = active.copy(settings = active.settings.copy(schedule = FreeSchedule(listOf(slot))))
        assertFalse(Control.blockingActive(s, LocalDateTime.of(2026, 12, 20, 21, 0)))
        assertTrue(Control.blockingActive(s, LocalDateTime.of(2026, 12, 20, 22, 0)))
        assertTrue(Control.protectionActive(s), "A4 reste actif pendant une plage libre")
    }

    @Test
    fun `réglages - délai à la hausse immédiat, à la baisse via A1, F6b coupée via A1`() {
        assertIs<RequestResult.Applied>(Control.request(active, Change.SetDelay(48 * hour), t0))
        assertIs<RequestResult.Delayed>(Control.request(active, Change.SetDelay(2 * hour), t0))
        assertIs<RequestResult.Rejected>(Control.request(active, Change.SetDelay(100 * hour), t0))
        assertIs<RequestResult.Delayed>(Control.request(active, Change.SetF6b(false), t0))
        val off = active.copy(settings = active.settings.copy(f6bEnabled = false))
        assertIs<RequestResult.Applied>(Control.request(off, Change.SetF6b(true), t0))
    }

    @Test
    fun `l'avancée d'un compte à rebours ne change pas la forme de l'état`() {
        val delayed = Control.request(active, Change.Disable, t0).state
        val later = Control.tick(delayed, at(hour))
        assertTrue(later != delayed)
        assertEquals(delayed.shape(), later.shape())
        assertTrue(Control.tick(delayed, at(24 * hour)).shape() != delayed.shape(), "l'échéance, si")
    }

    @Test
    fun `une seule demande à la fois`() {
        val delayed = Control.request(active, Change.Disable, t0).state
        assertIs<RequestResult.Rejected>(Control.request(delayed, Change.SetF6b(false), t0))
    }

    @Test
    fun `premier lancement et protection désactivée - réglages appliqués sans délai`() {
        val onboarding = ControlState()
        assertIs<RequestResult.Applied>(Control.request(onboarding, Change.SetCode(Passcode.hash("1234")), t0))
        val disabled = active.copy(mode = Mode.Disabled)
        assertIs<RequestResult.Applied>(Control.request(disabled, Change.SetDelay(hour), t0))
    }

    @Test
    fun `A5 - le code d'un proche applique la demande sans délai, le changer passe par A1`() {
        val withCode = active.copy(settings = active.settings.copy(codeHash = Passcode.hash("2468")))
        val delayed = Control.request(withCode, Change.Disable, t0).state
        assertNull(Control.unlockWithCode(delayed, "0000"))
        assertEquals(Mode.AwaitingChoice, Control.unlockWithCode(delayed, "2468")?.mode)

        assertIs<RequestResult.Delayed>(Control.request(withCode, Change.SetCode(null), t0))
        assertIs<RequestResult.Delayed>(Control.request(active, Change.SetCode(Passcode.hash("1")), t0))
        assertNull(Control.unlockWithCode(Control.request(active, Change.Disable, t0).state, "x"), "sans code configuré")
    }

    @Test
    fun `A5 - seule une empreinte salée est stockée`() {
        val a = Passcode.hash("2468")
        val b = Passcode.hash("2468")
        assertFalse("2468" in a)
        assertTrue(a != b, "sel différent à chaque fois")
        assertTrue(Passcode.verify("2468", a) && Passcode.verify("2468", b))
        assertFalse(Passcode.verify("2469", a))
    }

    @Test
    fun `l'état complet survit à la sauvegarde`() {
        val slot = WeeklySlot(DayOfWeek.FRIDAY, 18 * 60 + 30, 1440)
        val state = ControlState(
            settings = ControlSettings(
                delayMs = 30 * hour,
                schedule = FreeSchedule(listOf(slot)),
                f6bEnabled = false,
                toastEnabled = false,
                codeHash = Passcode.hash("9"),
                onboardingDone = true,
            ),
            mode = Mode.Paused(Countdown(5_000, 3, 77)),
            pending = PendingRequest(Change.ReplaceSlot(null, slot), Countdown(1, 2, 3)),
        )
        assertEquals(state, ControlCodec.decode(ControlCodec.encode(state)))
        val changes = listOf(
            Change.Disable, Change.SetF6b(true), Change.SetCode(null), Change.SetDelay(hour),
            Change.ReplaceSlot(slot, null), Change.ReplaceSlot(slot, slot.copy(startMinute = 0)),
        )
        for (change in changes) {
            val s = active.copy(pending = PendingRequest(change, Countdown(1, 1, 1)))
            assertEquals(s, ControlCodec.decode(ControlCodec.encode(s)))
        }
        assertEquals(ControlState(), ControlCodec.decode("{illisible"))
    }
}
