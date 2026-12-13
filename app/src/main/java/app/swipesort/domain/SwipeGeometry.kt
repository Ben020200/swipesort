package app.swipesort.domain

import kotlin.math.abs

/** Pure math behind the swipe gesture, kept separate from Compose so it can be unit tested. */
object SwipeGeometry {
    /** Fraction of card width a horizontal drag must travel to commit. */
    const val HORIZONTAL_THRESHOLD = 0.32f

    /** Fraction of card height a vertical drag must travel to commit. */
    const val VERTICAL_THRESHOLD = 0.22f

    /** A fling this fast (px/s) commits even below the distance threshold... */
    const val FLING_VELOCITY = 1800f

    /** ...but only if the card already moved at least this fraction of the threshold. */
    const val FLING_MIN_PROGRESS = 0.25f

    /** Maximum card rotation in degrees at one full card width of horizontal travel. */
    const val MAX_ROTATION = 14f

    /** Direction of the dominant axis, or null for no movement. */
    fun direction(dx: Float, dy: Float): SwipeDirection? = when {
        dx == 0f && dy == 0f -> null
        abs(dx) >= abs(dy) -> if (dx > 0) SwipeDirection.RIGHT else SwipeDirection.LEFT
        else -> if (dy > 0) SwipeDirection.DOWN else SwipeDirection.UP
    }

    /** Progress toward the commit threshold along the dominant axis: 0 = centered, 1 = at threshold. */
    fun progress(dx: Float, dy: Float, width: Float, height: Float): Float {
        if (width <= 0f || height <= 0f) return 0f
        return when (direction(dx, dy)) {
            null -> 0f
            SwipeDirection.LEFT, SwipeDirection.RIGHT -> abs(dx) / (width * HORIZONTAL_THRESHOLD)
            SwipeDirection.UP, SwipeDirection.DOWN -> abs(dy) / (height * VERTICAL_THRESHOLD)
        }
    }

    /** Direction whose threshold the drag currently exceeds, or null. Drives the haptic tick and the label. */
    fun committed(dx: Float, dy: Float, width: Float, height: Float): SwipeDirection? =
        if (progress(dx, dy, width, height) >= 1f) direction(dx, dy) else null

    /** Decision when the finger is lifted: past the threshold, or a fast fling in the drag direction. */
    fun onRelease(dx: Float, dy: Float, vx: Float, vy: Float, width: Float, height: Float): SwipeDirection? {
        committed(dx, dy, width, height)?.let { return it }
        val dir = direction(dx, dy) ?: return null
        if (progress(dx, dy, width, height) < FLING_MIN_PROGRESS) return null
        val v = when (dir) {
            SwipeDirection.RIGHT -> vx
            SwipeDirection.LEFT -> -vx
            SwipeDirection.DOWN -> vy
            SwipeDirection.UP -> -vy
        }
        return if (v >= FLING_VELOCITY) dir else null
    }

    fun rotation(dx: Float, width: Float): Float =
        if (width <= 0f) 0f else (dx / width * MAX_ROTATION).coerceIn(-MAX_ROTATION, MAX_ROTATION)
}
