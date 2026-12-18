package app.kestrel.core.tools

import kotlin.test.Test
import kotlin.test.assertEquals

class AnonymiserTest {
    @Test
    fun `garde les identifiants et les libellés, remplace le reste par des jetons stables`() {
        val out = Anonymiser.anonymise(
            listOf(
                "# date: 2026-12-18 10:00",
                "# instagram: 459",
                """  cls=TextView id="com.instagram.android:id/x" text="Salut Léa" desc="Reels"""",
                """  cls=TextView text="Salut Léa" hint="Search"""",
                """  cls=TextView text="un \"autre\" message"""",
            ),
        )
        assertEquals(
            listOf(
                "# instagram: 459",
                """  cls=TextView id="com.instagram.android:id/x" text="t1" desc="Reels"""",
                """  cls=TextView text="t1" hint="Search"""",
                """  cls=TextView text="t2"""",
            ),
            out,
        )
    }
}
