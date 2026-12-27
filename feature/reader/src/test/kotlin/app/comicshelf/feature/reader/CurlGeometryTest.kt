package app.comicshelf.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI

class CurlGeometryTest {
    private val out = FloatArray(2)
    private val flat = Fold(mx = 500f, my = 0f, nx = 1f, ny = 0f, radius = 0f)

    @Test fun flatFoldReflectsBack() {
        CurlGeometry.project(700f, 10f, flat, back = true, out)
        assertEquals(300f, out[0], 1e-3f)
        assertEquals(10f, out[1], 1e-3f)
    }

    @Test fun frontBeforeFoldUntouchedAndAfterCollapses() {
        CurlGeometry.project(400f, 0f, flat, back = false, out)
        assertEquals(400f, out[0], 1e-3f)
        CurlGeometry.project(700f, 0f, flat, back = false, out)
        assertEquals(500f, out[0], 1e-3f)
    }

    @Test fun cylinderFlatTailLiesBackOverPage() {
        val f = flat.copy(radius = 100f)
        val d = (PI * 100).toFloat() + 50f
        CurlGeometry.project(500f + d, 0f, f, back = true, out)
        assertEquals(450f, out[0], 1e-2f)
        // Topo do cilindro: a face da frente chega no máximo a r da dobra.
        CurlGeometry.project(900f, 0f, f, back = false, out)
        assertEquals(600f, out[0], 1e-2f)
    }

    @Test fun fullTurnLandsExactlyOnTheOtherSideOfTheSpine() {
        // Folha da direita numa página dupla: lombada em 1000, margem livre em 2000.
        val f = CurlGeometry.fold(1000f, 2000f, grabY = 800f, tiltY = 300f, progress = 1f, maxRadius = 200f)!!
        assertEquals(0f, f.radius, 1e-3f)
        for (x in listOf(1000f, 1500f, 2000f)) {
            CurlGeometry.project(x, 123f, f, back = true, out)
            assertEquals(2000f - x, out[0], 1e-2f)
            assertEquals(123f, out[1], 1e-2f)
        }
    }

    @Test fun noFoldAtRest() {
        assertNull(CurlGeometry.fold(0f, 100f, 50f, 0f, 0f, 10f))
    }
}
