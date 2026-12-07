package app.openchinacam.ui.art

import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtTransformTest {
    @Test
    fun `row glyph centred`() {
        val (s, t) = artTransform(Size(44f, 56f), Rect(64f, 30f, 176f, 160f), Alignment.Center, LayoutDirection.Ltr)
        assertEquals(0.39286f, s, 0.001f)
        assertEquals(0f, 64f * s + t.x, 0.01f)
        assertEquals(2.4643f, 30f * s + t.y, 0.01f)
    }

    @Test
    fun `hero top end`() {
        val (s, t) = artTransform(Size(411f, 300f), Rect(0f, -30f, 270f, 270f), Alignment.TopEnd, LayoutDirection.Ltr)
        assertEquals(1f, s, 0.001f)
        assertEquals(141f, t.x, 0.01f)
        assertEquals(30f, t.y, 0.01f)
    }

    @Test
    fun `cone length`() {
        assertEquals(278f, coneLength(300f, 100f, 122f, 0f), 0.01f)
        assertEquals(420f, coneLength(300f, 100f, 122f, 78f), 0.01f)
    }
}
