package app.kestrel.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JsonTest {
    @Test
    fun `lit objets, tableaux, chaînes échappées et littéraux`() {
        val value = Json.parse(
            """ { "a": [1, -2.5, true, false, null], "b": "x\"y\\z\n\u00e9", "c": {} } """,
        )
        assertEquals(
            mapOf(
                "a" to listOf(1.0, -2.5, true, false, null),
                "b" to "x\"y\\z\né",
                "c" to emptyMap<String, Any?>(),
            ),
            value,
        )
    }

    @Test
    fun `refuse un JSON tronqué ou suivi de déchets`() {
        assertFailsWith<IllegalArgumentException> { Json.parse("""{"a": [1, 2""") }
        assertFailsWith<IllegalArgumentException> { Json.parse("""{"a": 1} x""") }
    }
}
