package app.openchinacam.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import app.openchinacam.R
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Draws the adaptive layers the way the launcher does: 108dp canvas, circle mask of 72dp.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class IconTest {
    private fun render(name: String, bgColor: Int, fg: Int, tint: Int? = null) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val px = 972 // 108dp at 9px/dp -> 648px circle
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = px * 72f / 108 / 2
        c.clipPath(Path().apply { addCircle(px / 2f, px / 2f, r, Path.Direction.CW) })
        c.drawColor(bgColor)
        val d = ResourcesCompat.getDrawable(ctx.resources, fg, null)!!.mutate()
        tint?.let { d.setTint(it) }
        d.setBounds(0, 0, px, px)
        d.draw(c)
        bmp.captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test fun circle() = render("icon-circle", 0xFF14110E.toInt(), R.drawable.ic_launcher_foreground)
    @Test fun themed() = render("icon-themed", 0xFFD7E3D0.toInt(), R.drawable.ic_launcher_monochrome, 0xFF2E3B29.toInt())
}
