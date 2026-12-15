package app.kestrel.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DumpFormatTest {
    private val tree = ScreenNode(
        className = "android.widget.FrameLayout",
        bounds = Bounds(0, 0, 1080, 2400),
        flags = setOf(NodeFlag.VISIBLE),
        children = listOf(
            ScreenNode(
                className = "androidx.recyclerview.widget.RecyclerView",
                viewId = "com.instagram.android:id/list",
                bounds = Bounds(0, 100, 1080, 2200),
                flags = setOf(NodeFlag.SCROLLABLE, NodeFlag.VISIBLE),
                children = listOf(
                    ScreenNode(
                        className = "android.widget.TextView",
                        text = "Légende avec \"guillemets\", antislash \\ et\nretour à la ligne",
                        bounds = Bounds(10, 120, 500, 160),
                        flags = setOf(NodeFlag.VISIBLE),
                    ),
                ),
            ),
            ScreenNode(
                className = "android.widget.ImageView",
                viewId = "com.instagram.android:id/clips_tab",
                contentDescription = "Reels",
                bounds = Bounds(400, 2200, 600, 2400),
                flags = setOf(NodeFlag.CLICKABLE, NodeFlag.SELECTED, NodeFlag.VISIBLE),
            ),
            ScreenNode(
                className = "android.widget.EditText",
                hint = "Rechercher",
                flags = setOf(NodeFlag.EDITABLE),
            ),
        ),
    )

    @Test
    fun `un dump relu redonne le même arbre et les mêmes métadonnées`() {
        val dump = ScreenDump(mapOf("instagram" to "412.0.0.35.87", "langue" to "fr-FR"), tree)
        assertEquals(dump, DumpFormat.parse(DumpFormat.write(dump)))
    }

    @Test
    fun `le dump reste lisible ligne par ligne`() {
        val text = DumpFormat.write(ScreenDump(emptyMap(), tree))
        val lines = text.lines().filter { it.isNotBlank() }
        assertEquals("# kestrel-dump 1", lines[0])
        assertEquals(
            "  cls=android.widget.ImageView id=\"com.instagram.android:id/clips_tab\" desc=\"Reels\" " +
                "bounds=400,2200,600,2400 flags=clickable,selected,visible",
            lines[4],
        )
    }

    @Test
    fun `un saut d'indentation est refusé`() {
        assertFailsWith<IllegalArgumentException> {
            DumpFormat.parse("cls=A\n    cls=B\n")
        }
    }

    @Test
    fun `le résumé repère l'onglet sélectionné et les listes défilantes`() {
        val summary = ScreenSummary.of(tree)
        assertEquals(5, summary.nodeCount)
        assertEquals(listOf("Reels"), summary.selected)
        assertEquals(listOf("list"), summary.scrollables)
    }
}
