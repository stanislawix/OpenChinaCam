package app.openchinacam.ui.art

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class ConeGeometryTest {
    @Test
    fun `straight cone`() {
        val c = cone(Offset(120f, 122f), 0f, 100f)
        assertEquals(120f, c.baseCenter.x, 0.01f.toFloat())
        assertEquals(222f, c.baseCenter.y, 0.01f.toFloat())
        assertEquals(120f - 53.17f, c.left.x, 0.01f.toFloat())
        assertEquals(120f + 53.17f, c.right.x, 0.01f.toFloat())
    }

    @Test
    fun `tilted cone`() {
        val c = cone(Offset(0f, 0f), 78f, 100f)
        assertEquals(20.79f, c.baseCenter.y, 0.01f.toFloat())
        assertEquals(97.81f, c.baseCenter.x, 0.01f.toFloat())
    }
}
