package app.swipesort.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeGeometryTest {
    private val w = 1000f
    private val h = 1600f

    @Test
    fun `dominant axis decides direction`() {
        assertEquals(SwipeDirection.RIGHT, SwipeGeometry.direction(100f, 50f))
        assertEquals(SwipeDirection.LEFT, SwipeGeometry.direction(-100f, 50f))
        assertEquals(SwipeDirection.UP, SwipeGeometry.direction(10f, -50f))
        assertEquals(SwipeDirection.DOWN, SwipeGeometry.direction(10f, 50f))
        assertNull(SwipeGeometry.direction(0f, 0f))
    }

    @Test
    fun `commits only past the threshold`() {
        val hx = w * SwipeGeometry.HORIZONTAL_THRESHOLD
        assertNull(SwipeGeometry.committed(hx - 1, 0f, w, h))
        assertEquals(SwipeDirection.RIGHT, SwipeGeometry.committed(hx + 1, 0f, w, h))
        val vy = h * SwipeGeometry.VERTICAL_THRESHOLD
        assertEquals(SwipeDirection.UP, SwipeGeometry.committed(0f, -vy - 1, w, h))
    }

    @Test
    fun `short slow drag snaps back`() {
        assertNull(SwipeGeometry.onRelease(100f, 0f, 200f, 0f, w, h))
    }

    @Test
    fun `fast fling commits below the distance threshold`() {
        assertEquals(SwipeDirection.LEFT, SwipeGeometry.onRelease(-150f, 0f, -3000f, 0f, w, h))
        // Fling against the drag direction does not commit.
        assertNull(SwipeGeometry.onRelease(-150f, 0f, 3000f, 0f, w, h))
        // A tiny twitch with high velocity does not commit.
        assertNull(SwipeGeometry.onRelease(-10f, 0f, -3000f, 0f, w, h))
    }

    @Test
    fun `rotation is bounded`() {
        assertEquals(SwipeGeometry.MAX_ROTATION, SwipeGeometry.rotation(5 * w, w))
        assertEquals(0f, SwipeGeometry.rotation(0f, w))
    }
}
