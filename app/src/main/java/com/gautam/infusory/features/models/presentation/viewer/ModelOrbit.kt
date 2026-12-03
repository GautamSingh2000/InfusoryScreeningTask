package com.gautam.infusory.features.models.presentation.viewer

/**
 * Where the camera of one box looks at its model from, in interaction mode.
 *
 * Think of the camera on an invisible ball around the model:
 * - [yawDegrees]   : how far around it went left/right (like walking around a statue),
 * - [pitchDegrees] : how far up/down (looking from above or below),
 * - [zoom]         : 1 = whole model fits the box; 2 = camera twice as close.
 *
 * Pure Kotlin, no Android: unit-tested in `ModelOrbitTest`.
 */
data class ModelOrbit(
    val yawDegrees: Float = 0f,
    val pitchDegrees: Float = 0f,
    val zoom: Float = 1f,
) {

    /** Turned by the given angles. Up/down stops short of straight above/below. */
    fun rotatedBy(yawDelta: Float, pitchDelta: Float): ModelOrbit = copy(
        // Kept in -180..180 so the number never grows without limit after many spins.
        yawDegrees = wrapDegrees(yawDegrees + yawDelta),
        pitchDegrees = (pitchDegrees + pitchDelta).coerceIn(-MAX_PITCH_DEGREES, MAX_PITCH_DEGREES),
    )

    /** Zoomed by a pinch factor (> 1 = closer), within [MIN_ZOOM]..[MAX_ZOOM]. */
    fun zoomedBy(factor: Float): ModelOrbit = copy(zoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM))

    companion object {
        /**
         * Exactly straight above/below, the camera's "up" direction becomes ambiguous and the
         * image would flip. Stopping at 85 degrees avoids that.
         */
        const val MAX_PITCH_DEGREES = 85f
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 3f

        private fun wrapDegrees(degrees: Float): Float {
            var d = degrees % 360f
            if (d > 180f) d -= 360f
            if (d < -180f) d += 360f
            return d
        }
    }
}
